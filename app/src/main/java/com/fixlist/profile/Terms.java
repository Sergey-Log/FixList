package com.fixlist.profile;

import android.content.Context;

import com.fixlist.R;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Настраиваемые названия: вкладки «Заказы» и «Клиенты» и подписи «Кто принял» и «Кто выполнил».
 * Названия задаются в именительном падеже на двух языках. Подстановка с изменением по падежам
 * в остальных текстах приложения не делается, поэтому они остаются прежними.
 */
public final class Terms {

    public static final String ORDERS = "orders";
    public static final String CLIENTS = "clients";
    public static final String RECEIVED_BY = "received_by";
    public static final String COMPLETED_BY = "completed_by";

    private Terms() {}

    public static String[] keys() {
        return new String[] { ORDERS, CLIENTS, RECEIVED_BY, COMPLETED_BY };
    }

    public static boolean isValidKey(String key) {
        for (String k : keys()) {
            if (k.equals(key)) return true;
        }
        return false;
    }

    /** Строка по умолчанию, которая показывается, пока владелец своё название не задал. 0 = неизвестный ключ. */
    public static int defaultResId(String key) {
        if (ORDERS.equals(key)) return R.string.nav_orders;
        if (CLIENTS.equals(key)) return R.string.nav_clients;
        if (RECEIVED_BY.equals(key)) return R.string.order_received_by_label;
        if (COMPLETED_BY.equals(key)) return R.string.order_completed_by_label;
        return 0;
    }

    /** Названия, которые идут вместе с пресетом. Ремонт использует стандартные тексты приложения. */
    public static Map<String, String[]> presetDefaults(String presetKey) {
        Map<String, String[]> map = new LinkedHashMap<>();
        if (BusinessTypes.AUTO_SERVICE.equals(presetKey)) {
            map.put(ORDERS, new String[] { "Заказ-наряды", "Work orders" });
            map.put(RECEIVED_BY, new String[] { "Приёмщик", "Service advisor" });
            map.put(COMPLETED_BY, new String[] { "Мастер", "Mechanic" });
        }
        return map;
    }

    /** Название на нужном языке: заданное в профиле, иначе стандартное из ресурсов приложения. */
    public static String resolve(Context context, BusinessProfile profile, String key, String lang) {
        String custom = profile.getTerm(key, lang);
        if (!custom.isEmpty()) return custom;
        int res = defaultResId(key);
        return res != 0 ? context.getString(res) : key;
    }
}
