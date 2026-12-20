package com.fixlist.utils;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Импорт данных (клиенты, запчасти, заказы) из JSON-файла,
 * созданного {@link JsonExportHelper}. Полностью заменяет содержимое
 * локальных таблиц parts/clients/orders данными из файла.
 */
public class JsonImportHelper {

    public static boolean importFromJson(Context ctx, Uri uri) {
        try {
            String text = readAll(ctx, uri);
            JSONObject root = new JSONObject(text);

            // Версия формата проверяется ДО очистки таблиц: файл от более новой версии приложения
            // нельзя читать вслепую, иначе данные были бы стёрты и восстановлены не полностью.
            // Файлы без поля formatVersion считаются версией 1.
            int formatVersion = root.optInt("formatVersion", 1);
            if (formatVersion > JsonExportHelper.FORMAT_VERSION) {
                Log.e("JsonImport", "Unsupported backup formatVersion=" + formatVersion
                        + ", supported up to " + JsonExportHelper.FORMAT_VERSION);
                return false;
            }

            AppDatabase db = AppDatabase.getInstance(ctx);
            SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

            // Атомарная замена таблиц в одной транзакции Room: при ошибке разбора или записи
            // в середине файла старые данные на устройстве остаются нетронутыми.
            db.runInTransaction(() -> {
                try {
                    importTablesInTransaction(db, root, df);
                } catch (JSONException e) {
                    throw new ImportFailureException(e);
                }
            });
            // Тип бизнеса и профили полей. Старые бэкапы без этих ключей настройки не меняют.
            // Делается после успешной транзакции БД: при ошибке выше настройки остаются прежними.
            com.fixlist.profile.ProfileStore.importFrom(root,
                    ctx.getSharedPreferences(com.fixlist.profile.ProfileStore.PREFS_NAME, Context.MODE_PRIVATE));

            // Утечка файлов (аудит, пункт 3, системный случай): бэкап не содержит фото
            // (см. JsonExportHelper) — после полной замены parts/orders выше все ранее
            // сохранённые файлы в order_photos гарантированно ни на что не ссылаются.
            // Чистим их, иначе после каждого импорта диск бы забивался безвозвратно.
            com.fixlist.utils.PhotoStorageHelper.cleanupOrphans(ctx, java.util.Collections.emptySet());
            return true;
        } catch (Exception e) {
            Log.e("JsonImport", e.getMessage(), e);
            return false;
        }
    }

    private static final class ImportFailureException extends RuntimeException {
        ImportFailureException(Throwable cause) { super(cause); }
    }

