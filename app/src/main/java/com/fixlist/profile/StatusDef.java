package com.fixlist.profile;

/**
 * Описание одного статуса заказа в профиле бизнеса (коды 0..4).
 * <p>
 * Код статуса фиксирован и совпадает с {@code Order.status} в базе Room:
 * 0 — начальный, 1 — в работе, 2 — ожидание/промежуточный, 3 — готов, 4 — выдан/закрыт.
 * Обязательные этапы (0, 3, 4) всегда включены; отключать можно только промежуточные (1, 2).
 */
public final class StatusDef {

    public final int code;
    /** Своё название статуса на русском (пусто = стандартная строка приложения). */
    public String nameRu = "";
    /** Своё название статуса на английском (пусто = fallback на русский или стандартная строка). */
    public String nameEn = "";
    /** Ключ цвета бейджа из фиксированной палитры {@link OrderStatuses#colorKeys()}. */
    public String colorKey;
    /** Включён ли статус для выбора в заказах. Для кодов 0, 3, 4 всегда {@code true}. */
    public boolean enabled = true;

    public StatusDef(int code, String nameRu, String nameEn, String colorKey, boolean enabled) {
        this.code = code;
        this.nameRu = clean(nameRu);
        this.nameEn = clean(nameEn);
        this.colorKey = OrderStatuses.normalizeColorKey(colorKey, code);
        this.enabled = isToggleable(code) ? enabled : true;
    }

    /** Можно ли отключать этот статус (только промежуточные 1 и 2). */
    public boolean isToggleable() {
        return isToggleable(code);
    }

    /** Можно ли отключать статус с указанным кодом. */
    public static boolean isToggleable(int code) {
        return code == OrderStatuses.CODE_IN_PROGRESS || code == OrderStatuses.CODE_WAITING;
    }

    /**
     * Своё название на нужном языке; если на этом языке пусто, берётся название на другом языке.
     * Пустая строка означает, что своего названия нет и нужно стандартное из ресурсов приложения.
     */
    public String label(String lang) {
        String ru = nameRu != null ? nameRu.trim() : "";
        String en = nameEn != null ? nameEn.trim() : "";
        String own = "en".equals(lang) ? en : ru;
        String other = "en".equals(lang) ? ru : en;
        return !own.isEmpty() ? own : other;
    }

    /** Независимая копия описания статуса. */
    public StatusDef copy() {
        return new StatusDef(code, nameRu, nameEn, colorKey, enabled);
    }

    private static String clean(String s) {
        if (s == null) return "";
        String t = s.trim();
        return "null".equals(t) ? "" : t;
    }
}
