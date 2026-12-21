package com.fixlist.profile;

import androidx.annotation.Nullable;

import com.fixlist.data.database.entity.Order;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Чтение и запись значений полей карточки заказа.
 * <p>
 * Источник истины для новых заказов это Order.customFields (JSON «ключ поля: значение»).
 * Запятая или двоеточие в значении ничего не ломают, потому что разбора по разделителю нет.
 * Для заказов, созданных до появления customFields, значения достаются из старых колонок
 * deviceInfo и problem тем же способом, каким их читали раньше.
 * При записи колонки deviceInfo и problem тоже заполняются склеенной строкой: по ним строятся
 * список заказов, поиск и прежний экспорт. Для кастомных профилей ({@code c_...}) первое
 * заполненное поле идёт в deviceInfo, остальные — в problem.
 */
public final class OrderFieldCodec {

    /**
     * Служебный ключ в customFields: ID профиля, по полям которого заказ был создан. Нужен, чтобы заказ
     * открывался на редактирование с теми же полями даже после переключения типа бизнеса.
     * Не пересекается с ключами полей (встроенные без подчёркивания в начале, поля владельца «u_…»).
     */
    public static final String PRESET_KEY = "_preset";

    private OrderFieldCodec() {}

    /** ID профиля (встроенный или {@code c_...}), по полям которого создан заказ; null у старых заказов. */
    public static String presetOf(Order order) {
        JSONObject json = parseCustomFields(order.getCustomFields());
        if (json == null) return null;
        String preset = json.optString(PRESET_KEY, "");
        return BusinessTypes.isValidId(preset) ? preset : null;
    }

    /**
     * Значения всех полей профиля для заказа: ключ поля, значение (пустая строка = не заполнено).
     */
    public static Map<String, String> read(Order order, BusinessProfile profile) {
        Map<String, String> values = new LinkedHashMap<>();
        JSONObject json = parseCustomFields(order.getCustomFields());
        if (json != null) {
            for (FieldDef f : profile.orderedFields()) {
                values.put(f.key, jsonValue(json, f.key));
            }
            return values;
        }
        String device = order.getDeviceInfo() != null ? order.getDeviceInfo() : "";
        String problem = order.getProblem() != null ? order.getProblem() : "";
        for (FieldDef f : profile.orderedFields()) {
            values.put(f.key, legacyValue(f, device, problem));
        }
        return values;
    }

    /**
     * Возвращает человекочитаемые пары «Подпись → значение» для отображения карточки заказа или квитанции.
     * Работает и в случае, когда пользовательский профиль заказа был удалён ({@code profile == null}
     * или пустой кастомный профиль): в этом случае восстанавливает читаемые записи из {@code deviceInfo},
     * {@code problem} и оставшихся ключей {@code customFields}.
     */
    public static Map<String, String> readRawDisplayEntries(Order order,
                                                            @Nullable BusinessProfile profile,
                                                            String lang) {
        Map<String, String> entries = new LinkedHashMap<>();
        if (order == null) return entries;

        JSONObject json = parseCustomFields(order.getCustomFields());
        boolean hasProfileFields = profile != null && !profile.orderedFields().isEmpty();

        if (hasProfileFields) {
            Map<String, String> values = read(order, profile);
            Set<String> consumed = new HashSet<>();
            for (FieldDef f : profile.orderedFields()) {
                consumed.add(f.key);
                String raw = values.get(f.key);
                if (raw == null || raw.isEmpty()) continue;
                String shown = displayValue(f, raw, lang);
                if (shown.isEmpty()) continue;
                String label = fieldDisplayLabel(f, lang);
                entries.put(label, shown);
            }
            // Остаточные ключи полей, которые были удалены из профиля после создания заказа.
            if (json != null) {
                Iterator<String> it = json.keys();
                while (it.hasNext()) {
                    String key = it.next();
                    if (PRESET_KEY.equals(key) || consumed.contains(key)) continue;
                    String raw = jsonValue(json, key);
                    if (!raw.isEmpty()) entries.put(key, raw);
                }
            }
            return entries;
        }

        // Профиль удалён или не имеет полей: достаём читаемые значения из deviceInfo и problem.
        String device = order.getDeviceInfo() != null ? order.getDeviceInfo().trim() : "";
        String problem = order.getProblem() != null ? order.getProblem().trim() : "";
        if (!device.isEmpty()) parseFormattedColumn(device, "deviceInfo", entries);
        if (!problem.isEmpty()) parseFormattedColumn(problem, "problem", entries);

        // Если обе текстовые колонки пусты, возвращаем сырые поля из customFields (кроме _preset).
        if (entries.isEmpty() && json != null) {
            Iterator<String> it = json.keys();
            while (it.hasNext()) {
                String key = it.next();
                if (PRESET_KEY.equals(key)) continue;
                String raw = jsonValue(json, key);
                if (!raw.isEmpty()) entries.put(key, raw);
            }
        }
        return entries;
    }

