package com.fixlist.stock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fixlist.data.database.entity.OrderItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Чистый расчёт движения остатков склада при создании, редактировании и удалении заказа.
 * Не зависит от Android и Room, полностью покрывается локальными юнит-тестами.
 *
 * Правила:
 * - Ручные позиции (partId <= 0) склад не затрагивают.
 * - Из старого набора на склад возвращаются только позиции с stockDeducted == true
 *   (у старых заказов до шага 7 флаг false, они не возвращаются).
 * - Если запчасть уже удалена со склада (отсутствует в stockByPartId), движение по ней
 *   пропускается без ошибки, а в новом наборе она помечается stockDeducted = false.
 * - Если по любой существующей запчасти остатка (с учётом возврата старого набора) не хватает,
 *   возвращается план с ошибкой (shortages) и пустыми изменениями — сохранение блокируется.
 */
public final class StockAdjustmentPlanner {

    private StockAdjustmentPlanner() {}

    /** Снимок текущего остатка запчасти на складе. */
    public static final class PartStock {
        public final int id;
        public final String name;
        public final int quantity;

        public PartStock(int id, String name, int quantity) {
            this.id = id;
            this.name = name != null ? name : "";
            this.quantity = quantity;
        }
    }

    /** Итоговое изменение остатка одной запчасти (delta < 0 — списание, delta > 0 — возврат). */
    public static final class StockChange {
        public final int partId;
        public final String partName;
        public final int oldQuantity;
        public final int newQuantity;
        public final int delta;

        public StockChange(int partId, String partName, int oldQuantity, int newQuantity, int delta) {
            this.partId = partId;
            this.partName = partName;
            this.oldQuantity = oldQuantity;
            this.newQuantity = newQuantity;
            this.delta = delta;
        }
    }

    /** Нехватка остатка по одной запчасти. */
    public static final class Shortage {
        public final int partId;
        public final String partName;
        public final int available;
        public final int required;

        public Shortage(int partId, String partName, int available, int required) {
            this.partId = partId;
            this.partName = partName;
            this.available = available;
            this.required = required;
        }
    }

    /** Результат расчёта: либо все изменения готовы к применению, либо список нехваток. */
    public static final class Plan {
        public final boolean ok;
        public final List<StockChange> changes;
        public final List<Shortage> shortages;
        public final Set<Integer> deductedPartIds;

        private Plan(boolean ok, List<StockChange> changes, List<Shortage> shortages, Set<Integer> deductedPartIds) {
            this.ok = ok;
            this.changes = Collections.unmodifiableList(changes);
            this.shortages = Collections.unmodifiableList(shortages);
            this.deductedPartIds = Collections.unmodifiableSet(deductedPartIds);
        }
    }

    /**
     * Строит план изменений склада при переходе от {@code oldItems} к {@code newItems}.
     * Для нового заказа {@code oldItems} пуст/null; для удаления заказа {@code newItems} пуст/null.
     */
    @NonNull
    public static Plan plan(
            @Nullable List<OrderItem> oldItems,
            @Nullable List<OrderItem> newItems,
            @NonNull Map<Integer, PartStock> stockByPartId
    ) {
        Map<Integer, Integer> returnedByPart = new HashMap<>();
        Set<Integer> affectedIds = new LinkedHashSet<>();

        if (oldItems != null) {
            for (OrderItem item : oldItems) {
                if (item == null || item.getPartId() <= 0 || !item.isStockDeducted() || item.getQuantity() <= 0) {
                    continue;
                }
                int pid = item.getPartId();
                affectedIds.add(pid);
                Integer prev = returnedByPart.get(pid);
                returnedByPart.put(pid, (prev != null ? prev : 0) + item.getQuantity());
            }
        }

        Map<Integer, Integer> neededByPart = new HashMap<>();
        if (newItems != null) {
            for (OrderItem item : newItems) {
                if (item == null || item.getPartId() <= 0 || item.getQuantity() <= 0) {
                    continue;
                }
                int pid = item.getPartId();
                affectedIds.add(pid);
                Integer prev = neededByPart.get(pid);
                neededByPart.put(pid, (prev != null ? prev : 0) + item.getQuantity());
            }
        }

        List<StockChange> changes = new ArrayList<>();
        List<Shortage> shortages = new ArrayList<>();
        Set<Integer> deductedPartIds = new HashSet<>();

        for (int pid : affectedIds) {
            PartStock stock = stockByPartId.get(pid);
            if (stock == null) {
                // Запчасть уже удалена со склада — пропускаем без ошибки.
                continue;
            }
            int returned = returnedByPart.containsKey(pid) ? returnedByPart.get(pid) : 0;
            int needed = neededByPart.containsKey(pid) ? neededByPart.get(pid) : 0;
            int available = stock.quantity + returned;

            if (needed > available) {
                shortages.add(new Shortage(pid, stock.name, Math.max(0, available), needed));
                continue;
            }

            int newQty = available - needed;
            int delta = newQty - stock.quantity;
            if (delta != 0) {
                changes.add(new StockChange(pid, stock.name, stock.quantity, newQty, delta));
            }
            if (needed > 0) {
                deductedPartIds.add(pid);
            }
        }

        if (!shortages.isEmpty()) {
            return new Plan(false, Collections.emptyList(), shortages, Collections.emptySet());
        }
        return new Plan(true, changes, Collections.emptyList(), deductedPartIds);
    }

    /**
     * Пересчёт средневзвешенной закупочной цены после поступления на склад.
     * Если цена прихода отрицательная или количество <= 0, возвращает прежнюю цену.
     */
    public static double weightedAverageBuyPrice(double oldAvg, int oldQty, double incomingPrice, int incomingQty) {
        if (incomingQty <= 0 || incomingPrice < 0) return oldAvg;
        int safeOldQty = Math.max(0, oldQty);
        int totalQty = safeOldQty + incomingQty;
        if (totalQty <= 0) return oldAvg;
        return (oldAvg * safeOldQty + incomingPrice * incomingQty) / totalQty;
    }
}
