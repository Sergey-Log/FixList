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
            AppDatabase db = AppDatabase.getInstance(ctx);
            SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

            // Очищаем текущие данные перед импортом
            db.orderDao().deleteAllOrders();
            db.clientDao().deleteAllClients();
            db.partDao().deleteAllParts();
            db.employeeDao().deleteAll();
            db.cashOperationDao().deleteAll();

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
                    db.clientDao().insertClient(c);
                }
            }

            JSONArray jP = root.optJSONArray("parts");
            if (jP != null) {
                for (int i = 0; i < jP.length(); i++) {
                    JSONObject o = jP.getJSONObject(i);
                    Part p = new Part();
                    p.setName(o.optString("name", ""));
                    p.setArticle(o.optString("article", ""));
                    p.setQuantity(o.optInt("quantity", 0));
                    p.setBuyPrice(o.optDouble("buyPrice", 0));
                    p.setSellPrice(o.optDouble("sellPrice", 0));
                    db.partDao().insert(p);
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
                    order.setUpdatedAt(createdAt);

                    List<OrderItem> items = new ArrayList<>();
                    JSONArray ji = o.optJSONArray("parts");
                    if (ji != null) {
                        for (int j = 0; j < ji.length(); j++) {
                            JSONObject io = ji.getJSONObject(j);
                            OrderItem item = new OrderItem();
                            item.setPartName(io.optString("partName", ""));
                            item.setQuantity(io.optInt("quantity", 0));
                            item.setPrice(io.optDouble("sellPrice", 0));
                            item.setBuyCost(io.optDouble("buyCost", 0));
                            items.add(item);
                        }
                    }
                    db.orderDao().insertOrderWithItems(order, items);
                }
            }
            return true;
        } catch (Exception e) {
            Log.e("JsonImport", e.getMessage(), e);
            return false;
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
