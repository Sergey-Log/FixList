package com.fixlist.sync;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Чистый движок двустороннего слияния данных между устройством и облаком (Этап B).
 * Не зависит от Android, Room и Firebase — полностью покрывается локальными юнит-тестами.
 *
 * Правила разрешения конфликтов:
 * 1. LWW (last-write-wins) по {@code updatedAt}: побеждает более свежая запись;
 *    при равенстве меток времени побеждает облачная версия (детерминированное схождение).
 * 2. Удаления (tombstones): берётся максимальный {@code deletedAt} из локального и облачного.
 *    Если {@code deletedAt >= updatedAt} победившей живой записи, запись считается удалённой;
 *    если живую запись обновили позже удаления ({@code updatedAt > deletedAt}), побеждает обновление.
 * 3. Остатки склада: на существующей запчасти применяются только ещё не применённые
 *    удалённые движения ({@code uuid} отсутствует среди известных локально), без отрицательного остатка.
 * 4. Неизменяемые журналы ({@code history_log}, {@code stock_receipts}): объединение по {@code uuid}.
 */
public final class SyncMergeEngine {

    private SyncMergeEngine() {}

    /** Итоговое решение по одной записи. */
    public enum Action {
        USE_LOCAL,
        USE_REMOTE,
        DELETE
    }

    /** Обёртка над любой синхронизируемой записью с uuid и updatedAt. */
    public static final class Versioned<T> {
        public final String uuid;
        public final long updatedAt;
        public final T payload;

        public Versioned(@NonNull String uuid, long updatedAt, @NonNull T payload) {
            this.uuid = uuid;
            this.updatedAt = updatedAt;
            this.payload = payload;
        }
    }

    /** Результат слияния одной сущности по её uuid. */
    public static final class MergeDecision<T> {
        public final String uuid;
        public final Action action;
        @Nullable public final T winner;
        public final long winnerUpdatedAt;
        @Nullable public final Long effectiveDeletedAt;

        private MergeDecision(String uuid, Action action, @Nullable T winner,
                              long winnerUpdatedAt, @Nullable Long effectiveDeletedAt) {
            this.uuid = uuid;
            this.action = action;
            this.winner = winner;
            this.winnerUpdatedAt = winnerUpdatedAt;
            this.effectiveDeletedAt = effectiveDeletedAt;
        }
    }

    /** Снимок одного движения остатка склада для слияния. */
    public static final class Movement {
        public final String uuid;
        public final String partUuid;
        public final int delta;

        public Movement(@NonNull String uuid, @NonNull String partUuid, int delta) {
            this.uuid = uuid;
            this.partUuid = partUuid;
            this.delta = delta;
        }
    }

    /** Результат применения новых удалённых движений к локальному остатку запчасти. */
    public static final class StockMergeResult {
        public final int newQuantity;
        public final int appliedDelta;
        public final List<Movement> unseenMovements;

        public StockMergeResult(int newQuantity, int appliedDelta, List<Movement> unseenMovements) {
            this.newQuantity = newQuantity;
            this.appliedDelta = appliedDelta;
            this.unseenMovements = Collections.unmodifiableList(unseenMovements);
        }
    }

