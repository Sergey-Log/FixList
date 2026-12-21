package com.fixlist.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.access.AccessUser;
import com.fixlist.access.Permission;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.*;
import com.fixlist.data.database.model.OrderWithItems;
import com.fixlist.profile.BusinessProfile;
import com.fixlist.profile.BusinessTypes;
import com.fixlist.profile.ProfileStore;
import com.fixlist.sync.SyncMergeEngine.Action;
import com.fixlist.sync.SyncMergeEngine.MergeDecision;
import com.fixlist.sync.SyncMergeEngine.Movement;
import com.fixlist.sync.SyncMergeEngine.StockMergeResult;
import com.fixlist.sync.SyncMergeEngine.Versioned;
import com.fixlist.utils.PremiumAccessGate;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Двусторонняя синхронизация организации по кнопке (Этап B).
 * Без фоновых слушателей и Firestore: читает снимок {@code orgs/{orgId}}, сливает с локальной
 * базой через {@link SyncMergeEngine} в одной транзакции Room, и выгружает объединённое состояние
 * обратно в облако с учётом прав текущего участника. Фото и хэши PIN в облако не передаются.
 */
public final class OrgSyncManager {

    public interface SyncCallback {
        void onSuccess(@NonNull String summary);
        void onError(@NonNull String message);
    }

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private OrgSyncManager() {}

    public static void syncNow(@NonNull Context ctx, @NonNull SyncCallback callback) {
        final Context app = ctx.getApplicationContext();
        final FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            callback.onError(app.getString(R.string.settings_sync_need_login));
            return;
        }
        if (!PremiumAccessGate.isPremiumAvailable(app)) {
            callback.onError(app.getString(PremiumAccessGate.getUnavailableMessageRes()));
            return;
        }
        PremiumAccessGate.refreshBlockedStatus(app);

        final SharedPreferences prefs = app.getSharedPreferences(ProfileStore.PREFS_NAME, Context.MODE_PRIVATE);
        OrgStore.Membership membership = OrgStore.load(prefs);
        final String orgId = membership.isInOrg() ? membership.orgId : OrgManager.ensureOwnerOrg(app);
        if (orgId == null || orgId.isEmpty()) {
            callback.onError(app.getString(R.string.settings_sync_need_login));
            return;
        }

