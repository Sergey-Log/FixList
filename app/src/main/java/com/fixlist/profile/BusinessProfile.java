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
 * Профиль бизнеса: какие поля есть в карточке заказа и как они настроены.
 * Хранится JSON-ом (см. {@link #toJson()}). Поля пресета перечитываются из кода при каждой
 * загрузке: из JSON берутся только правки владельца (видимость, обязательность, порядок, подпись).
 */
public final class BusinessProfile {

    /** Версия формата JSON профиля. Профиль более новой версии не читается, берётся пресет. */
    public static final int SCHEMA = 1;

    public final String presetKey;
    private final List<FieldDef> fields = new ArrayList<>();
    /** Свои названия (см. {@link Terms}): ключ, {русское, английское}. Пусто = стандартные тексты приложения. */
    private final Map<String, String[]> terms = new LinkedHashMap<>();

    BusinessProfile(String presetKey, List<FieldDef> fields) {
        this.presetKey = presetKey;
        this.fields.addAll(fields);
        renumber();
    }

    public static BusinessProfile defaultFor(String presetKey) {
        BusinessProfile profile = BusinessPresets.createDefault(presetKey);
        for (Map.Entry<String, String[]> e : Terms.presetDefaults(profile.presetKey).entrySet()) {
            profile.setTerm(e.getKey(), e.getValue()[0], e.getValue()[1]);
        }
        return profile;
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

    /** Удаляет поле владельца. Поля пресета удалить нельзя, их можно только скрыть. */
    public boolean removeCustomField(String key) {
        FieldDef f = find(key);
        if (f == null || f.builtin) return false;
        fields.remove(f);
        renumber();
        return true;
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
        BusinessProfile copy = new BusinessProfile(presetKey, copies);
        for (Map.Entry<String, String[]> e : terms.entrySet()) copy.setTerm(e.getKey(), e.getValue()[0], e.getValue()[1]);
        return copy;
    }

    // ------------------------------------------------------------------ JSON

    public JSONObject toJson() {
        JSONObject root = new JSONObject();
        try {
            root.put("schema", SCHEMA);
            root.put("preset", presetKey);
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
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return root;
    }

    /**
     * Читает профиль из JSON. Никогда не бросает исключений: при любой ошибке, пустом значении
     * или профиле более новой версии возвращается пресет без правок.
     * Неизвестные ключи встроенных полей и повторы отбрасываются, недостающие поля пресета
     * добавляются в конец.
     */
    public static BusinessProfile fromJson(String json, String presetKey) {
        String preset = BusinessTypes.normalize(presetKey);
        if (json == null || json.trim().isEmpty()) return defaultFor(preset);
        try {
            JSONObject root = new JSONObject(json);
            if (root.optInt("schema", 1) > SCHEMA) return defaultFor(preset);

            Map<String, FieldDef> catalog = new HashMap<>();
            List<FieldDef> catalogList = BusinessPresets.builtinFields(preset);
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
                    if (catalog.containsKey(key)) {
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
            BusinessProfile profile = new BusinessProfile(preset, result);
            // Профиль, сохранённый до появления названий (нет ключа terms), получает названия пресета.
            // Если ключ есть, берётся ровно то, что сохранено, даже пустой набор.
            JSONObject termsJson = root.optJSONObject("terms");
            if (termsJson == null) {
                for (Map.Entry<String, String[]> e : Terms.presetDefaults(preset).entrySet()) {
                    profile.setTerm(e.getKey(), e.getValue()[0], e.getValue()[1]);
                }
            } else {
                for (String key : Terms.keys()) {
                    JSONObject t = termsJson.optJSONObject(key);
                    if (t != null) profile.setTerm(key, cleanLabel(t.optString("ru", "")), cleanLabel(t.optString("en", "")));
                }
            }
            return profile;
        } catch (Exception e) {
            return defaultFor(preset);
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