    /**
     * Слияние одной сущности (локальная версия, облачная версия, локальный и облачный tombstone).
     */
    @NonNull
    public static <T> MergeDecision<T> mergeOne(
            @NonNull String uuid,
            @Nullable Versioned<T> local,
            @Nullable Versioned<T> remote,
            @Nullable Long localDeletedAt,
            @Nullable Long remoteDeletedAt
    ) {
        Long deletedAt = maxNullable(localDeletedAt, remoteDeletedAt);

        Versioned<T> winner = null;
        Action winAction = null;
        if (local != null && remote != null) {
            if (local.updatedAt > remote.updatedAt) {
                winner = local;
                winAction = Action.USE_LOCAL;
            } else {
                // При равных updatedAt выбираем remote для одинакового исхода на всех устройствах.
                winner = remote;
                winAction = Action.USE_REMOTE;
            }
        } else if (local != null) {
            winner = local;
            winAction = Action.USE_LOCAL;
        } else if (remote != null) {
            winner = remote;
            winAction = Action.USE_REMOTE;
        }

        if (winner == null) {
            return new MergeDecision<>(uuid, Action.DELETE, null, 0L, deletedAt);
        }
        if (deletedAt != null && deletedAt >= winner.updatedAt) {
            return new MergeDecision<>(uuid, Action.DELETE, null, 0L, deletedAt);
        }
        return new MergeDecision<>(uuid, winAction, winner.payload, winner.updatedAt, null);
    }

    /**
     * Слияние целой коллекции сущностей по их uuid.
     * Сохраняет детерминированный порядок: сначала локальные uuid, затем новые облачные.
     */
    @NonNull
    public static <T> List<MergeDecision<T>> mergeCollection(
            @NonNull Map<String, Versioned<T>> localRecords,
            @NonNull Map<String, Versioned<T>> remoteRecords,
            @NonNull Map<String, Long> localTombstones,
            @NonNull Map<String, Long> remoteTombstones
    ) {
        Set<String> allUuids = new LinkedHashSet<>();
        allUuids.addAll(localRecords.keySet());
        allUuids.addAll(remoteRecords.keySet());
        allUuids.addAll(localTombstones.keySet());
        allUuids.addAll(remoteTombstones.keySet());

        List<MergeDecision<T>> decisions = new ArrayList<>(allUuids.size());
        for (String uuid : allUuids) {
            if (uuid == null || uuid.trim().isEmpty()) continue;
            decisions.add(mergeOne(
                    uuid,
                    localRecords.get(uuid),
                    remoteRecords.get(uuid),
                    localTombstones.get(uuid),
                    remoteTombstones.get(uuid)
            ));
        }
        return decisions;
    }

    /**
     * Применяет к локальному остатку запчасти только те удалённые движения склада,
     * чьи {@code uuid} ещё не встречались локально. Повторные синхронизации идемпотентны.
     */
    @NonNull
    public static StockMergeResult applyUnseenStockMovements(
            int currentQuantity,
            @NonNull Set<String> knownMovementUuids,
            @Nullable List<Movement> remoteMovements
    ) {
        List<Movement> unseen = new ArrayList<>();
        int deltaSum = 0;
        if (remoteMovements != null) {
            Set<String> seenInBatch = new LinkedHashSet<>(knownMovementUuids);
            for (Movement m : remoteMovements) {
                if (m == null || m.uuid == null || m.uuid.trim().isEmpty()) continue;
                if (seenInBatch.add(m.uuid)) {
                    unseen.add(m);
                    deltaSum += m.delta;
                }
            }
        }
        int resultQty = Math.max(0, currentQuantity + deltaSum);
        return new StockMergeResult(resultQty, deltaSum, unseen);
    }

    /**
     * Объединение неизменяемых журналов (history_log, stock_receipts) по uuid без дубликатов.
     */
    @NonNull
    public static <T> Map<String, T> mergeAppendOnly(
            @NonNull Map<String, T> localByUuid,
            @NonNull Map<String, T> remoteByUuid
    ) {
        Map<String, T> merged = new LinkedHashMap<>(localByUuid);
        for (Map.Entry<String, T> e : remoteByUuid.entrySet()) {
            if (e.getKey() != null && !e.getKey().trim().isEmpty() && !merged.containsKey(e.getKey())) {
                merged.put(e.getKey(), e.getValue());
            }
        }
        return merged;
    }

    @Nullable
    private static Long maxNullable(@Nullable Long a, @Nullable Long b) {
        if (a == null) return b;
        if (b == null) return a;
        return Math.max(a, b);
    }
}
