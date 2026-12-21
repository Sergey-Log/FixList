package com.fixlist.utils;

import android.content.Context;
import androidx.annotation.NonNull;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.*;
import com.fixlist.data.database.model.OrderWithItems;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.*;
import java.util.*;
import java.util.concurrent.*;

public class FirebaseDataSync {
    private final DatabaseReference root;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    public FirebaseDataSync() {
        root = FirebaseDatabase.getInstance().getReference("users");
    }

    private String uid() {
        com.google.firebase.auth.FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        return u != null ? u.getUid() : "";
    }

    public void pushAllData(@NonNull Context ctx) {
        if (uid().isEmpty()) return;
        PremiumAccessGate.refreshBlockedStatus(ctx);
        exec.execute(() -> {
            AppDatabase db = AppDatabase.getInstance(ctx);
            push("parts", db.partDao().getAllPartsSync(), this::partMap);
            push("clients", db.clientDao().getAllClientsSync(), this::clientMap);
            push("employees", db.employeeDao().getAllSync(), this::employeeMap);
            push("cash_operations", db.cashOperationDao().getAllSync(), this::cashMap);
            push("history_log", db.historyLogDao().getAllSync(), this::historyMap);
            push("stock_receipts", db.stockReceiptDao().getAllSync(), this::receiptMap);
            pushOrders(db.orderDao().getAllOrdersWithItemsSync());
        });
    }

    private <T> void push(String node, List<T> list, java.util.function.Function<T,Map<String,Object>> mapper) {
        DatabaseReference ref = root.child(uid()).child(node);
        ref.removeValue();
        for (T item : list) {
            Map<String,Object> m = mapper.apply(item);
            ref.child(String.valueOf(m.get("id"))).setValue(m);
        }
    }

    private Map<String,Object> partMap(Part p) {
        Map<String,Object> m = new HashMap<>();
        m.put("id",p.getId()); m.put("name",safe(p.getName())); m.put("article",safe(p.getArticle()));
        m.put("quantity",p.getQuantity()); m.put("buyPrice",p.getBuyPrice()); m.put("sellPrice",p.getSellPrice());
        m.put("location", safe(p.getLocation()));
        return m;
    }

    private Map<String,Object> clientMap(Client c) {
        Map<String,Object> m = new HashMap<>();
        m.put("id",c.getId()); m.put("name",safe(c.getName())); m.put("phone",safe(c.getPhone()));
        m.put("email",safe(c.getEmail())); m.put("address",safe(c.getAddress())); m.put("notes",safe(c.getNotes()));
        m.put("createdAt",c.getCreatedAt());
        m.put("extraPhones", safe(c.getExtraPhones()));
        m.put("consentObtained", c.isConsentObtained());
        if (c.getConsentDate() != null) m.put("consentDate", c.getConsentDate());
        return m;
    }

    private Map<String,Object> employeeMap(Employee e) {
        Map<String,Object> m = new HashMap<>();
        m.put("id",e.getId()); m.put("name",safe(e.getName())); m.put("role",safe(e.getRole()));
        // Права, признак доступа и солёный PBKDF2-хэш PIN переносятся в аккаунт бизнеса,
        // чтобы на другом устройстве работала проверка паролей ролей (открытый PIN не хранится).
        m.put("permissions", e.getPermissions());
        m.put("appAccess", e.isAppAccess());
        if (e.getPinHash() != null && !e.getPinHash().isEmpty()
                && e.getPinSalt() != null && !e.getPinSalt().isEmpty()) {
            m.put("pinHash", e.getPinHash());
            m.put("pinSalt", e.getPinSalt());
        }
        return m;
    }

    private Map<String,Object> cashMap(CashOperation c) {
        Map<String,Object> m = new HashMap<>();
        m.put("id",c.getId()); m.put("amount",c.getAmount());
        m.put("description",safe(c.getDescription())); m.put("timestamp",c.getTimestamp());
        m.put("type", c.getType());
        return m;
    }

