package com.fixlist.profile;

import android.content.Context;
import android.content.res.Configuration;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.fixlist.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Утилита для настраиваемых статусов заказов (коды 0..4).
 * <p>
 * Коды 0..4 сохраняют 100% обратную совместимость с Room ({@code Order.status}),
 * фильтрами, просрочкой ({@code status < 3}), кассой и облачной синхронизацией.
 */
public final class OrderStatuses {

    public static final int CODE_NEW = 0;
    public static final int CODE_IN_PROGRESS = 1;
    public static final int CODE_WAITING = 2;
    public static final int CODE_READY = 3;
    public static final int CODE_ISSUED = 4;
    public static final int COUNT = 5;

    public static final String COLOR_BLUE = "blue";
    public static final String COLOR_ORANGE = "orange";
    public static final String COLOR_PURPLE = "purple";
    public static final String COLOR_GREEN = "green";
    public static final String COLOR_GRAY = "gray";
    public static final String COLOR_TEAL = "teal";
    public static final String COLOR_RED = "red";
    public static final String COLOR_AMBER = "amber";

    // Читаемые DayNight-цвета для дополнительных ключей (светлая тема — контраст с белым текстом,
    // тёмная тема — светлые оттенки с контрастом против тёмного текста бейджа).
    private static final int COLOR_TEAL_LIGHT = 0xFF00796B;
    private static final int COLOR_TEAL_NIGHT = 0xFF4DB6AC;
    private static final int COLOR_RED_LIGHT = 0xFFC62828;
    private static final int COLOR_RED_NIGHT = 0xFFE57373;
    private static final int COLOR_AMBER_LIGHT = 0xFFB26A00;
    private static final int COLOR_AMBER_NIGHT = 0xFFFFD54F;

    private static final String[] COLOR_KEYS = {
            COLOR_BLUE, COLOR_ORANGE, COLOR_PURPLE, COLOR_GREEN,
            COLOR_GRAY, COLOR_TEAL, COLOR_RED, COLOR_AMBER
    };

    private OrderStatuses() {}

    /** Пять стандартных статусов 0..4 с цветами по умолчанию и без пользовательских имён. */
    public static List<StatusDef> defaultStatuses() {
        List<StatusDef> list = new ArrayList<>(COUNT);
        for (int code = 0; code < COUNT; code++) {
            list.add(new StatusDef(code, "", "", defaultColorKey(code), true));
        }
        return list;
    }

    /** Копия массива из 8 поддерживаемых ключей цвета. */
    public static String[] colorKeys() {
        return COLOR_KEYS.clone();
    }

    /** Цвет по умолчанию для кода статуса 0..4. */
    public static String defaultColorKey(int code) {
        switch (code) {
            case CODE_IN_PROGRESS: return COLOR_ORANGE;
            case CODE_WAITING:     return COLOR_PURPLE;
            case CODE_READY:       return COLOR_GREEN;
            case CODE_ISSUED:      return COLOR_GRAY;
            case CODE_NEW:
            default:               return COLOR_BLUE;
        }
    }

    /** Проверяет, входит ли ключ цвета в фиксированную палитру из 8 цветов. */
    public static boolean isValidColorKey(@Nullable String colorKey) {
        if (colorKey == null) return false;
        for (String k : COLOR_KEYS) {
            if (k.equals(colorKey)) return true;
        }
        return false;
    }

    /** Возвращает валидный ключ цвета или цвет по умолчанию для указанного кода статуса. */
    public static String normalizeColorKey(@Nullable String colorKey, int code) {
        if (colorKey != null) {
            String trimmed = colorKey.trim();
            if (isValidColorKey(trimmed)) return trimmed;
        }
        return defaultColorKey(code);
    }

    /** Стандартный строковый ресурс названия статуса для кода 0..4. */
    @StringRes
    public static int defaultNameResId(int code) {
        switch (code) {
            case CODE_IN_PROGRESS: return R.string.status_in_progress;
            case CODE_WAITING:     return R.string.status_waiting_parts;
            case CODE_READY:       return R.string.status_ready;
            case CODE_ISSUED:      return R.string.status_issued;
            case CODE_NEW:
            default:               return R.string.status_new;
        }
    }

    /**
     * Название статуса для отображения: своё имя из профиля (с fallback на другой язык),
     * иначе стандартная строка ресурса приложения.
     */
    public static String resolveLabel(Context ctx, @Nullable BusinessProfile profile, int code, String lang) {
        if (profile != null) {
            StatusDef def = profile.status(code);
            if (def != null) {
                String custom = def.label(lang);
                if (!custom.isEmpty()) return custom;
            }
        }
        return ctx.getString(defaultNameResId(code));
    }

    /**
     * Цвет бейджа/диаграммы статуса с учётом текущей темы DayNight.
     * Для базовых 5 ключей используются существующие {@code R.color.status_*}.
     */
    @ColorInt
    public static int resolveColor(Context ctx, @Nullable BusinessProfile profile, int code) {
        String key;
        if (profile != null) {
            StatusDef def = profile.status(code);
            key = def != null ? def.colorKey : defaultColorKey(code);
        } else {
            key = defaultColorKey(code);
        }
        return resolveColorByKey(ctx, key, code);
    }

    /** Возвращает цвет по ключу палитры с учётом DayNight. */
    @ColorInt
    public static int resolveColorByKey(Context ctx, @Nullable String colorKey, int fallbackCode) {
        String normalized = normalizeColorKey(colorKey, fallbackCode);
        boolean night = isNightMode(ctx);
        switch (normalized) {
            case COLOR_ORANGE: return ContextCompat.getColor(ctx, R.color.status_in_progress);
            case COLOR_PURPLE: return ContextCompat.getColor(ctx, R.color.status_waiting);
            case COLOR_GREEN:  return ContextCompat.getColor(ctx, R.color.status_ready);
            case COLOR_GRAY:   return ContextCompat.getColor(ctx, R.color.status_issued);
            case COLOR_TEAL:   return night ? COLOR_TEAL_NIGHT : COLOR_TEAL_LIGHT;
            case COLOR_RED:    return night ? COLOR_RED_NIGHT : COLOR_RED_LIGHT;
            case COLOR_AMBER:  return night ? COLOR_AMBER_NIGHT : COLOR_AMBER_LIGHT;
            case COLOR_BLUE:
            default:           return ContextCompat.getColor(ctx, R.color.status_new);
        }
    }

    /** Список включённых статусов профиля (минимум 3 обязательных: 0, 3, 4). */
    public static List<StatusDef> enabledStatuses(@Nullable BusinessProfile profile) {
        if (profile == null) return defaultStatuses();
        return profile.enabledStatuses();
    }

    /**
     * Список статусов для выбора в диалоге заказа или смены статуса: все включённые статусы профиля,
     * плюс {@code currentCode}, если текущий статус старого заказа был позже отключён в профиле.
     */
    public static List<StatusDef> selectableStatuses(@Nullable BusinessProfile profile, int currentCode) {
        List<StatusDef> all = profile != null ? profile.statuses() : defaultStatuses();
        List<StatusDef> result = new ArrayList<>(all.size());
        for (StatusDef s : all) {
            if (s.enabled || s.code == currentCode) {
                result.add(s);
            }
        }
        return result;
    }

    private static boolean isNightMode(Context ctx) {
        if (ctx == null || ctx.getResources() == null) return false;
        int mode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }
}
