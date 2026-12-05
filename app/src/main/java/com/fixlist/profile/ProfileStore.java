package com.fixlist.profile;

import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Хранение выбранного типа бизнеса и профилей в SharedPreferences ({@code fixlist_settings}).
 * Профиль хранится отдельно для каждого пресета, поэтому переключение «ремонт ↔ автосервис»
 * не стирает настройки полей другого пресета.
 */
public final class ProfileStore {

    /** Имя файла настроек, общего для всего приложения. */
    public static final String PREFS_NAME = "fixlist_settings";
    public static final String KEY_BUSINESS_TYPE = "business_type";
    private static final String KEY_PROFILE_PREFIX = "business_profile_";

    private ProfileStore() {}

    /** Выбранный тип бизнеса, приведённый к поддерживаемому ключу. Не падает на неверном типе значения. */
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

    /** Профиль выбранного сейчас пресета. */
    public static BusinessProfile load(SharedPreferences prefs) {
        return load(prefs, getBusinessType(prefs));
    }

    public static BusinessProfile load(SharedPreferences prefs, String presetKey) {
        String preset = BusinessTypes.normalize(presetKey);
        String json;
        try {
            json = prefs.getString(KEY_PROFILE_PREFIX + preset, null);
        } catch (ClassCastException e) {
            json = null;
        }
        return BusinessProfile.fromJson(json, preset);
    }

    public static void save(SharedPreferences prefs, BusinessProfile profile) {
        prefs.edit()
                .putString(KEY_PROFILE_PREFIX + profile.presetKey, profile.toJson().toString())
                .apply();
    }

    /** Сохранённые профили: ключ пресета, JSON. Только те, что действительно сохранялись. */
    public static Map<String, String> getStoredProfiles(SharedPreferences prefs) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String preset : BusinessTypes.all()) {
            String json;
            try {
                json = prefs.getString(KEY_PROFILE_PREFIX + preset, null);
            } catch (ClassCastException e) {
                json = null;
            }
            if (json != null && !json.isEmpty()) result.put(preset, json);
        }
        return result;
    }

    /**
     * Принимает профиль из бэкапа или облака. Значение проходит ту же проверку, что и при загрузке,
     * и сохраняется в нормализованном виде. Неизвестный пресет игнорируется.
     */
    public static void putStoredProfile(SharedPreferences prefs, String presetKey, String json) {
        if (!BusinessTypes.isSupported(presetKey) || json == null || json.trim().isEmpty()) return;
        save(prefs, BusinessProfile.fromJson(json, presetKey));
    }

    // ------------------------------------------------------------------ JSON-бэкап

    /** Добавляет в корень JSON-бэкапа выбранный тип бизнеса и сохранённые профили. */
    public static void exportTo(JSONObject root, SharedPreferences prefs) throws JSONException {
        root.put("businessType", getBusinessType(prefs));
        JSONObject profiles = new JSONObject();
        for (Map.Entry<String, String> e : getStoredProfiles(prefs).entrySet()) {
            try {
                profiles.put(e.getKey(), new JSONObject(e.getValue()));
            } catch (JSONException ignored) {
                // Испорченный профиль в бэкап не попадает: при загрузке всё равно будет пресет.
            }
        }
        root.put("businessProfiles", profiles);
    }

    /**
     * Читает из JSON-бэкапа тип бизнеса и профили. Старые бэкапы без этих ключей настройки не меняют.
     */
    public static void importFrom(JSONObject root, SharedPreferences prefs) {
        if (root.has("businessType")) {
            setBusinessType(prefs, root.optString("businessType", BusinessTypes.DEFAULT));
        }
        JSONObject profiles = root.optJSONObject("businessProfiles");
        if (profiles == null) return;
        for (String preset : BusinessTypes.all()) {
            JSONObject p = profiles.optJSONObject(preset);
            if (p != null) putStoredProfile(prefs, preset, p.toString());
        }
    }
}