    private Map<String,Object> historyMap(HistoryLog h) {
        Map<String,Object> m = new HashMap<>();
        m.put("id",h.getId()); m.put("category",safe(h.getCategory())); m.put("action",safe(h.getAction()));
        m.put("description",safe(h.getDescription())); m.put("timestamp",h.getTimestamp());
        m.put("authorId", h.getAuthorId()); m.put("authorName", safe(h.getAuthorName()));
        return m;
    }

    private Map<String,Object> receiptMap(StockReceipt r) {
        Map<String,Object> m = new HashMap<>();
        m.put("id", r.getId()); m.put("partId", r.getPartId()); m.put("partName", safe(r.getPartName()));
        m.put("quantity", r.getQuantity()); m.put("buyPrice", r.getBuyPrice());
        m.put("avgBuyPriceAfter", r.getAvgBuyPriceAfter()); m.put("timestamp", r.getTimestamp());
        m.put("authorId", r.getAuthorId()); m.put("authorName", safe(r.getAuthorName()));
        return m;
    }

    private void pushOrders(List<OrderWithItems> orders) {
        DatabaseReference ref = root.child(uid()).child("orders");
        ref.removeValue();
        for (OrderWithItems owi : orders) {
            Order o = owi.order;
            Map<String,Object> m = new HashMap<>();
            m.put("id",o.getId()); m.put("clientName",safe(o.getClientName())); m.put("clientPhone",safe(o.getClientPhone()));
            m.put("deviceInfo",safe(o.getDeviceInfo())); m.put("problem",safe(o.getProblem()));
            m.put("status",o.getStatus()); m.put("workPrice",o.getWorkPrice());
            m.put("paymentStatus",o.getPaymentStatus());
            m.put("receivedByEmployeeId", o.getReceivedByEmployeeId() != null ? o.getReceivedByEmployeeId() : 0);
            m.put("completedByEmployeeId", o.getCompletedByEmployeeId() != null ? o.getCompletedByEmployeeId() : 0);
            m.put("createdAt",o.getCreatedAt()); m.put("updatedAt",o.getUpdatedAt());
            // Поля, добавленные позже (баг: раньше не синхронизировались вообще — терялись
            // молча при каждом pull после push с другого устройства). Nullable-поля просто
            // не кладём в map, если они null — на Firebase это равнозначно отсутствию узла,
            // и симметрично читается через dblOrNull()/longOrNull() при pull.
            m.put("notified", o.isNotified());
            m.put("statusChangedAt", o.getStatusChangedAt());
            if (o.getManualTotal() != null) m.put("manualTotal", o.getManualTotal());
            if (o.getDueAt() != null) m.put("dueAt", o.getDueAt());
            if (o.getReceivedPayoutOverride() != null) m.put("receivedPayoutOverride", o.getReceivedPayoutOverride());
            if (o.getCompletedPayoutOverride() != null) m.put("completedPayoutOverride", o.getCompletedPayoutOverride());
            if (o.getCustomFields() != null) m.put("customFields", o.getCustomFields());
            Map<String,Object> items = new HashMap<>();
            for (OrderItem i : owi.getItemsSafe()) {
                Map<String,Object> im = new HashMap<>();
                im.put("partId", i.getPartId());
                im.put("partName",safe(i.getPartName())); im.put("quantity",i.getQuantity());
                im.put("price",i.getPrice()); im.put("buyCost",i.getBuyCost());
                im.put("stockDeducted", i.isStockDeducted());
                items.put(String.valueOf(i.getId()), im);
            }
            m.put("items", items);
            ref.child(String.valueOf(o.getId())).setValue(m);
        }
    }

    public interface SyncCallback { void onComplete(); void onError(String msg); }