    /**
     * Записывает значения полей в заказ: обновляет customFields, deviceInfo и problem.
     * Поля, которых нет в {@code values}, сохраняют прежнее значение. Значения полей, скрытых
     * владельцем или удалённых из профиля, не теряются.
     *
     * @param lang язык подписей в склеенной строке: "ru" или "en"
     */
    public static void write(Order order, BusinessProfile profile, Map<String, String> values, String lang) {
        JSONObject merged = parseCustomFields(order.getCustomFields());
        if (merged == null) {
            // Старый заказ: переносим то, что удалось прочитать из deviceInfo и problem.
            merged = new JSONObject();
            for (Map.Entry<String, String> e : read(order, profile).entrySet()) {
                putOrRemove(merged, e.getKey(), e.getValue());
            }
        }
        if (values != null) {
            for (Map.Entry<String, String> e : values.entrySet()) {
                FieldDef f = profile.find(e.getKey());
                if (f == null) continue;
                putOrRemove(merged, f.key, normalizeValue(f, e.getValue()));
            }
        }
        // Метка профиля ставится только если в заказе есть хоть одно значение.
        merged.remove(PRESET_KEY);
        if (merged.length() > 0) putOrRemove(merged, PRESET_KEY, profile.presetKey);
        order.setCustomFields(merged.length() == 0 ? null : merged.toString());

        List<String> deviceParts = new ArrayList<>();
        List<String> problemParts = new ArrayList<>();
        if (profile.custom) {
            // Для кастомного профиля с нуля: первое заполненное поле идёт в заголовок карточки (deviceInfo),
            // остальные заполненные поля — в описание (problem) через запятую.
            for (FieldDef f : profile.orderedFields()) {
                String raw = jsonValue(merged, f.key);
                if (raw.isEmpty()) continue;
                String shown = displayValue(f, raw, lang);
                if (shown.isEmpty()) continue;
                String label = f.label(lang);
                String part = (label.isEmpty() ? f.key : label) + ": " + shown;
                if (deviceParts.isEmpty()) deviceParts.add(part);
                else problemParts.add(part);
            }
        } else {
            for (FieldDef f : profile.orderedFields()) {
                String raw = jsonValue(merged, f.key);
                if (raw.isEmpty()) continue;
                String shown = displayValue(f, raw, lang);
                if (shown.isEmpty()) continue;   // например, вариант списка удалён: подпись без значения не нужна
                if (f.builtin) {
                    String legacyKey = "en".equals(lang) ? f.legacyKeyEn : f.legacyKeyRu;
                    String part = legacyKey == null ? shown : legacyKey + " " + shown;
                    if (f.legacySource == LegacySource.PROBLEM) problemParts.add(part);
                    else if (f.legacySource == LegacySource.DEVICE) deviceParts.add(part);
                } else {
                    String label = f.label(lang);
                    deviceParts.add((label.isEmpty() ? f.key : label) + ": " + shown);
                }
            }
        }
        order.setDeviceInfo(join(deviceParts));
        order.setProblem(join(problemParts));
    }

    /** Ключи видимых обязательных полей, которые не заполнены. Пустой список = всё в порядке. */
    public static List<String> missingRequired(BusinessProfile profile, Map<String, String> values) {
        List<String> missing = new ArrayList<>();
        for (FieldDef f : profile.visibleFields()) {
            if (!f.required) continue;
            String v = values != null ? values.get(f.key) : null;
            if (v == null || v.trim().isEmpty()) missing.add(f.key);
        }
        return missing;
    }

