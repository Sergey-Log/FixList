package com.fixlist.utils;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.*;
import com.fixlist.data.database.model.OrderWithItems;
import org.json.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class JsonExportHelper {

    /**
     * Версия формата JSON-бэкапа. 1 = файлы без поля formatVersion (до этапа «Конструктор и права»),
     * 2 = текущий формат. Импорт отказывается открывать файл более новой версии, чем знает.
     */
    public static final int FORMAT_VERSION = 2;

    public static boolean exportToJson(Context ctx, Uri uri) {
        try {
            AppDatabase db = AppDatabase.getInstance(ctx);
            SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            JSONObject root = new JSONObject();
            root.put("exportedAt", df.format(new Date()));
            root.put("app", "FixList");
            root.put("formatVersion", FORMAT_VERSION);

            JSONArray jC = new JSONArray();
            for (Client c : db.clientDao().getAllClientsSync()) {
                JSONObject o=new JSONObject(); o.put("id",c.getId()); o.put("name",s(c.getName()));
                o.put("phone",s(c.getPhone())); o.put("email",s(c.getEmail()));
                o.put("address",s(c.getAddress())); o.put("notes",s(c.getNotes()));
                o.put("createdAt", df.format(new Date(c.getCreatedAt())));
                o.put("extraPhones", s(c.getExtraPhones()));
                o.put("consentObtained", c.isConsentObtained());
                o.put("consentDate", c.getConsentDate() != null ? df.format(new Date(c.getConsentDate())) : JSONObject.NULL);
                o.put("uuid", s(c.getUuid()));
                o.put("updatedAt", c.getUpdatedAt());
                jC.put(o);
            }
            root.put("clients", jC);

            JSONArray jP = new JSONArray();
            for (Part p : db.partDao().getAllPartsSync()) {
                JSONObject o=new JSONObject(); o.put("id",p.getId()); o.put("name",s(p.getName()));
                o.put("article",s(p.getArticle())); o.put("quantity",p.getQuantity());
                o.put("buyPrice",p.getBuyPrice()); o.put("sellPrice",p.getSellPrice());
                o.put("location", s(p.getLocation()));
                o.put("uuid", s(p.getUuid()));
                o.put("updatedAt", p.getUpdatedAt());
                jP.put(o);
            }
            root.put("parts", jP);

            JSONArray jO = new JSONArray();
            for (OrderWithItems owi : db.orderDao().getAllOrdersWithItemsSync()) {
                JSONObject o=new JSONObject(); o.put("id",owi.order.getId());
                o.put("clientName",s(owi.order.getClientName())); o.put("clientPhone",s(owi.order.getClientPhone()));
                o.put("device",s(owi.order.getDeviceInfo())); o.put("problem",s(owi.order.getProblem()));
                o.put("status",owi.order.getStatus()); o.put("workPrice",owi.order.getWorkPrice());
                o.put("paymentStatus",owi.order.getPaymentStatus());
                o.put("receivedByEmployeeId", owi.order.getReceivedByEmployeeId() != null ? owi.order.getReceivedByEmployeeId() : 0);
                o.put("completedByEmployeeId", owi.order.getCompletedByEmployeeId() != null ? owi.order.getCompletedByEmployeeId() : 0);
                o.put("totalPrice",owi.getTotalPrice()); o.put("profit",owi.getProfit());
                o.put("createdAt",df.format(new Date(owi.order.getCreatedAt())));
                // Баг (аудит): раньше эти поля не входили в бэкап и молча терялись при
                // восстановлении. org.json пропускает null через put(), поэтому для
                // nullable-полей используем JSONObject.NULL явно, если значение не задано.
                o.put("notified", owi.order.isNotified());
                o.put("statusChangedAt", df.format(new Date(owi.order.getStatusChangedAt())));
                o.put("manualTotal", owi.order.getManualTotal() != null ? owi.order.getManualTotal() : JSONObject.NULL);
                o.put("dueAt", owi.order.getDueAt() != null ? df.format(new Date(owi.order.getDueAt())) : JSONObject.NULL);
                o.put("receivedPayoutOverride", owi.order.getReceivedPayoutOverride() != null ? owi.order.getReceivedPayoutOverride() : JSONObject.NULL);
                o.put("completedPayoutOverride", owi.order.getCompletedPayoutOverride() != null ? owi.order.getCompletedPayoutOverride() : JSONObject.NULL);
                // Значения полей карточки заказа (JSON-строка); пусто = у заказа нет customFields.
                o.put("customFields", s(owi.order.getCustomFields()));
                o.put("uuid", s(owi.order.getUuid()));
                o.put("updatedAt", owi.order.getUpdatedAt());
                JSONArray ji=new JSONArray();
                for (OrderItem i : owi.getItemsSafe()) {
                    JSONObject io=new JSONObject(); io.put("partId", i.getPartId()); io.put("partName",s(i.getPartName()));
                    io.put("quantity",i.getQuantity()); io.put("sellPrice",i.getPrice());
                    io.put("buyCost",i.getBuyCost());
                    io.put("stockDeducted", i.isStockDeducted()); ji.put(io);
                }
                o.put("parts",ji); jO.put(o);
            }
            root.put("orders", jO);

            JSONArray jE = new JSONArray();
            for (Employee e : db.employeeDao().getAllSync()) {
                JSONObject o=new JSONObject(); o.put("id",e.getId()); o.put("name",s(e.getName())); o.put("role",s(e.getRole()));
                // Права и признак доступа в приложение переносятся, хэш PIN и соль НЕ экспортируются:
                // после восстановления PIN сотрудникам задаёт владелец.
                o.put("permissions", e.getPermissions());
                o.put("appAccess", e.isAppAccess());
                o.put("uuid", s(e.getUuid()));
                o.put("updatedAt", e.getUpdatedAt());
                o.put("firebaseUid", s(e.getFirebaseUid()));
                jE.put(o);
            }
            root.put("employees", jE);

            JSONArray jCash = new JSONArray();
            for (CashOperation c : db.cashOperationDao().getAllSync()) {
                JSONObject o=new JSONObject(); o.put("amount",c.getAmount());
                o.put("description",s(c.getDescription())); o.put("timestamp",c.getTimestamp()); o.put("type",c.getType());
                o.put("uuid", s(c.getUuid())); o.put("updatedAt", c.getUpdatedAt());
                jCash.put(o);
            }
            root.put("cash_operations", jCash);

            JSONArray jRec = new JSONArray();
            for (StockReceipt r : db.stockReceiptDao().getAllSync()) {
                JSONObject o = new JSONObject();
                o.put("partId", r.getPartId()); o.put("partName", s(r.getPartName()));
                o.put("quantity", r.getQuantity()); o.put("buyPrice", r.getBuyPrice());
                o.put("avgBuyPriceAfter", r.getAvgBuyPriceAfter()); o.put("timestamp", r.getTimestamp());
                o.put("authorId", r.getAuthorId()); o.put("authorName", s(r.getAuthorName()));
                o.put("uuid", s(r.getUuid())); o.put("partUuid", s(r.getPartUuid()));
                jRec.put(o);
            }
            root.put("stock_receipts", jRec);

            // Выбранный тип бизнеса и профили полей карточки заказа (настройки, а не таблицы БД).
            com.fixlist.profile.ProfileStore.exportTo(root,
                    ctx.getSharedPreferences(com.fixlist.profile.ProfileStore.PREFS_NAME, Context.MODE_PRIVATE));

            try (OutputStream os=ctx.getContentResolver().openOutputStream(uri);
                 OutputStreamWriter w=new OutputStreamWriter(os,"UTF-8")) {
                w.write(root.toString(2)); w.flush(); return true;
            }
        } catch (Exception e) { Log.e("JsonExport",e.getMessage(),e); return false; }
    }
    private static String s(String v) { return v!=null?v:""; }
}
