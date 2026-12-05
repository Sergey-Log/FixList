package com.fixlist.profile;

/**
 * Ключи типов бизнеса (пресетов). Доступны два: ремонт техники и автосервис.
 * Любой другой сохранённый ключ (химчистка, ателье, электрика, сантехника, мусор)
 * при чтении заменяется на «ремонт»: именно эту форму такие значения показывали и раньше.
 */
public final class BusinessTypes {

    public static final String MOBILE_REPAIR = "mobile_repair";
    public static final String AUTO_SERVICE = "auto_service";
    public static final String DEFAULT = MOBILE_REPAIR;

    private BusinessTypes() {}

    /** Список поддерживаемых пресетов в порядке показа. */
    public static String[] all() {
        return new String[] { MOBILE_REPAIR, AUTO_SERVICE };
    }

    public static boolean isSupported(String key) {
        return MOBILE_REPAIR.equals(key) || AUTO_SERVICE.equals(key);
    }

    /** Приводит сохранённое значение к поддерживаемому ключу. Никогда не возвращает null. */
    public static String normalize(String raw) {
        if (raw == null) return DEFAULT;
        String key = raw.trim();
        return isSupported(key) ? key : DEFAULT;
    }
}
