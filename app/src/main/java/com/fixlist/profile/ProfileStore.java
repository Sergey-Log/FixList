package com.fixlist.profile;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Хранение выбранного типа бизнеса, встроенных и пользовательских профилей в SharedPreferences ({@code fixlist_settings}).
 * <p>
 * Каждый профиль хранится отдельно под ключом {@code business_profile_<id>}, поэтому переключение
 * между профилями не стирает настройки других. Реестр пользовательских профилей ({@code c_...})
 * хранится в {@link #KEY_CUSTOM_IDS}.
 * <p>
 * Стабильный порядок профилей в {@link #listAllProfileIds(SharedPreferences)}:
 * сначала встроенные пресеты ({@link BusinessTypes#all()}), затем пользовательские профили
 * в порядке их добавления.
 */
public final class ProfileStore {

    /** Имя файла настроек, общего для всего приложения. */
    public static final String PREFS_NAME = "fixlist_settings";
    public static final String KEY_BUSINESS_TYPE = "business_type";
    /** Реестр идентификаторов пользовательских профилей (строка ID через запятую). */
    public static final String KEY_CUSTOM_IDS = "business_custom_ids";
    private static final String KEY_PROFILE_PREFIX = "business_profile_";

    private ProfileStore() {}

    /** Выбранный тип бизнеса (встроенный или {@code c_...}). Не падает на неверном типе значения. */
    public static String getBusinessType(SharedPreferences prefs) {
        try {
            return BusinessTypes.normalize(prefs.getString(KEY_BUSINESS_TYPE, BusinessTypes.DEFAULT));
        } catch (ClassCastException e) {
            return BusinessTypes.DEFAULT;
        }
    }

    public static void setBusinessType(SharedPreferences prefs, String raw) {
        prefs.edit().putString(KEY_BUSINESS_TYPE, BusinessTypes.normalize(raw)).apply();
    }

    /** Список ID всех зарегистрированных пользовательских профилей в порядке добавления. */
    public static List<String> getCustomProfileIds(SharedPreferences prefs) {
        String raw;
        try {
            raw = prefs.getString(KEY_CUSTOM_IDS, null);
        } catch (ClassCastException e) {
            raw = null;
        }
        Set<String> ids = new LinkedHashSet<>();
        if (raw != null && !raw.trim().isEmpty()) {
            String trimmed = raw.trim();
            if (trimmed.startsWith("[")) {
                try {
                    JSONArray arr = new JSONArray(trimmed);
                    for (int i = 0; i < arr.length(); i++) {
                        String id = arr.optString(i, "").trim();
                        if (BusinessTypes.isCustomId(id)) ids.add(id);
                    }
                } catch (Exception ignored) {
                    // Испорченный JSONArray игнорируется.
                }
            } else {
                for (String part : trimmed.split(",")) {
                    String id = part.trim();
                    if (BusinessTypes.isCustomId(id)) ids.add(id);
                }
            }
        }
        return new ArrayList<>(ids);
    }

    /**
     * Идентификаторы всех доступных профилей в стабильном порядке:
     * сначала встроенные пресеты ({@link BusinessTypes#all()}), затем пользовательские профили.
     */
    public static List<String> listAllProfileIds(SharedPreferences prefs) {
        List<String> all = new ArrayList<>(Arrays.asList(BusinessTypes.all()));
        all.addAll(getCustomProfileIds(prefs));
        return all;
    }

    /** Загруженные встроенные профили в порядке {@link BusinessTypes#all()}. */
    public static List<BusinessProfile> listBuiltinProfiles(SharedPreferences prefs) {
        List<BusinessProfile> list = new ArrayList<>();
        for (String key : BusinessTypes.all()) {
            list.add(load(prefs, key));
        }
        return list;
    }

    /** Загруженные пользовательские профили в порядке их регистрации. */
    public static List<BusinessProfile> listCustomProfiles(SharedPreferences prefs) {
        List<BusinessProfile> list = new ArrayList<>();
        for (String id : getCustomProfileIds(prefs)) {
            list.add(load(prefs, id));
        }
        return list;
    }

    /** Проверяет, существует ли профиль локально (встроенные существуют всегда, кастомные — если есть в реестре). */
    public static boolean exists(SharedPreferences prefs, String profileId) {
        if (BusinessTypes.isBuiltin(profileId)) return true;
        if (!BusinessTypes.isCustomId(profileId)) return false;
        return getCustomProfileIds(prefs).contains(profileId);
    }

    /** Профиль выбранного сейчас типа бизнеса. */
    public static BusinessProfile load(SharedPreferences prefs) {
        return load(prefs, getBusinessType(prefs));
    }

    public static BusinessProfile load(SharedPreferences prefs, String profileId) {
        String id = BusinessTypes.normalize(profileId);
        String json;
        try {
            json = prefs.getString(KEY_PROFILE_PREFIX + id, null);
        } catch (ClassCastException e) {
            json = null;
        }
        return BusinessProfile.fromJson(json, id);
    }

    /**
     * Сохраняет профиль локально. Если профиль пользовательский ({@code c_...}), автоматически
     * регистрирует его ID в {@link #KEY_CUSTOM_IDS}.
     */
    public static void save(SharedPreferences prefs, BusinessProfile profile) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString(KEY_PROFILE_PREFIX + profile.presetKey, profile.toJson().toString());
        if (profile.custom || BusinessTypes.isCustomId(profile.presetKey)) {
            List<String> ids = getCustomProfileIds(prefs);
            if (!ids.contains(profile.presetKey)) {
                ids.add(profile.presetKey);
                editor.putString(KEY_CUSTOM_IDS, joinIds(ids));
            }
        }
        editor.apply();
    }

    /**
     * Удаляет пользовательский профиль из реестра и SharedPreferences.
     * Если удаляемый профиль был активным ({@link #KEY_BUSINESS_TYPE}), переключает активный тип
     * на первый оставшийся пользовательский профиль или на {@link BusinessTypes#DEFAULT}.
     * Встроенные профили не удаляет (возвращает {@code false}).
     */
    public static boolean deleteCustom(SharedPreferences prefs, String profileId) {
        if (!BusinessTypes.isCustomId(profileId)) return false;
        List<String> ids = getCustomProfileIds(prefs);
        boolean wasRegistered = ids.remove(profileId);
        boolean hadStoredJson = prefs.contains(KEY_PROFILE_PREFIX + profileId);
        if (!wasRegistered && !hadStoredJson) return false;

        SharedPreferences.Editor editor = prefs.edit();
        editor.remove(KEY_PROFILE_PREFIX + profileId);
        if (ids.isEmpty()) editor.remove(KEY_CUSTOM_IDS);
        else editor.putString(KEY_CUSTOM_IDS, joinIds(ids));

        if (profileId.equals(getBusinessType(prefs))) {
            String fallback = !ids.isEmpty() ? ids.get(0) : BusinessTypes.DEFAULT;
            editor.putString(KEY_BUSINESS_TYPE, fallback);
        }
        editor.apply();
        return true;
    }

    /**
     * Создаёт новый пользовательский профиль на основе копии полей, терминов и флага {@code useStock}
     * исходного профиля (встроенного или пользовательского). Все поля становятся редактируемыми и
     * удаляемыми кастомными полями с ключами {@code u_...}. Новый профиль сразу сохраняется.
     */
    public static BusinessProfile duplicateFrom(SharedPreferences prefs, String sourceId,
                                                String nameRu, String nameEn, String emoji) {
        BusinessProfile source = load(prefs, sourceId);
        List<String> existingIds = getCustomProfileIds(prefs);
        String newId;
        do {
            newId = BusinessTypes.newCustomId();
        } while (existingIds.contains(newId));

        BusinessProfile copy = BusinessProfile.createCustomWithId(newId, nameRu, nameEn, emoji, source.useStock);
        for (FieldDef f : source.orderedFields()) {
            String labelRu = !f.labelRu.isEmpty() ? f.labelRu : BusinessPresets.defaultFieldLabelRu(f.key);
            String labelEn = !f.labelEn.isEmpty() ? f.labelEn : BusinessPresets.defaultFieldLabelEn(f.key);
            FieldDef dup = copy.addCustomField(f.type, labelRu, labelEn);
            dup.multiline = f.multiline;
            dup.visible = f.visible;
            dup.required = f.required;
            if (f.type == FieldType.CHOICE) {
                for (FieldDef.Option op : f.options) {
                    dup.addOption(op.ru, op.en);
                }
            }
        }
        for (String termKey : Terms.keys()) {
            String[] raw = source.getTermRaw(termKey);
            if (!raw[0].isEmpty() || !raw[1].isEmpty()) {
                copy.setTerm(termKey, raw[0], raw[1]);
            }
        }
        save(prefs, copy);
        return copy;
    }

    /** Сохранённые профили: ключ профиля, JSON. Включает все сохранённые встроенные и все пользовательские. */
    public static Map<String, String> getStoredProfiles(SharedPreferences prefs) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String id : listAllProfileIds(prefs)) {
            String json;
            try {
                json = prefs.getString(KEY_PROFILE_PREFIX + id, null);
            } catch (ClassCastException e) {
                json = null;
            }
            if (json != null && !json.isEmpty()) result.put(id, json);
        }
        return result;
    }

    /**
     * Принимает профиль из бэкапа или облака (встроенный или {@code c_...}). Значение проходит ту же
     * проверку, что и при загрузке, и сохраняется в нормализованном виде (для {@code c_...} —
     * с регистрацией в {@link #KEY_CUSTOM_IDS}). Неизвестный ключ игнорируется.
     */
    public static void putStoredProfile(SharedPreferences prefs, String profileId, String json) {
        if (!BusinessTypes.isValidId(profileId) || json == null || json.trim().isEmpty()) return;
        save(prefs, BusinessProfile.fromJson(json, profileId));
    }

    // ------------------------------------------------------------------ JSON-бэкап

    /** Добавляет в корень JSON-бэкапа выбранный тип бизнеса, реестр кастомных ID и все сохранённые профили. */
    public static void exportTo(JSONObject root, SharedPreferences prefs) throws JSONException {
        root.put("businessType", getBusinessType(prefs));
        JSONArray customIds = new JSONArray();
        for (String id : getCustomProfileIds(prefs)) {
            customIds.put(id);
        }
        root.put("customProfileIds", customIds);
        JSONObject profiles = new JSONObject();
        for (Map.Entry<String, String> e : getStoredProfiles(prefs).entrySet()) {
            try {
                profiles.put(e.getKey(), new JSONObject(e.getValue()));
            } catch (JSONException ignored) {
                // Испорченный профиль в бэкап не попадает: при загрузке всё равно будет профиль по умолчанию.
            }
        }
        root.put("businessProfiles", profiles);
    }

    /**
     * Читает из JSON-бэкапа тип бизнеса, кастомные ID и профили.
     * Старые бэкапы v1/v2 без этих ключей или без {@code customProfileIds} работают обратно совместимо.
     */
    public static void importFrom(JSONObject root, SharedPreferences prefs) {
        if (root.has("businessType")) {
            setBusinessType(prefs, root.optString("businessType", BusinessTypes.DEFAULT));
        }
        JSONObject profiles = root.optJSONObject("businessProfiles");
        if (profiles == null) return;

        // Сначала импортируем встроенные и перечисленные в customProfileIds (сохраняя порядок).
        Set<String> orderedKeys = new LinkedHashSet<>(Arrays.asList(BusinessTypes.all()));
        JSONArray customIds = root.optJSONArray("customProfileIds");
        if (customIds != null) {
            for (int i = 0; i < customIds.length(); i++) {
                String id = customIds.optString(i, "").trim();
                if (BusinessTypes.isCustomId(id)) orderedKeys.add(id);
            }
        }
        // Добираем любые прочие валидные ключи (например c_... без массива customProfileIds).
        Iterator<String> it = profiles.keys();
        while (it.hasNext()) {
            String key = it.next();
            if (BusinessTypes.isValidId(key)) orderedKeys.add(key);
        }

        for (String key : orderedKeys) {
            Object raw = profiles.opt(key);
            if (raw instanceof JSONObject) {
                putStoredProfile(prefs, key, raw.toString());
            } else if (raw instanceof String) {
                putStoredProfile(prefs, key, (String) raw);
            }
        }
    }

    private static String joinIds(List<String> ids) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(ids.get(i));
        }
        return sb.toString();
    }
}
