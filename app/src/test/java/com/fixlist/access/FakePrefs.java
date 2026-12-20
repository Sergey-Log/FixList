package com.fixlist.access;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Хранилище настроек в памяти для тестов вместо настоящих SharedPreferences. */
public final class FakePrefs implements SharedPreferences {
    public final Map<String, Object> data = new HashMap<>();

    @Override public Map<String, ?> getAll() { return new HashMap<>(data); }
    @Override public String getString(String k, String d) { return data.containsKey(k) ? (String) data.get(k) : d; }
    @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
    @Override public int getInt(String k, int d) { return data.containsKey(k) ? (Integer) data.get(k) : d; }
    @Override public long getLong(String k, long d) { return data.containsKey(k) ? (Long) data.get(k) : d; }
    @Override public float getFloat(String k, float d) { return data.containsKey(k) ? (Float) data.get(k) : d; }
    @Override public boolean getBoolean(String k, boolean d) { return data.containsKey(k) ? (Boolean) data.get(k) : d; }
    @Override public boolean contains(String k) { return data.containsKey(k); }
    @Override public Editor edit() { return new FakeEditor(this); }
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

    private static final class FakeEditor implements SharedPreferences.Editor {
        private final FakePrefs prefs;
        FakeEditor(FakePrefs prefs) { this.prefs = prefs; }
        @Override public SharedPreferences.Editor putString(String k, String v) { prefs.data.put(k, v); return this; }
        @Override public SharedPreferences.Editor putStringSet(String k, Set<String> v) { prefs.data.put(k, v); return this; }
        @Override public SharedPreferences.Editor putInt(String k, int v) { prefs.data.put(k, v); return this; }
        @Override public SharedPreferences.Editor putLong(String k, long v) { prefs.data.put(k, v); return this; }
        @Override public SharedPreferences.Editor putFloat(String k, float v) { prefs.data.put(k, v); return this; }
        @Override public SharedPreferences.Editor putBoolean(String k, boolean v) { prefs.data.put(k, v); return this; }
        @Override public SharedPreferences.Editor remove(String k) { prefs.data.remove(k); return this; }
        @Override public SharedPreferences.Editor clear() { prefs.data.clear(); return this; }
        @Override public boolean commit() { return true; }
        @Override public void apply() {}
    }
}