        final DatabaseReference orgRef = FirebaseDatabase.getInstance().getReference("orgs").child(orgId);
        orgRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot orgSnap) {
                EXEC.execute(() -> {
                    try {
                        performMergeAndPush(app, prefs, user.getUid(), orgId, orgRef, orgSnap, callback);
                    } catch (Exception e) {
                        String msg = e.getMessage() != null ? e.getMessage() : app.getString(R.string.error_generic_save);
                        MAIN.post(() -> callback.onError(msg));
                    }
                });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                MAIN.post(() -> callback.onError(error.getMessage()));
            }
        });
    }

    private static void performMergeAndPush(
            Context app,
            SharedPreferences prefs,
            String myUid,
            String orgId,
            DatabaseReference orgRef,
            DataSnapshot orgSnap,
            SyncCallback callback
    ) {
        // 1. Проверяем актуальные права участника из облака
        OrgStore.Membership membership = OrgStore.load(prefs);
        DataSnapshot myMemberSnap = orgSnap.child("members").child(myUid);
        boolean isOwner = membership.isOwner() || myUid.equals(str(orgSnap.child("meta"), "ownerUid"));
        int myPermissions = Permission.all();

        if (!isOwner) {
            if (!myMemberSnap.exists() || !bool(myMemberSnap, "active", false)) {
                OrgStore.updateEmployeeRights(prefs, 0, false, null);
                List<Employee> emps = AppDatabase.getInstance(app).employeeDao().getAllSync();
                AccessUser revoked = OrgStore.resolveCloudEmployeeUser(prefs, emps);
                if (revoked != null) AccessManager.setCurrent(revoked);
                MAIN.post(() -> callback.onError(app.getString(R.string.org_access_revoked)));
                return;
            }
            myPermissions = Permission.normalize((int) lng(myMemberSnap, "permissions"));
            String memberName = str(myMemberSnap, "employeeName");
            OrgStore.updateEmployeeRights(prefs, myPermissions, true, memberName);
        }

        // Карта employeeUuid -> firebaseUid из всех активных участников организации
        Map<String, String> empUuidToFirebaseUid = new HashMap<>();
        for (DataSnapshot ms : orgSnap.child("members").getChildren()) {
            String eu = str(ms, "employeeUuid");
            if (!eu.isEmpty() && ms.getKey() != null) {
                empUuidToFirebaseUid.put(eu, ms.getKey());
            }
        }

        // 2. Профили бизнеса и тип бизнеса (включая пользовательские профили c_...)
        DataSnapshot remoteProfiles = orgSnap.child("businessProfiles");
        DataSnapshot remoteSettings = orgSnap.child("settings");
        if (!isOwner) {
            Set<String> remoteCustomIds = new HashSet<>();
            for (DataSnapshot child : remoteProfiles.getChildren()) {
                String profileId = child.getKey();
                if (profileId == null || !BusinessTypes.isValidId(profileId)) continue;
                Object val = child.getValue();
                String json = val != null ? String.valueOf(val) : "";
                if (!json.isEmpty()) {
                    ProfileStore.putStoredProfile(prefs, profileId, json);
                    if (BusinessTypes.isCustomId(profileId)) remoteCustomIds.add(profileId);
                }
            }
            // Удаляем локальные кастомные профили, которых больше нет в организации владельца
            if (remoteProfiles.exists()) {
                for (String localCustomId : new ArrayList<>(ProfileStore.getCustomProfileIds(prefs))) {
                    if (!remoteCustomIds.contains(localCustomId)) {
                        ProfileStore.deleteCustom(prefs, localCustomId);
                    }
                }
            }
            String remoteBiz = str(remoteSettings, "business_type");
            if (!remoteBiz.isEmpty()) {
                ProfileStore.setBusinessType(prefs, remoteBiz);
            }
        }

        DataSnapshot dataSnap = orgSnap.child("data");
        DataSnapshot remoteTombsSnap = dataSnap.child("tombstones");

        AppDatabase db = AppDatabase.getInstance(app);
        final int[] counters = new int[2]; // [0] = pulled/updated locally, [1] = pushed to cloud

        // Подготовим итоговые карты для отправки в Firebase после успешной транзакции
        final Map<String, Object> pushEmployees = new HashMap<>();
        final Map<String, Object> pushParts = new HashMap<>();
        final Map<String, Object> pushClients = new HashMap<>();
        final Map<String, Object> pushCash = new HashMap<>();
        final Map<String, Object> pushTemplates = new HashMap<>();
        final Map<String, Object> pushOrders = new HashMap<>();
        final Map<String, Object> pushHistory = new HashMap<>();
        final Map<String, Object> pushReceipts = new HashMap<>();
        final Map<String, Object> pushMovements = new HashMap<>();
        final Map<String, Object> pushTombstones = new HashMap<>();

        final boolean finalIsOwner = isOwner;

        db.runInTransaction(() -> {
            // Загружаем локальные tombstones по типам
            Map<String, Map<String, Long>> localTombsByType = new HashMap<>();
            for (SyncTombstone t : db.syncTombstoneDao().getAllSync()) {
                localTombsByType.computeIfAbsent(t.getEntityType(), k -> new HashMap<>())
                        .put(t.getEntityUuid(), t.getDeletedAt());
            }

            // ---- 2.1. СОТРУДНИКИ ----
            Map<String, Versioned<Employee>> localEmps = new LinkedHashMap<>();
            Map<String, Employee> existingEmpByUuid = new HashMap<>();
            for (Employee e : db.employeeDao().getAllSync()) {
                ensureUuid(e);
                localEmps.put(e.getUuid(), new Versioned<>(e.getUuid(), e.getUpdatedAt(), e));
                existingEmpByUuid.put(e.getUuid(), e);
            }
            Map<String, Versioned<Employee>> remoteEmps = new LinkedHashMap<>();
            for (DataSnapshot s : dataSnap.child("employees").getChildren()) {
                Employee e = parseEmployee(s);
                if (e != null) remoteEmps.put(e.getUuid(), new Versioned<>(e.getUuid(), e.getUpdatedAt(), e));
            }
            Map<String, Long> remoteEmpTombs = readTombstones(remoteTombsSnap, SyncTombstone.TYPE_EMPLOYEE);
            List<MergeDecision<Employee>> empDecisions = SyncMergeEngine.mergeCollection(
                    localEmps, remoteEmps,
                    localTombsByType.getOrDefault(SyncTombstone.TYPE_EMPLOYEE, Collections.emptyMap()),
                    remoteEmpTombs);

            Map<String, Integer> empUuidToLocalId = new HashMap<>();
            Map<Integer, String> empLocalIdToUuid = new HashMap<>();
            Map<String, Long> mergedEmpTombs = new HashMap<>();

            for (MergeDecision<Employee> d : empDecisions) {
                Employee existing = existingEmpByUuid.get(d.uuid);
                if (d.action == Action.DELETE) {
                    if (existing != null) db.employeeDao().delete(existing);
                    if (d.effectiveDeletedAt != null) {
                        db.syncTombstoneDao().insert(new SyncTombstone(SyncTombstone.TYPE_EMPLOYEE, d.uuid, d.effectiveDeletedAt));
                        mergedEmpTombs.put(d.uuid, d.effectiveDeletedAt);
                    }
                    continue;
                }
                Employee winner = d.winner;
                if (winner == null) continue;
                String joinedUid = empUuidToFirebaseUid.get(d.uuid);
                if (joinedUid != null && !joinedUid.isEmpty()) winner.setFirebaseUid(joinedUid);
                if (existing != null) {
                    winner.setId(existing.getId());
                    // Локальный PIN никогда не затирается облаком
                    winner.setPinHash(existing.getPinHash());
                    winner.setPinSalt(existing.getPinSalt());
                    db.employeeDao().update(winner);
                } else {
                    winner.setId((int) db.employeeDao().insert(winner));
                    counters[0]++;
                }
                db.syncTombstoneDao().deleteByKey(SyncTombstone.TYPE_EMPLOYEE, d.uuid);
                empUuidToLocalId.put(winner.getUuid(), winner.getId());
                empLocalIdToUuid.put(winner.getId(), winner.getUuid());
                pushEmployees.put(winner.getUuid(), mapEmployee(winner));
            }
            if (!mergedEmpTombs.isEmpty()) pushTombstones.put(SyncTombstone.TYPE_EMPLOYEE, mergedEmpTombs);

            // ---- 2.2. ЗАПЧАСТИ + ДВИЖЕНИЯ СКЛАДА ----
            Map<String, StockMovement> localMovByUuid = new LinkedHashMap<>();
            for (StockMovement sm : db.stockMovementDao().getAllSync()) {
                localMovByUuid.put(sm.getUuid(), sm);
            }
            Map<String, List<StockMovement>> remoteMovByPart = new HashMap<>();
            Map<String, StockMovement> remoteMovByUuid = new LinkedHashMap<>();
            for (DataSnapshot s : dataSnap.child("stock_movements").getChildren()) {
                StockMovement sm = parseMovement(s);
                if (sm != null) {
                    remoteMovByUuid.put(sm.getUuid(), sm);
                    remoteMovByPart.computeIfAbsent(sm.getPartUuid(), k -> new ArrayList<>()).add(sm);
                }
            }

            Map<String, Versioned<Part>> localParts = new LinkedHashMap<>();
            Map<String, Part> existingPartByUuid = new HashMap<>();
            for (Part p : db.partDao().getAllPartsSync()) {
                ensureUuid(p);
                localParts.put(p.getUuid(), new Versioned<>(p.getUuid(), p.getUpdatedAt(), p));
                existingPartByUuid.put(p.getUuid(), p);
            }
            Map<String, Versioned<Part>> remoteParts = new LinkedHashMap<>();
            for (DataSnapshot s : dataSnap.child("parts").getChildren()) {
                Part p = parsePart(s);
                if (p != null) remoteParts.put(p.getUuid(), new Versioned<>(p.getUuid(), p.getUpdatedAt(), p));
            }
            Map<String, Long> remotePartTombs = readTombstones(remoteTombsSnap, SyncTombstone.TYPE_PART);
            List<MergeDecision<Part>> partDecisions = SyncMergeEngine.mergeCollection(
                    localParts, remoteParts,
                    localTombsByType.getOrDefault(SyncTombstone.TYPE_PART, Collections.emptyMap()),
                    remotePartTombs);

            Map<String, Integer> partUuidToLocalId = new HashMap<>();
            Map<Integer, String> partLocalIdToUuid = new HashMap<>();
            Map<String, Long> mergedPartTombs = new HashMap<>();
            Set<String> knownMovementUuids = new HashSet<>(localMovByUuid.keySet());

            for (MergeDecision<Part> d : partDecisions) {
                Part existing = existingPartByUuid.get(d.uuid);
                if (d.action == Action.DELETE) {
                    if (existing != null) db.partDao().delete(existing);
                    if (d.effectiveDeletedAt != null) {
                        db.syncTombstoneDao().insert(new SyncTombstone(SyncTombstone.TYPE_PART, d.uuid, d.effectiveDeletedAt));
                        mergedPartTombs.put(d.uuid, d.effectiveDeletedAt);
                    }
                    continue;
                }
                Part winner = d.winner;
                if (winner == null) continue;
                List<StockMovement> remoteForPart = remoteMovByPart.getOrDefault(d.uuid, Collections.emptyList());

                if (existing != null) {
                    winner.setId(existing.getId());
                    winner.setPhotoPath(existing.getPhotoPath()); // локальное фото сохраняем
                    // Слияние остатка по ещё не применённым удалённым движениям склада!
                    List<Movement> movs = new ArrayList<>();
                    for (StockMovement sm : remoteForPart) {
                        movs.add(new Movement(sm.getUuid(), sm.getPartUuid(), sm.getDelta()));
                    }
                    StockMergeResult stockRes = SyncMergeEngine.applyUnseenStockMovements(
                            existing.getQuantity(), knownMovementUuids, movs);
                    winner.setQuantity(stockRes.newQuantity);
                    db.partDao().update(winner);
                    for (Movement applied : stockRes.unseenMovements) {
                        StockMovement full = remoteMovByUuid.get(applied.uuid);
                        if (full != null) {
                            full.setPartId(winner.getId());
                            db.stockMovementDao().insert(full);
                            knownMovementUuids.add(full.getUuid());
                            localMovByUuid.put(full.getUuid(), full);
                        }
                    }
                } else {
                    int newId = (int) db.partDao().insert(winner);
                    winner.setId(newId);
                    counters[0]++;
                    // Для новой с облака запчасти отмечаем все её облачные движения как уже учтённые
                    for (StockMovement sm : remoteForPart) {
                        if (knownMovementUuids.add(sm.getUuid())) {
                            sm.setPartId(newId);
                            db.stockMovementDao().insert(sm);
                            localMovByUuid.put(sm.getUuid(), sm);
                        }
                    }
                }
                db.syncTombstoneDao().deleteByKey(SyncTombstone.TYPE_PART, d.uuid);
                partUuidToLocalId.put(winner.getUuid(), winner.getId());
                partLocalIdToUuid.put(winner.getId(), winner.getUuid());
                pushParts.put(winner.getUuid(), mapPart(winner));
            }
            if (!mergedPartTombs.isEmpty()) pushTombstones.put(SyncTombstone.TYPE_PART, mergedPartTombs);
            for (StockMovement sm : localMovByUuid.values()) {
                pushMovements.put(sm.getUuid(), mapMovement(sm));
            }

            // ---- 2.3. КЛИЕНТЫ ----
            Map<String, Versioned<Client>> localClients = new LinkedHashMap<>();
            Map<String, Client> existingClientByUuid = new HashMap<>();
            for (Client c : db.clientDao().getAllClientsSync()) {
                ensureUuid(c);
                localClients.put(c.getUuid(), new Versioned<>(c.getUuid(), c.getUpdatedAt(), c));
                existingClientByUuid.put(c.getUuid(), c);
            }
            Map<String, Versioned<Client>> remoteClients = new LinkedHashMap<>();
            for (DataSnapshot s : dataSnap.child("clients").getChildren()) {
                Client c = parseClient(s);
                if (c != null) remoteClients.put(c.getUuid(), new Versioned<>(c.getUuid(), c.getUpdatedAt(), c));
            }
            Map<String, Long> remoteClientTombs = readTombstones(remoteTombsSnap, SyncTombstone.TYPE_CLIENT);
            List<MergeDecision<Client>> clientDecisions = SyncMergeEngine.mergeCollection(
                    localClients, remoteClients,
                    localTombsByType.getOrDefault(SyncTombstone.TYPE_CLIENT, Collections.emptyMap()),
                    remoteClientTombs);

            Map<String, Long> mergedClientTombs = new HashMap<>();
            for (MergeDecision<Client> d : clientDecisions) {
                Client existing = existingClientByUuid.get(d.uuid);
                if (d.action == Action.DELETE) {
                    if (existing != null) db.clientDao().deleteClient(existing);
                    if (d.effectiveDeletedAt != null) {
                        db.syncTombstoneDao().insert(new SyncTombstone(SyncTombstone.TYPE_CLIENT, d.uuid, d.effectiveDeletedAt));
                        mergedClientTombs.put(d.uuid, d.effectiveDeletedAt);
                    }
                    continue;
                }
                Client winner = d.winner;
                if (winner == null) continue;
                if (existing != null) {
                    winner.setId(existing.getId());
                    db.clientDao().updateClient(winner);
                } else {
                    winner.setId((int) db.clientDao().insertClient(winner));
                    counters[0]++;
                }
                db.syncTombstoneDao().deleteByKey(SyncTombstone.TYPE_CLIENT, d.uuid);
                pushClients.put(winner.getUuid(), mapClient(winner));
            }
            if (!mergedClientTombs.isEmpty()) pushTombstones.put(SyncTombstone.TYPE_CLIENT, mergedClientTombs);

            // ---- 2.4. КАССА ----
            Map<String, Versioned<CashOperation>> localCash = new LinkedHashMap<>();
            Map<String, CashOperation> existingCashByUuid = new HashMap<>();
            for (CashOperation c : db.cashOperationDao().getAllSync()) {
                ensureUuid(c);
                localCash.put(c.getUuid(), new Versioned<>(c.getUuid(), c.getUpdatedAt(), c));
                existingCashByUuid.put(c.getUuid(), c);
            }
            Map<String, Versioned<CashOperation>> remoteCash = new LinkedHashMap<>();
            for (DataSnapshot s : dataSnap.child("cash_operations").getChildren()) {
                CashOperation c = parseCash(s);
                if (c != null) remoteCash.put(c.getUuid(), new Versioned<>(c.getUuid(), c.getUpdatedAt(), c));
            }
            Map<String, Long> remoteCashTombs = readTombstones(remoteTombsSnap, SyncTombstone.TYPE_CASH);
            List<MergeDecision<CashOperation>> cashDecisions = SyncMergeEngine.mergeCollection(
                    localCash, remoteCash,
                    localTombsByType.getOrDefault(SyncTombstone.TYPE_CASH, Collections.emptyMap()),
                    remoteCashTombs);

            Map<String, Long> mergedCashTombs = new HashMap<>();
            for (MergeDecision<CashOperation> d : cashDecisions) {
                CashOperation existing = existingCashByUuid.get(d.uuid);
                if (d.action == Action.DELETE) {
                    if (existing != null) db.cashOperationDao().delete(existing);
                    if (d.effectiveDeletedAt != null) {
                        db.syncTombstoneDao().insert(new SyncTombstone(SyncTombstone.TYPE_CASH, d.uuid, d.effectiveDeletedAt));
                        mergedCashTombs.put(d.uuid, d.effectiveDeletedAt);
                    }
                    continue;
                }
                CashOperation winner = d.winner;
                if (winner == null) continue;
                if (existing == null) {
                    db.cashOperationDao().insert(winner);
                    counters[0]++;
                }
                db.syncTombstoneDao().deleteByKey(SyncTombstone.TYPE_CASH, d.uuid);
                pushCash.put(winner.getUuid(), mapCash(winner));
            }
            if (!mergedCashTombs.isEmpty()) pushTombstones.put(SyncTombstone.TYPE_CASH, mergedCashTombs);

            // ---- 2.5. ШАБЛОНЫ ЗАКАЗОВ ----
            Map<String, Versioned<OrderTemplate>> localTpls = new LinkedHashMap<>();
            Map<String, OrderTemplate> existingTplByUuid = new HashMap<>();
            for (OrderTemplate t : db.orderTemplateDao().getAllSync()) {
                ensureUuid(t);
                localTpls.put(t.getUuid(), new Versioned<>(t.getUuid(), t.getUpdatedAt(), t));
                existingTplByUuid.put(t.getUuid(), t);
            }
            Map<String, Versioned<OrderTemplate>> remoteTpls = new LinkedHashMap<>();
            for (DataSnapshot s : dataSnap.child("order_templates").getChildren()) {
                OrderTemplate t = parseTemplate(s);
                if (t != null) remoteTpls.put(t.getUuid(), new Versioned<>(t.getUuid(), t.getUpdatedAt(), t));
            }
            Map<String, Long> remoteTplTombs = readTombstones(remoteTombsSnap, SyncTombstone.TYPE_TEMPLATE);
            List<MergeDecision<OrderTemplate>> tplDecisions = SyncMergeEngine.mergeCollection(
                    localTpls, remoteTpls,
                    localTombsByType.getOrDefault(SyncTombstone.TYPE_TEMPLATE, Collections.emptyMap()),
                    remoteTplTombs);

            Map<String, Long> mergedTplTombs = new HashMap<>();
            for (MergeDecision<OrderTemplate> d : tplDecisions) {
                OrderTemplate existing = existingTplByUuid.get(d.uuid);
                if (d.action == Action.DELETE) {
                    if (existing != null) db.orderTemplateDao().delete(existing);
                    if (d.effectiveDeletedAt != null) {
                        db.syncTombstoneDao().insert(new SyncTombstone(SyncTombstone.TYPE_TEMPLATE, d.uuid, d.effectiveDeletedAt));
                        mergedTplTombs.put(d.uuid, d.effectiveDeletedAt);
                    }
                    continue;
                }
                OrderTemplate winner = d.winner;
                if (winner == null) continue;
                if (existing != null) {
                    winner.setId(existing.getId());
                    db.orderTemplateDao().update(winner);
                } else {
                    db.orderTemplateDao().insert(winner);
                    counters[0]++;
                }
                db.syncTombstoneDao().deleteByKey(SyncTombstone.TYPE_TEMPLATE, d.uuid);
                pushTemplates.put(winner.getUuid(), mapTemplate(winner));
            }
            if (!mergedTplTombs.isEmpty()) pushTombstones.put(SyncTombstone.TYPE_TEMPLATE, mergedTplTombs);

            // ---- 2.6. ЗАКАЗЫ + ПОЗИЦИИ ----
            Map<String, Versioned<OrderWithItems>> localOrders = new LinkedHashMap<>();
            Map<String, OrderWithItems> existingOrderByUuid = new HashMap<>();
            for (OrderWithItems owi : db.orderDao().getAllOrdersWithItemsSync()) {
                ensureUuid(owi.order);
                localOrders.put(owi.order.getUuid(), new Versioned<>(owi.order.getUuid(), owi.order.getUpdatedAt(), owi));
                existingOrderByUuid.put(owi.order.getUuid(), owi);
            }
            Map<String, Versioned<OrderWithItems>> remoteOrders = new LinkedHashMap<>();
            for (DataSnapshot s : dataSnap.child("orders").getChildren()) {
                OrderWithItems owi = parseOrder(s, empUuidToLocalId, partUuidToLocalId);
                if (owi != null) {
                    remoteOrders.put(owi.order.getUuid(), new Versioned<>(owi.order.getUuid(), owi.order.getUpdatedAt(), owi));
                }
            }
            Map<String, Long> remoteOrderTombs = readTombstones(remoteTombsSnap, SyncTombstone.TYPE_ORDER);
            List<MergeDecision<OrderWithItems>> orderDecisions = SyncMergeEngine.mergeCollection(
                    localOrders, remoteOrders,
                    localTombsByType.getOrDefault(SyncTombstone.TYPE_ORDER, Collections.emptyMap()),
                    remoteOrderTombs);

            Map<String, Long> mergedOrderTombs = new HashMap<>();
            for (MergeDecision<OrderWithItems> d : orderDecisions) {
                OrderWithItems existing = existingOrderByUuid.get(d.uuid);
                if (d.action == Action.DELETE) {
                    if (existing != null) db.orderDao().deleteOrderWithItems(existing.order);
                    if (d.effectiveDeletedAt != null) {
                        db.syncTombstoneDao().insert(new SyncTombstone(SyncTombstone.TYPE_ORDER, d.uuid, d.effectiveDeletedAt));
                        mergedOrderTombs.put(d.uuid, d.effectiveDeletedAt);
                    }
                    continue;
                }
                OrderWithItems winner = d.winner;
                if (winner == null || winner.order == null) continue;
                if (existing != null) {
                    winner.order.setId(existing.order.getId());
                    // Локальные фото заказа не затираем
                    winner.order.setPhotoPaths(existing.order.getPhotoPaths());
                    if (d.action == Action.USE_REMOTE) {
                        db.orderDao().updateOrder(winner.order);
                        db.orderDao().replaceOrderItems(winner.order.getId(), winner.getItemsSafe());
                        counters[0]++;
                    }
                } else {
                    db.orderDao().insertOrderWithItems(winner.order, winner.getItemsSafe());
                    counters[0]++;
                }
                db.syncTombstoneDao().deleteByKey(SyncTombstone.TYPE_ORDER, d.uuid);
                pushOrders.put(winner.order.getUuid(),
                        mapOrder(winner, empLocalIdToUuid, partLocalIdToUuid));
            }
            if (!mergedOrderTombs.isEmpty()) pushTombstones.put(SyncTombstone.TYPE_ORDER, mergedOrderTombs);

            // ---- 2.7. ЖУРНАЛ ИЗМЕНЕНИЙ (append-only) ----
            Map<String, HistoryLog> localHistory = new LinkedHashMap<>();
            for (HistoryLog h : db.historyLogDao().getAllSync()) {
                ensureUuid(h);
                localHistory.put(h.getUuid(), h);
            }
            Map<String, HistoryLog> remoteHistory = new LinkedHashMap<>();
            for (DataSnapshot s : dataSnap.child("history_log").getChildren()) {
                HistoryLog h = parseHistory(s);
                if (h != null) remoteHistory.put(h.getUuid(), h);
            }
            Map<String, HistoryLog> mergedHistory = SyncMergeEngine.mergeAppendOnly(localHistory, remoteHistory);
            for (Map.Entry<String, HistoryLog> e : mergedHistory.entrySet()) {
                if (!localHistory.containsKey(e.getKey())) {
                    db.historyLogDao().insert(e.getValue());
                }
                pushHistory.put(e.getKey(), mapHistory(e.getValue()));
            }

            // ---- 2.8. ИСТОРИЯ ЗАКУПОЧНЫХ ЦЕН (append-only) ----
            Map<String, StockReceipt> localRecs = new LinkedHashMap<>();
            for (StockReceipt r : db.stockReceiptDao().getAllSync()) {
                ensureUuid(r);
                if ((r.getPartUuid() == null || r.getPartUuid().isEmpty()) && r.getPartId() > 0) {
                    r.setPartUuid(partLocalIdToUuid.get(r.getPartId()));
                }
                localRecs.put(r.getUuid(), r);
            }
            Map<String, StockReceipt> remoteRecs = new LinkedHashMap<>();
            for (DataSnapshot s : dataSnap.child("stock_receipts").getChildren()) {
                StockReceipt r = parseReceipt(s, partUuidToLocalId);
                if (r != null) remoteRecs.put(r.getUuid(), r);
            }
            Map<String, StockReceipt> mergedRecs = SyncMergeEngine.mergeAppendOnly(localRecs, remoteRecs);
            for (Map.Entry<String, StockReceipt> e : mergedRecs.entrySet()) {
                if (!localRecs.containsKey(e.getKey())) {
                    db.stockReceiptDao().insert(e.getValue());
                }
                pushReceipts.put(e.getKey(), mapReceipt(e.getValue(), partLocalIdToUuid));
            }

            // Обновляем текущего облачного сотрудника после обновления таблицы employees
            if (!finalIsOwner) {
                AccessUser updated = OrgStore.resolveCloudEmployeeUser(prefs, db.employeeDao().getAllSync());
                if (updated != null) AccessManager.setCurrent(updated);
            }
        });

        // 3. Выгрузка объединённого состояния в Firebase (с учётом роли и прав)
        Map<String, Object> updates = new HashMap<>();
        if (isOwner) {
            updates.put("data/employees", pushEmployees);
            updates.put("data/parts", pushParts);
            updates.put("data/clients", pushClients);
            updates.put("data/cash_operations", pushCash);
            updates.put("data/order_templates", pushTemplates);
            updates.put("data/orders", pushOrders);
            updates.put("data/history_log", pushHistory);
            updates.put("data/stock_receipts", pushReceipts);
            updates.put("data/stock_movements", pushMovements);
            updates.put("data/tombstones", pushTombstones);
            // Профили бизнеса и тип бизнеса отправляет владелец (встроенные + пользовательские c_...)
            String activeBiz = ProfileStore.getBusinessType(prefs);
            updates.put("settings/business_type", activeBiz);
            Map<String, Object> profilesMap = new HashMap<>();
            for (Map.Entry<String, String> entry : ProfileStore.getStoredProfiles(prefs).entrySet()) {
                profilesMap.put(entry.getKey(), entry.getValue());
            }
            if (!profilesMap.containsKey(activeBiz)) {
                profilesMap.put(activeBiz, ProfileStore.load(prefs, activeBiz).toJson().toString());
            }
            updates.put("businessProfiles", profilesMap);
            counters[1] = pushOrders.size() + pushParts.size() + pushClients.size();
        } else {
            if (Permission.has(myPermissions, Permission.ORDERS_CREATE) || Permission.has(myPermissions, Permission.ORDERS_EDIT)) {
                updates.put("data/orders", pushOrders);
                updates.put("data/parts", pushParts);
                updates.put("data/stock_movements", pushMovements);
                updates.put("data/clients", pushClients);
            }
            if (Permission.has(myPermissions, Permission.STOCK_EDIT)) {
                updates.put("data/parts", pushParts);
                updates.put("data/stock_movements", pushMovements);
                updates.put("data/stock_receipts", pushReceipts);
            }
            if (Permission.has(myPermissions, Permission.CLIENTS_EDIT)) {
                updates.put("data/clients", pushClients);
            }
            if (Permission.has(myPermissions, Permission.CASH_EDIT)) {
                updates.put("data/cash_operations", pushCash);
            }
            updates.put("data/history_log", pushHistory);
            updates.put("data/tombstones", pushTombstones);
            counters[1] = updates.size();
        }

        orgRef.updateChildren(updates)
                .addOnSuccessListener(unused -> {
                    prefs.edit().putLong("last_sync_time", System.currentTimeMillis()).apply();
                    String msg = app.getString(R.string.org_sync_done, counters[0]);
                    MAIN.post(() -> callback.onSuccess(msg));
                })
                .addOnFailureListener(e -> MAIN.post(() -> callback.onError(
                        e.getMessage() != null ? e.getMessage() : app.getString(R.string.error_generic_save))));
    }

    // ------------------------------------------------------------------ вспомогательные конвертеры

    private static void ensureUuid(Employee e) {
        if (e.getUuid() == null || e.getUuid().isEmpty()) e.setUuid(UUID.randomUUID().toString());
    }
    private static void ensureUuid(Part p) {
        if (p.getUuid() == null || p.getUuid().isEmpty()) p.setUuid(UUID.randomUUID().toString());
    }
    private static void ensureUuid(Client c) {
        if (c.getUuid() == null || c.getUuid().isEmpty()) c.setUuid(UUID.randomUUID().toString());
    }
    private static void ensureUuid(CashOperation c) {
        if (c.getUuid() == null || c.getUuid().isEmpty()) c.setUuid(UUID.randomUUID().toString());
    }
    private static void ensureUuid(OrderTemplate t) {
        if (t.getUuid() == null || t.getUuid().isEmpty()) t.setUuid(UUID.randomUUID().toString());
    }
    private static void ensureUuid(Order o) {
        if (o.getUuid() == null || o.getUuid().isEmpty()) o.setUuid(UUID.randomUUID().toString());
    }
    private static void ensureUuid(HistoryLog h) {
        if (h.getUuid() == null || h.getUuid().isEmpty()) h.setUuid(UUID.randomUUID().toString());
    }
    private static void ensureUuid(StockReceipt r) {
        if (r.getUuid() == null || r.getUuid().isEmpty()) r.setUuid(UUID.randomUUID().toString());
    }

    private static Map<String, Long> readTombstones(DataSnapshot root, String type) {
        Map<String, Long> map = new HashMap<>();
        for (DataSnapshot s : root.child(type).getChildren()) {
            if (s.getKey() != null) {
                long ts = toLong(s.getValue());
                if (ts > 0) map.put(s.getKey(), ts);
            }
        }
        return map;
    }

    private static Map<String, Object> mapEmployee(Employee e) {
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", e.getUuid());
        m.put("name", safe(e.getName()));
        m.put("role", safe(e.getRole()));
        m.put("permissions", e.getPermissions());
        m.put("appAccess", e.isAppAccess());
        m.put("firebaseUid", safe(e.getFirebaseUid()));
        m.put("updatedAt", e.getUpdatedAt());
        return m;
    }

    @Nullable
    private static Employee parseEmployee(DataSnapshot s) {
        String uuid = strOrKey(s);
        if (uuid.isEmpty()) return null;
        Employee e = new Employee(str(s, "name"), str(s, "role").isEmpty() ? Employee.ROLE_EMPLOYEE : str(s, "role"));
        e.setUuid(uuid);
        e.setPermissions((int) lng(s, "permissions"));
        e.setAppAccess(bool(s, "appAccess", false));
        String fbUid = str(s, "firebaseUid");
        e.setFirebaseUid(fbUid.isEmpty() ? null : fbUid);
        e.setUpdatedAt(lng(s, "updatedAt"));
        return e;
    }

    private static Map<String, Object> mapPart(Part p) {
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", p.getUuid());
        m.put("name", safe(p.getName()));
        m.put("article", safe(p.getArticle()));
        m.put("quantity", p.getQuantity());
        m.put("buyPrice", p.getBuyPrice());
        m.put("sellPrice", p.getSellPrice());
        m.put("location", safe(p.getLocation()));
        m.put("updatedAt", p.getUpdatedAt());
        return m;
    }

    @Nullable
    private static Part parsePart(DataSnapshot s) {
        String uuid = strOrKey(s);
        if (uuid.isEmpty()) return null;
        Part p = new Part(str(s, "name"), str(s, "article"), (int) lng(s, "quantity"), dbl(s, "buyPrice"), dbl(s, "sellPrice"));
        p.setUuid(uuid);
        p.setLocation(str(s, "location"));
        p.setUpdatedAt(lng(s, "updatedAt"));
        return p;
    }

    private static Map<String, Object> mapMovement(StockMovement sm) {
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", sm.getUuid());
        m.put("partUuid", sm.getPartUuid());
        m.put("delta", sm.getDelta());
        m.put("reason", safe(sm.getReason()));
        m.put("timestamp", sm.getTimestamp());
        m.put("authorId", sm.getAuthorId());
        m.put("authorName", safe(sm.getAuthorName()));
        return m;
    }

    @Nullable
    private static StockMovement parseMovement(DataSnapshot s) {
        String uuid = strOrKey(s);
        String partUuid = str(s, "partUuid");
        if (uuid.isEmpty() || partUuid.isEmpty()) return null;
        StockMovement sm = new StockMovement();
        sm.setUuid(uuid);
        sm.setPartUuid(partUuid);
        sm.setDelta((int) lng(s, "delta"));
        sm.setReason(str(s, "reason"));
        sm.setTimestamp(lng(s, "timestamp"));
        sm.setAuthorId((int) lng(s, "authorId"));
        String author = str(s, "authorName");
        sm.setAuthorName(author.isEmpty() ? null : author);
        return sm;
    }

    private static Map<String, Object> mapClient(Client c) {
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", c.getUuid());
        m.put("name", safe(c.getName()));
        m.put("phone", safe(c.getPhone()));
        m.put("email", safe(c.getEmail()));
        m.put("address", safe(c.getAddress()));
        m.put("notes", safe(c.getNotes()));
        m.put("createdAt", c.getCreatedAt());
        m.put("extraPhones", safe(c.getExtraPhones()));
        m.put("consentObtained", c.isConsentObtained());
        if (c.getConsentDate() != null) m.put("consentDate", c.getConsentDate());
        m.put("updatedAt", c.getUpdatedAt());
        return m;
    }

    @Nullable
    private static Client parseClient(DataSnapshot s) {
        String uuid = strOrKey(s);
        if (uuid.isEmpty()) return null;
        Client c = new Client(str(s, "name"), str(s, "phone"));
        c.setUuid(uuid);
        c.setEmail(str(s, "email"));
        c.setAddress(str(s, "address"));
        c.setNotes(str(s, "notes"));
        c.setCreatedAt(lng(s, "createdAt"));
        String extra = str(s, "extraPhones");
        c.setExtraPhones(extra.isEmpty() ? null : extra);
        c.setConsentObtained(bool(s, "consentObtained", false));
        long cd = lng(s, "consentDate");
        c.setConsentDate(cd > 0 ? cd : null);
        c.setUpdatedAt(lng(s, "updatedAt"));
        return c;
    }

    private static Map<String, Object> mapCash(CashOperation c) {
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", c.getUuid());
        m.put("amount", c.getAmount());
        m.put("description", safe(c.getDescription()));
        m.put("timestamp", c.getTimestamp());
        m.put("type", c.getType());
        m.put("updatedAt", c.getUpdatedAt());
        return m;
    }

    @Nullable
    private static CashOperation parseCash(DataSnapshot s) {
        String uuid = strOrKey(s);
        if (uuid.isEmpty()) return null;
        CashOperation c = new CashOperation(dbl(s, "amount"), str(s, "description"), (int) lng(s, "type"));
        c.setUuid(uuid);
        c.setTimestamp(lng(s, "timestamp"));
        c.setUpdatedAt(lng(s, "updatedAt"));
        return c;
    }

    private static Map<String, Object> mapTemplate(OrderTemplate t) {
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", t.getUuid());
        m.put("name", safe(t.getName()));
        m.put("deviceType", safe(t.getDeviceType()));
        m.put("description", safe(t.getDescription()));
        m.put("workPrice", t.getWorkPrice());
        m.put("updatedAt", t.getUpdatedAt());
        return m;
    }

    @Nullable
    private static OrderTemplate parseTemplate(DataSnapshot s) {
        String uuid = strOrKey(s);
        if (uuid.isEmpty()) return null;
        OrderTemplate t = new OrderTemplate(str(s, "name"), str(s, "deviceType"), str(s, "description"), dbl(s, "workPrice"));
        t.setUuid(uuid);
        t.setUpdatedAt(lng(s, "updatedAt"));
        return t;
    }

    private static Map<String, Object> mapOrder(OrderWithItems owi,
                                                Map<Integer, String> empLocalToUuid,
                                                Map<Integer, String> partLocalToUuid) {
        Order o = owi.order;
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", o.getUuid());
        m.put("clientName", safe(o.getClientName()));
        m.put("clientPhone", safe(o.getClientPhone()));
        m.put("deviceInfo", safe(o.getDeviceInfo()));
        m.put("problem", safe(o.getProblem()));
        m.put("status", o.getStatus());
        m.put("paymentStatus", o.getPaymentStatus());
        m.put("workPrice", o.getWorkPrice());
        m.put("createdAt", o.getCreatedAt());
        m.put("updatedAt", o.getUpdatedAt());
        m.put("notified", o.isNotified());
        m.put("statusChangedAt", o.getStatusChangedAt());
        if (o.getManualTotal() != null) m.put("manualTotal", o.getManualTotal());
        if (o.getDueAt() != null) m.put("dueAt", o.getDueAt());
        if (o.getReceivedPayoutOverride() != null) m.put("receivedPayoutOverride", o.getReceivedPayoutOverride());
        if (o.getCompletedPayoutOverride() != null) m.put("completedPayoutOverride", o.getCompletedPayoutOverride());
        if (o.getCustomFields() != null && !o.getCustomFields().isEmpty()) m.put("customFields", o.getCustomFields());
        if (o.getReceivedByEmployeeId() != null) {
            String eu = empLocalToUuid.get(o.getReceivedByEmployeeId());
            if (eu != null) m.put("receivedByEmployeeUuid", eu);
        }
        if (o.getCompletedByEmployeeId() != null) {
            String eu = empLocalToUuid.get(o.getCompletedByEmployeeId());
            if (eu != null) m.put("completedByEmployeeUuid", eu);
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (OrderItem it : owi.getItemsSafe()) {
            Map<String, Object> im = new HashMap<>();
            String pu = it.getPartId() > 0 ? partLocalToUuid.get(it.getPartId()) : null;
            im.put("partUuid", safe(pu));
            im.put("partName", safe(it.getPartName()));
            im.put("quantity", it.getQuantity());
            im.put("price", it.getPrice());
            im.put("buyCost", it.getBuyCost());
            im.put("stockDeducted", it.isStockDeducted());
            items.add(im);
        }
        m.put("items", items);
        return m;
    }

    @Nullable
    private static OrderWithItems parseOrder(DataSnapshot s,
                                             Map<String, Integer> empUuidToLocalId,
                                             Map<String, Integer> partUuidToLocalId) {
        String uuid = strOrKey(s);
        if (uuid.isEmpty()) return null;
        Order o = new Order();
        o.setUuid(uuid);
        o.setClientName(str(s, "clientName"));
        o.setClientPhone(str(s, "clientPhone"));
        o.setDeviceInfo(str(s, "deviceInfo"));
        o.setProblem(str(s, "problem"));
        o.setStatus((int) lng(s, "status"));
        o.setPaymentStatus((int) lng(s, "paymentStatus"));
        o.setWorkPrice(dbl(s, "workPrice"));
        long createdAt = lng(s, "createdAt");
        o.setCreatedAt(createdAt);
        long updatedAt = lng(s, "updatedAt");
        o.setUpdatedAt(updatedAt > 0 ? updatedAt : createdAt);
        o.setNotified(bool(s, "notified", false));
        long stChanged = lng(s, "statusChangedAt");
        o.setStatusChangedAt(stChanged > 0 ? stChanged : createdAt);
        if (s.child("manualTotal").exists()) o.setManualTotal(dbl(s, "manualTotal"));
        if (s.child("dueAt").exists()) {
            long due = lng(s, "dueAt");
            o.setDueAt(due > 0 ? due : null);
        }
        if (s.child("receivedPayoutOverride").exists()) o.setReceivedPayoutOverride(dbl(s, "receivedPayoutOverride"));
        if (s.child("completedPayoutOverride").exists()) o.setCompletedPayoutOverride(dbl(s, "completedPayoutOverride"));
        String cf = str(s, "customFields");
        o.setCustomFields(cf.isEmpty() ? null : cf);
        String recEu = str(s, "receivedByEmployeeUuid");
        if (!recEu.isEmpty() && empUuidToLocalId.containsKey(recEu)) {
            o.setReceivedByEmployeeId(empUuidToLocalId.get(recEu));
        }
        String compEu = str(s, "completedByEmployeeUuid");
        if (!compEu.isEmpty() && empUuidToLocalId.containsKey(compEu)) {
            o.setCompletedByEmployeeId(empUuidToLocalId.get(compEu));
        }

        List<OrderItem> items = new ArrayList<>();
        for (DataSnapshot is : s.child("items").getChildren()) {
            String pu = str(is, "partUuid");
            int localPartId = (!pu.isEmpty() && partUuidToLocalId.containsKey(pu)) ? partUuidToLocalId.get(pu) : 0;
            OrderItem item = new OrderItem(0, localPartId, str(is, "partName"),
                    (int) lng(is, "quantity"), dbl(is, "price"));
            item.setBuyCost(dbl(is, "buyCost"));
            item.setStockDeducted(bool(is, "stockDeducted", false));
            items.add(item);
        }

        OrderWithItems owi = new OrderWithItems();
        owi.order = o;
        owi.items = items;
        return owi;
    }

    private static Map<String, Object> mapHistory(HistoryLog h) {
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", h.getUuid());
        m.put("category", safe(h.getCategory()));
        m.put("action", safe(h.getAction()));
        m.put("description", safe(h.getDescription()));
        m.put("timestamp", h.getTimestamp());
        m.put("authorId", h.getAuthorId());
        m.put("authorName", safe(h.getAuthorName()));
        return m;
    }

    @Nullable
    private static HistoryLog parseHistory(DataSnapshot s) {
        String uuid = strOrKey(s);
        if (uuid.isEmpty()) return null;
        HistoryLog h = new HistoryLog(str(s, "category"), str(s, "action"), str(s, "description"));
        h.setUuid(uuid);
        h.setTimestamp(lng(s, "timestamp"));
        h.setAuthorId((int) lng(s, "authorId"));
        String a = str(s, "authorName");
        h.setAuthorName(a.isEmpty() ? null : a);
        return h;
    }

    private static Map<String, Object> mapReceipt(StockReceipt r, Map<Integer, String> partLocalToUuid) {
        Map<String, Object> m = new HashMap<>();
        m.put("uuid", r.getUuid());
        String pu = (r.getPartUuid() != null && !r.getPartUuid().isEmpty())
                ? r.getPartUuid() : partLocalToUuid.get(r.getPartId());
        m.put("partUuid", safe(pu));
        m.put("partName", safe(r.getPartName()));
        m.put("quantity", r.getQuantity());
        m.put("buyPrice", r.getBuyPrice());
        m.put("avgBuyPriceAfter", r.getAvgBuyPriceAfter());
        m.put("timestamp", r.getTimestamp());
        m.put("authorId", r.getAuthorId());
        m.put("authorName", safe(r.getAuthorName()));
        return m;
    }

    @Nullable
    private static StockReceipt parseReceipt(DataSnapshot s, Map<String, Integer> partUuidToLocalId) {
        String uuid = strOrKey(s);
        if (uuid.isEmpty()) return null;
        StockReceipt r = new StockReceipt();
        r.setUuid(uuid);
        String pu = str(s, "partUuid");
        r.setPartUuid(pu.isEmpty() ? null : pu);
        r.setPartId(!pu.isEmpty() && partUuidToLocalId.containsKey(pu) ? partUuidToLocalId.get(pu) : 0);
        r.setPartName(str(s, "partName"));
        r.setQuantity((int) lng(s, "quantity"));
        r.setBuyPrice(dbl(s, "buyPrice"));
        r.setAvgBuyPriceAfter(dbl(s, "avgBuyPriceAfter"));
        r.setTimestamp(lng(s, "timestamp"));
        r.setAuthorId((int) lng(s, "authorId"));
        String a = str(s, "authorName");
        r.setAuthorName(a.isEmpty() ? null : a);
        return r;
    }

    private static String safe(@Nullable String s) { return s != null ? s : ""; }
    private static String strOrKey(DataSnapshot s) {
        String u = str(s, "uuid");
        return !u.isEmpty() ? u : (s.getKey() != null ? s.getKey() : "");
    }
    private static String str(DataSnapshot s, String key) {
        Object v = s.child(key).getValue();
        return v != null ? String.valueOf(v) : "";
    }
    private static long lng(DataSnapshot s, String key) {
        return toLong(s.child(key).getValue());
    }
    private static long toLong(@Nullable Object v) {
        if (v instanceof Number) return ((Number) v).longValue();
        try { return v != null ? Long.parseLong(String.valueOf(v)) : 0L; }
        catch (Exception e) { return 0L; }
    }
    private static double dbl(DataSnapshot s, String key) {
        Object v = s.child(key).getValue();
        if (v instanceof Number) return ((Number) v).doubleValue();
        try { return v != null ? Double.parseDouble(String.valueOf(v)) : 0.0; }
        catch (Exception e) { return 0.0; }
    }
    private static boolean bool(DataSnapshot s, String key, boolean def) {
        Object v = s.child(key).getValue();
        if (v instanceof Boolean) return (Boolean) v;
        return def;
    }
}
