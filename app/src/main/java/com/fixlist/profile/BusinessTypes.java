package com.fixlist.profile;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Ключи типов бизнеса (встроенных пресетов и пользовательских профилей с нуля).
 * <p>
 * Встроенные пресеты: ремонт техники ({@link #MOBILE_REPAIR}), автосервис ({@link #AUTO_SERVICE}),
 * ателье ({@link #TAILORING}), химчистка ({@link #LAUNDRY}) и салон красоты ({@link #BEAUTY_SALON}).
 * Пользовательские профили, созданные с нуля или дублированием, имеют ключ формата {@code c_<8 hex>}
 * (допускается {@code c_[a-z0-9]{1,16}}).
 * Любой иной сохранённый ключ (устаревшие электрика, сантехника, мусор)
 * при чтении заменяется на {@link #DEFAULT}.
 */
public final class BusinessTypes {

    public static final String MOBILE_REPAIR = "mobile_repair";
    public static final String AUTO_SERVICE = "auto_service";
    public static final String TAILORING = "tailoring";
    public static final String LAUNDRY = "laundry";
    public static final String BEAUTY_SALON = "beauty_salon";
    public static final String DEFAULT = MOBILE_REPAIR;

    private static final Pattern CUSTOM_ID = Pattern.compile("c_[a-z0-9]{1,16}");

    private BusinessTypes() {}

    /** Список встроенных пресетов в порядке показа. */
    public static String[] all() {
        return new String[] { MOBILE_REPAIR, AUTO_SERVICE, TAILORING, LAUNDRY, BEAUTY_SALON };
    }

    /** Является ли ключ встроенным пресетом. */
    public static boolean isBuiltin(String key) {
        return MOBILE_REPAIR.equals(key)
                || AUTO_SERVICE.equals(key)
                || TAILORING.equals(key)
                || LAUNDRY.equals(key)
                || BEAUTY_SALON.equals(key);
    }

    /** Является ли ключ идентификатором пользовательского профиля ({@code c_...}). */
    public static boolean isCustomId(String key) {
        return key != null && CUSTOM_ID.matcher(key).matches();
    }

    /** Является ли ключ допустимым идентификатором профиля (встроенным или пользовательским). */
    public static boolean isValidId(String key) {
        return isBuiltin(key) || isCustomId(key);
    }

    /** Генерирует новый случайный идентификатор пользовательского профиля формата {@code c_<8 hex>}. */
    public static String newCustomId() {
        return "c_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    /**
     * Поддерживается ли ключ профиля (встроенный пресет или пользовательский {@code c_...}).
     * Эквивалентно {@link #isValidId(String)}.
     */
    public static boolean isSupported(String key) {
        return isValidId(key);
    }

    /**
     * Приводит сохранённое значение к допустимому ключу профиля.
     * Встроенные и пользовательские ({@code c_...}) ключи сохраняются как есть,
     * остальные заменяются на {@link #DEFAULT}. Никогда не возвращает null.
     */
    public static String normalize(String raw) {
        if (raw == null) return DEFAULT;
        String key = raw.trim();
        return isValidId(key) ? key : DEFAULT;
    }
}
