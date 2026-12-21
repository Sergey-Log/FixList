package com.fixlist.profile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Профиль бизнеса: метаданные, флаг использования склада, поля карточки заказа и настраиваемые термины.
 * Хранится JSON-ом (см. {@link #toJson()}). Для встроенных пресетов поля пресета перечитываются из
 * кода при каждой загрузке (из JSON берутся правки владельца). Для пользовательских профилей
 * ({@link #custom} == {@code true}, ключ {@code c_...}) все поля настраиваемые и удаляемые.
 */
public final class BusinessProfile {

    /** Версия формата JSON профиля (2 поддерживает кастомные профили и useStock; совместима со schema=1). */
    public static final int SCHEMA = 2;

    public final String presetKey;
    /** true для пользовательских профилей ({@code c_...}), false для встроенных пресетов. */
    public final boolean custom;
    /** Название профиля на русском (для кастомных — задаёт владелец, для встроенных — из пресета). */
    public String nameRu = "";
    /** Название профиля на английском. */
    public String nameEn = "";
    /** Эмодзи-значок профиля (необязательный). */
    public String emoji = "";
    /** Включены ли вкладка «Склад» и блок запчастей в карточке заказа (фото остаются у всех). */
    public boolean useStock = true;

    private final List<FieldDef> fields = new ArrayList<>();
    /** Свои названия (см. {@link Terms}): ключ, {русское, английское}. Пусто = стандартные тексты приложения. */
    private final Map<String, String[]> terms = new LinkedHashMap<>();
    /** Настраиваемые статусы заказов (всегда 5 элементов с кодами 0..4). */
    private final List<StatusDef> statuses = new ArrayList<>();

    BusinessProfile(String presetKey, List<FieldDef> fields) {
        this(presetKey, BusinessTypes.isCustomId(presetKey), fields);
    }

    BusinessProfile(String presetKey, boolean custom, List<FieldDef> fields) {
        this.presetKey = presetKey;
        this.custom = custom;
        this.fields.addAll(fields);
        this.statuses.addAll(OrderStatuses.defaultStatuses());
        renumber();
    }

    /** Профиль по умолчанию для встроенного пресета или пустой кастомный профиль для {@code c_...}. */
    public static BusinessProfile defaultFor(String presetKey) {
        return BusinessPresets.createDefault(presetKey);
    }

    /** Создаёт новый пользовательский профиль с нуля со случайным ключом {@code c_<8 hex>}. */
    public static BusinessProfile createCustom(String nameRu, String nameEn, String emoji, boolean useStock) {
        return createCustomWithId(BusinessTypes.newCustomId(), nameRu, nameEn, emoji, useStock);
    }

    /** Внутренняя фабрика кастомного профиля с заданным допустимым ключом {@code c_...}. */
    static BusinessProfile createCustomWithId(String customId, String nameRu, String nameEn,
                                              String emoji, boolean useStock) {
        String id = BusinessTypes.isCustomId(customId) ? customId : BusinessTypes.newCustomId();
        BusinessProfile profile = new BusinessProfile(id, true, new ArrayList<FieldDef>());
        profile.nameRu = cleanLabel(nameRu);
        profile.nameEn = cleanLabel(nameEn);
        profile.emoji = cleanLabel(emoji);
        profile.useStock = useStock;
        return profile;
    }

    /**
     * Название профиля на нужном языке; если на этом языке пусто, берётся название на другом языке.
     * Пустая строка, если название не задано ни на одном языке.
     */
    public String displayName(String lang) {
        String ru = nameRu != null ? nameRu.trim() : "";
        String en = nameEn != null ? nameEn.trim() : "";
        String own = "en".equals(lang) ? en : ru;
        String other = "en".equals(lang) ? ru : en;
        return !own.isEmpty() ? own : other;
    }

    // ------------------------------------------------------------------ названия

    /**
     * Своё название на нужном языке; если на этом языке пусто, берётся название на другом языке.
     * Пустая строка означает, что своего названия нет и нужен стандартный текст приложения.
     */
    public String getTerm(String key, String lang) {
        String[] t = terms.get(key);
        if (t == null) return "";
        String own = "en".equals(lang) ? t[1] : t[0];
        String other = "en".equals(lang) ? t[0] : t[1];
        return !own.isEmpty() ? own : other;
    }

    /** Сохранённые названия на обоих языках: {русское, английское}; пустые строки, если не задано. */
    public String[] getTermRaw(String key) {
        String[] t = terms.get(key);
        return t != null ? new String[] { t[0], t[1] } : new String[] { "", "" };
    }

    /** Задаёт название. Если оба языка пусты, название сбрасывается. Неизвестный ключ игнорируется. */
    public void setTerm(String key, String ru, String en) {
        if (!Terms.isValidKey(key)) return;
        String r = ru != null ? ru.trim() : "";
        String e = en != null ? en.trim() : "";
        if (r.isEmpty() && e.isEmpty()) terms.remove(key);
        else terms.put(key, new String[] { r, e });
    }

    // ------------------------------------------------------------------ статусы заказов

    /** Все 5 статусов заказа (коды 0..4). Список только для чтения. */
    public List<StatusDef> statuses() {
        return Collections.unmodifiableList(new ArrayList<>(statuses));
    }

    /** Статус по коду 0..4, или {@code null} для кода вне диапазона. */
    public StatusDef status(int code) {
        if (code < 0 || code >= statuses.size()) return null;
        return statuses.get(code);
    }

    /** Включённые статусы заказа в порядке кодов (минимум 3 обязательных: 0, 3, 4). */
    public List<StatusDef> enabledStatuses() {
        List<StatusDef> result = new ArrayList<>();
        for (StatusDef s : statuses) {
            if (s.enabled) result.add(s);
        }
        return result;
    }

    /**
     * Обновляет параметры статуса с кодом 0..4.
     * Неизвестный код игнорируется; обязательные статусы (0, 3, 4) нельзя отключить.
     */
    public void setStatus(int code, String nameRu, String nameEn, String colorKey, boolean enabled) {
        StatusDef target = status(code);
        if (target == null) return;
        target.nameRu = cleanLabel(nameRu);
        target.nameEn = cleanLabel(nameEn);
        target.colorKey = OrderStatuses.normalizeColorKey(colorKey, code);
        target.enabled = target.isToggleable() ? enabled : true;
    }

    /** Все поля в порядке показа. Список только для чтения, сами поля можно менять. */
    public List<FieldDef> orderedFields() {
        List<FieldDef> sorted = new ArrayList<>(fields);
        Collections.sort(sorted, new Comparator<FieldDef>() {
            @Override public int compare(FieldDef a, FieldDef b) { return Integer.compare(a.order, b.order); }
        });
        return Collections.unmodifiableList(sorted);
    }

    public List<FieldDef> visibleFields() {
        List<FieldDef> result = new ArrayList<>();
        for (FieldDef f : orderedFields()) {
            if (f.visible) result.add(f);
        }
        return result;
    }

    public FieldDef find(String key) {
        if (key == null) return null;
        for (FieldDef f : fields) {
            if (f.key.equals(key)) return f;
        }
        return null;
    }

    /** Добавляет поле владельца в конец списка. Возвращает созданное поле. */
    public FieldDef addCustomField(FieldType type, String labelRu, String labelEn) {
        String key;
        do {
            key = FieldDef.newCustomKey();
        } while (find(key) != null);
        FieldDef f = FieldDef.custom(key, type, labelRu, labelEn);
        f.order = fields.size();
        fields.add(f);
        return f;
    }

    /**
     * Удаляет поле владельца. Поля встроенного пресета удалить нельзя, их можно только скрыть.
     * В пользовательском профиле ({@link #custom} == true) все поля не встроенные, поэтому удаляется любое.
     */
    public boolean removeCustomField(String key) {
        FieldDef f = find(key);
        if (f == null || (!custom && f.builtin)) return false;
        fields.remove(f);
        renumber();
        return true;
    }

    /** Псевдоним {@link #removeCustomField(String)} для единообразного удаления полей. */
    public boolean removeField(String key) {
        return removeCustomField(key);
    }

    /** Переставляет поле на новую позицию в порядке показа (0 = первое). */
    public void moveField(String key, int newPosition) {
        List<FieldDef> ordered = new ArrayList<>(orderedFields());
        FieldDef f = find(key);
        if (f == null) return;
        ordered.remove(f);
        int pos = Math.max(0, Math.min(newPosition, ordered.size()));
        ordered.add(pos, f);
        for (int i = 0; i < ordered.size(); i++) ordered.get(i).order = i;
    }

    /** Сдвигает поле на одну позицию выше. У первого поля ничего не меняется. */
    public void moveUp(String key) {
        int i = indexOf(key);
        if (i > 0) moveField(key, i - 1);
    }

    /** Сдвигает поле на одну позицию ниже. У последнего поля ничего не меняется. */
    public void moveDown(String key) {
        int i = indexOf(key);
        if (i >= 0 && i < fields.size() - 1) moveField(key, i + 1);
    }

    private int indexOf(String key) {
        List<FieldDef> ordered = orderedFields();
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).key.equals(key)) return i;
        }
        return -1;
    }

    /** Приводит порядок к 0..n-1 без пропусков и повторов, сохраняя относительный порядок. */
    private void renumber() {
        List<FieldDef> ordered = new ArrayList<>(orderedFields());
        for (int i = 0; i < ordered.size(); i++) ordered.get(i).order = i;
    }

    public BusinessProfile copy() {
        List<FieldDef> copies = new ArrayList<>();
        for (FieldDef f : orderedFields()) copies.add(f.copy());
        BusinessProfile copy = new BusinessProfile(presetKey, custom, copies);
        copy.nameRu = nameRu;
        copy.nameEn = nameEn;
        copy.emoji = emoji;
        copy.useStock = useStock;
        for (Map.Entry<String, String[]> e : terms.entrySet()) {
            copy.setTerm(e.getKey(), e.getValue()[0], e.getValue()[1]);
        }
        copy.statuses.clear();
        for (StatusDef s : statuses) {
            copy.statuses.add(s.copy());
        }
        return copy;
    }

    // ------------------------------------------------------------------ JSON

    public JSONObject toJson() {
        JSONObject root = new JSONObject();
        try {
            root.put("schema", SCHEMA);
            root.put("preset", presetKey);
            root.put("custom", custom);
            root.put("nameRu", nameRu != null ? nameRu : "");
            root.put("nameEn", nameEn != null ? nameEn : "");
            root.put("emoji", emoji != null ? emoji : "");
            root.put("useStock", useStock);
            JSONArray arr = new JSONArray();
            for (FieldDef f : orderedFields()) {
                JSONObject o = new JSONObject();
                o.put("key", f.key);
                o.put("builtin", f.builtin);
                o.put("visible", f.visible);
                o.put("required", f.required);
                o.put("order", f.order);
                o.put("labelRu", f.labelRu);
                o.put("labelEn", f.labelEn);
                if (!f.builtin) {
                    o.put("type", f.type.code());
                    o.put("multiline", f.multiline);
                    if (f.type == FieldType.CHOICE) {
                        JSONArray opts = new JSONArray();
                        for (FieldDef.Option op : f.options) {
                            JSONObject oo = new JSONObject();
                            oo.put("id", op.id);
                            oo.put("ru", op.ru);
                            oo.put("en", op.en);
                            opts.put(oo);
                        }
                        o.put("options", opts);
                    }
                }
                arr.put(o);
            }
            root.put("fields", arr);
            JSONObject termsJson = new JSONObject();
            for (Map.Entry<String, String[]> e : terms.entrySet()) {
                JSONObject t = new JSONObject();
                t.put("ru", e.getValue()[0]);
                t.put("en", e.getValue()[1]);
                termsJson.put(e.getKey(), t);
            }
            root.put("terms", termsJson);
            JSONArray statusesJson = new JSONArray();
            for (StatusDef s : statuses) {
                JSONObject so = new JSONObject();
                so.put("code", s.code);
                so.put("nameRu", s.nameRu != null ? s.nameRu : "");
                so.put("nameEn", s.nameEn != null ? s.nameEn : "");
                so.put("colorKey", OrderStatuses.normalizeColorKey(s.colorKey, s.code));
                so.put("enabled", s.isToggleable() ? s.enabled : true);
                statusesJson.put(so);
            }
            root.put("statuses", statusesJson);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return root;
    }

    /**
     * Читает профиль из JSON (поддерживаются schema=1 и schema=2). Никогда не бросает исключений:
     * при любой ошибке, пустом значении или профиле более новой версии возвращается профиль по умолчанию.
     * Неизвестные ключи встроенных полей и повторы отбрасываются; для встроенных пресетов
     * недостающие поля пресета добавляются в конец.
     */
    public static BusinessProfile fromJson(String json, String profileId) {
        String id = BusinessTypes.normalize(profileId);
        boolean isCustom = BusinessTypes.isCustomId(id);
        if (json == null || json.trim().isEmpty()) return defaultFor(id);
        try {
            JSONObject root = new JSONObject(json);
            int schema = root.optInt("schema", 1);
            if (schema > SCHEMA) return defaultFor(id);

            Map<String, FieldDef> catalog = new HashMap<>();
            List<FieldDef> catalogList = BusinessPresets.builtinFields(id);
            for (FieldDef f : catalogList) catalog.put(f.key, f);

            List<FieldDef> result = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            JSONArray arr = root.optJSONArray("fields");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String key = o.optString("key", "");
                    if (key.isEmpty() || !seen.add(key)) continue;

                    FieldDef f;
                    if (!isCustom && catalog.containsKey(key)) {
                        f = catalog.get(key);
                    } else if (FieldDef.isValidCustomKey(key)) {
                        f = FieldDef.custom(key, FieldType.fromCode(o.optString("type", "text")), "", "");
                        f.multiline = o.optBoolean("multiline", false);
                        if (f.type == FieldType.CHOICE) readOptions(f, o.optJSONArray("options"));
                    } else {
                        continue; // неизвестный встроенный ключ или мусор
                    }
                    f.visible = o.optBoolean("visible", true);
                    f.required = o.optBoolean("required", f.required);
                    f.order = o.optInt("order", i);
                    f.labelRu = cleanLabel(o.optString("labelRu", ""));
                    f.labelEn = cleanLabel(o.optString("labelEn", ""));
                    result.add(f);
                }
            }
            int next = result.size();
            for (FieldDef f : catalogList) {
                if (!seen.contains(f.key)) {
                    f.order = next++;
                    result.add(f);
                }
            }
            BusinessProfile profile = new BusinessProfile(id, isCustom, result);

            // Метаданные профиля: для встроенных подставляем значения пресета по умолчанию (совместимость со schema=1).
            BusinessPresets.PresetInfo info = isCustom ? null : BusinessPresets.findPreset(id);
            String defNameRu = info != null ? info.nameRu : "";
            String defNameEn = info != null ? info.nameEn : "";
            String defEmoji = info != null ? info.emoji : "";
            boolean defUseStock = info == null || info.useStock;

            profile.nameRu = root.has("nameRu") ? cleanLabel(root.optString("nameRu", "")) : defNameRu;
            profile.nameEn = root.has("nameEn") ? cleanLabel(root.optString("nameEn", "")) : defNameEn;
            profile.emoji = root.has("emoji") ? cleanLabel(root.optString("emoji", "")) : defEmoji;
            profile.useStock = root.optBoolean("useStock", defUseStock);

            // Профиль, сохранённый до появления названий (нет ключа terms), получает названия пресета.
            // Если ключ есть, берётся ровно то, что сохранено, даже пустой набор.
            JSONObject termsJson = root.optJSONObject("terms");
            if (termsJson == null) {
                for (Map.Entry<String, String[]> e : Terms.presetDefaults(id).entrySet()) {
                    profile.setTerm(e.getKey(), e.getValue()[0], e.getValue()[1]);
                }
            } else {
                for (String key : Terms.keys()) {
                    JSONObject t = termsJson.optJSONObject(key);
                    if (t != null) profile.setTerm(key, cleanLabel(t.optString("ru", "")), cleanLabel(t.optString("en", "")));
                }
            }

            // Настраиваемые статусы: сначала применяем дефолтные статусы пресета (если встроенный),
            // затем поверх накладываем сохранённые в JSON правки владельца.
            if (info != null) {
                for (StatusDef ds : info.createStatuses()) {
                    profile.setStatus(ds.code, ds.nameRu, ds.nameEn, ds.colorKey, ds.enabled);
                }
            }
            JSONArray statusesJson = root.optJSONArray("statuses");
            if (statusesJson != null) {
                for (int i = 0; i < statusesJson.length(); i++) {
                    JSONObject so = statusesJson.optJSONObject(i);
                    if (so == null) continue;
                    int code = so.optInt("code", -1);
                    if (code < 0 || code >= OrderStatuses.COUNT) continue;
                    profile.setStatus(
                            code,
                            cleanLabel(so.optString("nameRu", "")),
                            cleanLabel(so.optString("nameEn", "")),
                            so.optString("colorKey", ""),
                            so.optBoolean("enabled", true)
                    );
                }
            }
            return profile;
        } catch (Exception e) {
            return defaultFor(id);
        }
    }

    private static void readOptions(FieldDef f, JSONArray arr) {
        if (arr == null) return;
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject oo = arr.optJSONObject(i);
            if (oo == null) continue;
            String id = oo.optString("id", "");
            if (!FieldDef.isValidOptionId(id) || !ids.add(id)) continue;
            f.options.add(new FieldDef.Option(id, cleanLabel(oo.optString("ru", "")),
                    cleanLabel(oo.optString("en", ""))));
        }
    }

    /** Пустое значение в JSON иногда приходит строкой "null"; для подписи это не значение. */
    private static String cleanLabel(String s) {
        if (s == null) return "";
        String t = s.trim();
        return "null".equals(t) ? "" : t;
    }
}