    private static void importTablesInTransaction(AppDatabase db, JSONObject root, SimpleDateFormat df) throws JSONException {
        // Очищаем текущие данные перед импортом
        db.orderDao().deleteAllOrders();
        db.clientDao().deleteAllClients();
        db.partDao().deleteAllParts();
        db.employeeDao().deleteAll();
        db.cashOperationDao().deleteAll();
        db.stockReceiptDao().deleteAll();
        db.syncTombstoneDao().deleteAll();
        db.stockMovementDao().deleteAll();

        // Сотрудники импортируются первыми и с сохранением исходных id,
        // т.к. на них ссылаются заказы (receivedByEmployeeId/completedByEmployeeId)
        JSONArray jEmp = root.optJSONArray("employees");
        if (jEmp != null) {
            for (int i = 0; i < jEmp.length(); i++) {
                JSONObject o = jEmp.getJSONObject(i);
                Employee emp = new Employee();
                emp.setId(o.optInt("id", 0));
                emp.setName(o.optString("name", ""));
                emp.setRole(o.optString("role", Employee.ROLE_EMPLOYEE));
                emp.setPermissions(o.optInt("permissions", 0));
                emp.setAppAccess(o.optBoolean("appAccess", false));
                String empUuid = o.optString("uuid", "");
                if (!empUuid.isEmpty()) emp.setUuid(empUuid);
                long empUpd = o.optLong("updatedAt", 0);
                if (empUpd > 0) emp.setUpdatedAt(empUpd);
                String fbUid = o.optString("firebaseUid", "");
                emp.setFirebaseUid(fbUid.isEmpty() ? null : fbUid);
                db.employeeDao().insert(emp);
            }
        }

        JSONArray jCash = root.optJSONArray("cash_operations");
        if (jCash != null) {
            for (int i = 0; i < jCash.length(); i++) {
                JSONObject o = jCash.getJSONObject(i);
                CashOperation c = new CashOperation();
                c.setAmount(o.optDouble("amount", 0));
                c.setDescription(o.optString("description", ""));
                c.setTimestamp(o.optLong("timestamp", System.currentTimeMillis()));
                c.setType(o.optInt("type", CashOperation.TYPE_WITHDRAWAL));
                String cashUuid = o.optString("uuid", "");
                if (!cashUuid.isEmpty()) c.setUuid(cashUuid);
                long cashUpd = o.optLong("updatedAt", 0);
                if (cashUpd > 0) c.setUpdatedAt(cashUpd);
                db.cashOperationDao().insert(c);
            }
        }

        JSONArray jC = root.optJSONArray("clients");
        if (jC != null) {
            for (int i = 0; i < jC.length(); i++) {
                JSONObject o = jC.getJSONObject(i);
                Client c = new Client();
                c.setName(o.optString("name", ""));
                c.setPhone(o.optString("phone", ""));
                c.setEmail(o.optString("email", ""));
                c.setAddress(o.optString("address", ""));
                c.setNotes(o.optString("notes", ""));
                c.setCreatedAt(parseDate(df, o.optString("createdAt", null)));
                String extraPhones = o.optString("extraPhones", "");
                c.setExtraPhones(extraPhones.isEmpty() ? null : extraPhones);
                c.setConsentObtained(o.optBoolean("consentObtained", false));
                Long consentDate = parseDateOrNull(df, o.optString("consentDate", null));
                c.setConsentDate(consentDate);
                String clientUuid = o.optString("uuid", "");
                if (!clientUuid.isEmpty()) c.setUuid(clientUuid);
                long clientUpd = o.optLong("updatedAt", 0);
                if (clientUpd > 0) c.setUpdatedAt(clientUpd);
                db.clientDao().insertClient(c);
            }
        }

        JSONArray jP = root.optJSONArray("parts");
        if (jP != null) {
            for (int i = 0; i < jP.length(); i++) {
                JSONObject o = jP.getJSONObject(i);
                Part p = new Part();
                // id сохраняется: на запчасти ссылаются позиции заказов (partId) и история приходов.
                // В старых файлах без id остаётся 0, и номер присваивается автоматически.
                p.setId(o.optInt("id", 0));
                p.setName(o.optString("name", ""));
                p.setArticle(o.optString("article", ""));
                p.setQuantity(o.optInt("quantity", 0));
                p.setBuyPrice(o.optDouble("buyPrice", 0));
                p.setSellPrice(o.optDouble("sellPrice", 0));
                p.setLocation(o.optString("location", ""));
                String partUuid = o.optString("uuid", "");
                if (!partUuid.isEmpty()) p.setUuid(partUuid);
                long partUpd = o.optLong("updatedAt", 0);
                if (partUpd > 0) p.setUpdatedAt(partUpd);
                db.partDao().insert(p);
            }
        }

        JSONArray jRec = root.optJSONArray("stock_receipts");
        if (jRec != null) {
            for (int i = 0; i < jRec.length(); i++) {
                JSONObject o = jRec.getJSONObject(i);
                StockReceipt r = new StockReceipt();
                r.setPartId(o.optInt("partId", 0));
                r.setPartName(o.optString("partName", ""));
                r.setQuantity(o.optInt("quantity", 0));
                r.setBuyPrice(o.optDouble("buyPrice", 0));
                r.setAvgBuyPriceAfter(o.optDouble("avgBuyPriceAfter", 0));
                r.setTimestamp(o.optLong("timestamp", System.currentTimeMillis()));
                r.setAuthorId(o.optInt("authorId", 0));
                String authorName = o.optString("authorName", "");
                r.setAuthorName(authorName.isEmpty() ? null : authorName);
                String recUuid = o.optString("uuid", "");
                if (!recUuid.isEmpty()) r.setUuid(recUuid);
                String recPartUuid = o.optString("partUuid", "");
                r.setPartUuid(recPartUuid.isEmpty() ? null : recPartUuid);
                db.stockReceiptDao().insert(r);
            }
        }

        JSONArray jO = root.optJSONArray("orders");
        if (jO != null) {
            for (int i = 0; i < jO.length(); i++) {
                JSONObject o = jO.getJSONObject(i);
                Order order = new Order();
                order.setClientName(o.optString("clientName", ""));
                order.setClientPhone(o.optString("clientPhone", ""));
                order.setDeviceInfo(o.optString("device", ""));
                order.setProblem(o.optString("problem", ""));
                order.setStatus(o.optInt("status", 0));
                order.setWorkPrice(o.optDouble("workPrice", 0));
                order.setPaymentStatus(o.optInt("paymentStatus", 0));
                int receivedId = o.optInt("receivedByEmployeeId", 0);
                int completedId = o.optInt("completedByEmployeeId", 0);
                order.setReceivedByEmployeeId(receivedId != 0 ? receivedId : null);
                order.setCompletedByEmployeeId(completedId != 0 ? completedId : null);

                long createdAt = parseDate(df, o.optString("createdAt", null));
                order.setCreatedAt(createdAt);
                long orderUpd = o.optLong("updatedAt", 0);
                order.setUpdatedAt(orderUpd > 0 ? orderUpd : createdAt);
                String orderUuid = o.optString("uuid", "");
                if (!orderUuid.isEmpty()) order.setUuid(orderUuid);
                order.setNotified(o.optBoolean("notified", false));
                Long statusChangedAt = parseDateOrNull(df, o.optString("statusChangedAt", null));
                order.setStatusChangedAt(statusChangedAt != null ? statusChangedAt : createdAt);
                order.setManualTotal(o.isNull("manualTotal") ? null : o.optDouble("manualTotal"));
                order.setDueAt(parseDateOrNull(df, o.optString("dueAt", null)));
                order.setReceivedPayoutOverride(o.isNull("receivedPayoutOverride") ? null : o.optDouble("receivedPayoutOverride"));
                order.setCompletedPayoutOverride(o.isNull("completedPayoutOverride") ? null : o.optDouble("completedPayoutOverride"));
                String customFields = o.optString("customFields", "");
                order.setCustomFields(customFields.isEmpty() ? null : customFields);

                List<OrderItem> items = new ArrayList<>();
                JSONArray ji = o.optJSONArray("parts");
                if (ji != null) {
                    for (int j = 0; j < ji.length(); j++) {
                        JSONObject io = ji.getJSONObject(j);
                        OrderItem item = new OrderItem();
                        item.setPartId(io.optInt("partId", 0));
                        item.setPartName(io.optString("partName", ""));
                        item.setQuantity(io.optInt("quantity", 0));
                        item.setPrice(io.optDouble("sellPrice", 0));
                        item.setBuyCost(io.optDouble("buyCost", 0));
                        item.setStockDeducted(io.optBoolean("stockDeducted", false));
                        items.add(item);
                    }
                }
                db.orderDao().insertOrderWithItems(order, items);
            }
        }
    }

    private static long parseDate(SimpleDateFormat df, String value) {
        if (value == null || value.isEmpty()) return System.currentTimeMillis();
        try {
            Date d = df.parse(value);
            return d != null ? d.getTime() : System.currentTimeMillis();
        } catch (Exception e) {
            return System.currentTimeMillis();
        }
    }

    /** В отличие от parseDate — отсутствие значения означает null (не "сейчас"). */
    private static Long parseDateOrNull(SimpleDateFormat df, String value) {
        if (value == null || value.isEmpty()) return null;
        try {
            Date d = df.parse(value);
            return d != null ? d.getTime() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String readAll(Context ctx, Uri uri) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = ctx.getContentResolver().openInputStream(uri);
             BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }
}