    public void pullAllData(@NonNull Context ctx, @NonNull SyncCallback cb) {
        if (uid().isEmpty()) { cb.onError("Не авторизован"); return; }
        PremiumAccessGate.refreshBlockedStatus(ctx);
        root.child(uid()).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snap) {
                exec.execute(() -> {
                    try {
                        AppDatabase db = AppDatabase.getInstance(ctx);
                        db.employeeDao().deleteAll();
                        for (DataSnapshot s : snap.child("employees").getChildren()) {
                            Employee emp = new Employee(); emp.setId(intV(s,"id")); emp.setName(str(s,"name"));
                            emp.setRole(str(s,"role"));
                            emp.setPermissions(intV(s,"permissions"));
                            emp.setAppAccess(boolV(s,"appAccess"));
                            String pinHash = str(s,"pinHash");
                            String pinSalt = str(s,"pinSalt");
                            if (!pinHash.isEmpty() && !pinSalt.isEmpty()) {
                                emp.setPinHash(pinHash);
                                emp.setPinSalt(pinSalt);
                            }
                            db.employeeDao().insert(emp);
                        }
                        db.cashOperationDao().deleteAll();
                        for (DataSnapshot s : snap.child("cash_operations").getChildren()) {
                            CashOperation c = new CashOperation(); c.setAmount(dblV(s,"amount"));
                            c.setDescription(str(s,"description")); c.setTimestamp(longV(s,"timestamp")); c.setType(intV(s,"type"));
                            db.cashOperationDao().insert(c);
                        }
                        db.historyLogDao().deleteAll();
                        for (DataSnapshot s : snap.child("history_log").getChildren()) {
                            HistoryLog h = new HistoryLog(str(s,"category"), str(s,"action"), str(s,"description"));
                            h.setTimestamp(longV(s,"timestamp"));
                            h.setAuthorId(intV(s,"authorId"));
                            String histAuthor = str(s,"authorName");
                            h.setAuthorName(histAuthor.isEmpty() ? null : histAuthor);
                            db.historyLogDao().insert(h);
                        }
                        db.partDao().deleteAllParts();
                        for (DataSnapshot s : snap.child("parts").getChildren()) {
                            Part p = new Part();
                            // id сохраняется: на запчасть ссылаются позиции заказов (partId) и история приходов.
                            p.setId(intV(s,"id"));
                            p.setName(str(s,"name")); p.setArticle(str(s,"article"));
                            p.setQuantity(intV(s,"quantity")); p.setBuyPrice(dblV(s,"buyPrice")); p.setSellPrice(dblV(s,"sellPrice"));
                            p.setLocation(str(s,"location"));
                            db.partDao().insert(p);
                        }
                        db.stockReceiptDao().deleteAll();
                        for (DataSnapshot s : snap.child("stock_receipts").getChildren()) {
                            StockReceipt r = new StockReceipt();
                            r.setPartId(intV(s,"partId")); r.setPartName(str(s,"partName"));
                            r.setQuantity(intV(s,"quantity")); r.setBuyPrice(dblV(s,"buyPrice"));
                            r.setAvgBuyPriceAfter(dblV(s,"avgBuyPriceAfter")); r.setTimestamp(longV(s,"timestamp"));
                            r.setAuthorId(intV(s,"authorId"));
                            String recAuthor = str(s,"authorName");
                            r.setAuthorName(recAuthor.isEmpty() ? null : recAuthor);
                            db.stockReceiptDao().insert(r);
                        }
                        db.clientDao().deleteAllClients();
                        for (DataSnapshot s : snap.child("clients").getChildren()) {
                            Client c = new Client(); c.setName(str(s,"name")); c.setPhone(str(s,"phone"));
                            c.setEmail(str(s,"email")); c.setAddress(str(s,"address")); c.setNotes(str(s,"notes"));
                            c.setCreatedAt(longV(s,"createdAt"));
                            c.setExtraPhones(str(s,"extraPhones"));
                            c.setConsentObtained(boolV(s,"consentObtained"));
                            c.setConsentDate(longOrNull(s,"consentDate"));
                            db.clientDao().insertClient(c);
                        }
                        db.orderDao().deleteAllOrders();
                        for (DataSnapshot s : snap.child("orders").getChildren()) {
                            Order o = new Order(); o.setClientName(str(s,"clientName")); o.setClientPhone(str(s,"clientPhone"));
                            o.setDeviceInfo(str(s,"deviceInfo")); o.setProblem(str(s,"problem"));
                            o.setStatus(intV(s,"status")); o.setWorkPrice(dblV(s,"workPrice"));
                            o.setPaymentStatus(intV(s,"paymentStatus"));
                            int receivedId = intV(s,"receivedByEmployeeId");
                            int completedId = intV(s,"completedByEmployeeId");
                            o.setReceivedByEmployeeId(receivedId != 0 ? receivedId : null);
                            o.setCompletedByEmployeeId(completedId != 0 ? completedId : null);
                            o.setCreatedAt(longV(s,"createdAt")); o.setUpdatedAt(longV(s,"updatedAt"));
                            // Баг (см. push выше): раньше эти поля молча терялись при синхронизации.
                            o.setNotified(s.child("notified").getValue() != null
                                    && Boolean.TRUE.equals(s.child("notified").getValue()));
                            Long statusChangedAt = longOrNull(s,"statusChangedAt");
                            o.setStatusChangedAt(statusChangedAt != null ? statusChangedAt : o.getCreatedAt());
                            o.setManualTotal(dblOrNull(s,"manualTotal"));
                            o.setDueAt(longOrNull(s,"dueAt"));
                            o.setReceivedPayoutOverride(dblOrNull(s,"receivedPayoutOverride"));
                            o.setCompletedPayoutOverride(dblOrNull(s,"completedPayoutOverride"));
                            String customFields = str(s,"customFields");
                            o.setCustomFields(customFields.isEmpty() ? null : customFields);
                            int oid = (int) db.orderDao().insertOrder(o);
                            for (DataSnapshot i : s.child("items").getChildren()) {
                                OrderItem item = new OrderItem(); item.setOrderId(oid);
                                item.setPartId(intV(i,"partId"));
                                item.setPartName(str(i,"partName")); item.setQuantity(intV(i,"quantity"));
                                item.setPrice(dblV(i,"price")); item.setBuyCost(dblV(i,"buyCost"));
                                item.setStockDeducted(boolV(i,"stockDeducted"));
                                db.orderDao().insertOrderItem(item);
                            }
                        }
                        // Утечка файлов (аудит): фото не входят в облачный снимок (см. push
                        // выше — photoPath нигде не пушится), поэтому после полной замены
                        // parts/orders выше ранее сохранённые файлы гарантированно осиротели.
                        com.fixlist.utils.PhotoStorageHelper.cleanupOrphans(ctx, java.util.Collections.emptySet());
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(cb::onComplete);
                    } catch (Exception e) {
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> cb.onError(e.getMessage()));
                    }
                });
            }
            @Override public void onCancelled(@NonNull DatabaseError e) { cb.onError(e.getMessage()); }
        });
    }

    private String safe(String s) { return s != null ? s : ""; }
    private String str(DataSnapshot s, String k) { Object v=s.child(k).getValue(); return v!=null?v.toString():""; }
    private int intV(DataSnapshot s, String k) { Object v=s.child(k).getValue(); if(v instanceof Long) return ((Long)v).intValue(); return 0; }
    private double dblV(DataSnapshot s, String k) { Object v=s.child(k).getValue(); if(v instanceof Double) return (Double)v; if(v instanceof Long) return ((Long)v).doubleValue(); return 0.0; }
    private long longV(DataSnapshot s, String k) { Object v=s.child(k).getValue(); if(v instanceof Long) return (Long)v; return 0L; }
    private boolean boolV(DataSnapshot s, String k) { Object v=s.child(k).getValue(); if(v instanceof Boolean) return (Boolean)v; return false; }
    /** В отличие от dblV — различает "поля нет" (null, авторасчёт) и "поле = 0". */
    private Double dblOrNull(DataSnapshot s, String k) {
        DataSnapshot child = s.child(k);
        if (!child.exists()) return null;
        Object v = child.getValue();
        if (v instanceof Double) return (Double) v;
        if (v instanceof Long) return ((Long) v).doubleValue();
        return null;
    }
    /** В отличие от longV — различает "поля нет" (null, дедлайн не задан) и "поле = 0". */
    private Long longOrNull(DataSnapshot s, String k) {
        DataSnapshot child = s.child(k);
        if (!child.exists()) return null;
        Object v = child.getValue();
        if (v instanceof Long) return (Long) v;
        return null;
    }
}