    /** Значение поля в человекочитаемом виде: подпись варианта вместо id, дата вместо миллисекунд. */
    public static String displayValue(FieldDef f, String raw, String lang) {
        if (raw == null || raw.isEmpty()) return "";
        if (f.type == FieldType.CHOICE) {
            FieldDef.Option o = f.findOption(raw);
            if (o != null) return o.label(lang);
            // Вариант удалён из списка: сохранённый идентификатор человеку ничего не говорит.
            return FieldDef.isValidOptionId(raw) ? "" : raw;
        }
        if (f.type == FieldType.DATE) {
            try {
                long millis = Long.parseLong(raw.trim());
                String pattern = "en".equals(lang) ? "MM/dd/yyyy" : "dd.MM.yyyy";
                return new SimpleDateFormat(pattern, Locale.US).format(new Date(millis));
            } catch (NumberFormatException e) {
                return raw;
            }
        }
        return raw;
    }

    // ------------------------------------------------------------------ внутреннее

    private static String fieldDisplayLabel(FieldDef f, String lang) {
        String customLabel = f.label(lang);
        if (!customLabel.isEmpty()) return customLabel;
        if (f.builtin) {
            String presetLabel = "en".equals(lang)
                    ? BusinessPresets.defaultFieldLabelEn(f.key)
                    : BusinessPresets.defaultFieldLabelRu(f.key);
            if (!presetLabel.isEmpty()) return presetLabel;
        }
        return f.key;
    }

    /**
     * Разбирает склеенную строку формата {@code "Название: значение, Другое: значение"} на пары.
     * Если значение само содержит запятую без двоеточия (например {@code "Цвет: Чёрный, матовый"}),
     * запятая остаётся внутри значения. Если пар {@code Название: значение} нет, кладёт всю строку
     * целиком под {@code fallbackKey}.
     */
    private static void parseFormattedColumn(String text, String fallbackKey, Map<String, String> out) {
        String[] chunks = text.split(", ");
        List<String> merged = new ArrayList<>();
        boolean hasLabeled = false;
        for (String chunk : chunks) {
            int sep = chunk.indexOf(": ");
            if (sep > 0) {
                hasLabeled = true;
                merged.add(chunk);
            } else if (!merged.isEmpty()) {
                int last = merged.size() - 1;
                merged.set(last, merged.get(last) + ", " + chunk);
            } else {
                merged.add(chunk);
            }
        }
        if (!hasLabeled) {
            out.put(fallbackKey, text);
            return;
        }
        for (String entry : merged) {
            int sep = entry.indexOf(": ");
            if (sep > 0) {
                String k = entry.substring(0, sep).trim();
                String v = entry.substring(sep + 2).trim();
                if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
            } else if (!entry.trim().isEmpty()) {
                out.put(fallbackKey, entry.trim());
            }
        }
    }

    private static String normalizeValue(FieldDef f, String raw) {
        if (raw == null) return "";
        String v = raw.trim();
        if (f.type == FieldType.NUMBER) v = v.replace(',', '.');
        return v;
    }

    private static void putOrRemove(JSONObject json, String key, String value) {
        try {
            if (value == null || value.isEmpty()) json.remove(key);
            else json.put(key, value);
        } catch (JSONException e) {
            // Ключи и строки всегда допустимы, сюда не попадаем.
        }
    }

    /** null, если customFields пусто или не является JSON-объектом. */
    private static JSONObject parseCustomFields(String customFields) {
        if (customFields == null || customFields.trim().isEmpty()) return null;
        try {
            return new JSONObject(customFields);
        } catch (Exception e) {
            return null;
        }
    }

    private static String jsonValue(JSONObject json, String key) {
        if (json.isNull(key)) return "";
        return json.optString(key, "");
    }

    /**
     * Значение поля из старой строки. Если у поля есть метка (на любом из двух языков),
     * берётся текст после метки до запятой, иначе вся строка колонки целиком.
     */
    private static String legacyValue(FieldDef f, String device, String problem) {
        String source;
        if (f.legacySource == LegacySource.DEVICE) source = device;
        else if (f.legacySource == LegacySource.PROBLEM) source = problem;
        else return "";
        if (f.legacyKeyRu == null && f.legacyKeyEn == null) return source.trim();
        String v = extractValue(source, f.legacyKeyRu);
        if (v.isEmpty()) v = extractValue(source, f.legacyKeyEn);
        return v;
    }

    private static String extractValue(String text, String key) {
        if (key == null || !text.contains(key)) return "";
        int start = text.indexOf(key) + key.length();
        int end = text.indexOf(",", start);
        if (end < 0) end = text.length();
        return text.substring(start, end).trim();
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }
}
