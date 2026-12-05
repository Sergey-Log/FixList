package com.fixlist.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class ProfileStoreTest {

    /** Простое хранилище в памяти вместо настоящих SharedPreferences. */
    private static final class FakePrefs implements SharedPreferences {
        final Map<String, Object> data = new HashMap<>();

        @Override public Map<String, ?> getAll() { return new HashMap<>(data); }
        @Override public String getString(String k, String d) { return data.containsKey(k) ? (String) data.get(k) : d; }
        @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
        @Override public int getInt(String k, int d) { return data.containsKey(k) ? (Integer) data.get(k) : d; }
        @Override public long getLong(String k, long d) { return d; }
        @Override public float getFloat(String k, float d) { return d; }
        @Override public boolean getBoolean(String k, boolean d) { return d; }
        @Override public boolean contains(String k) { return data.containsKey(k); }
        @Override public Editor edit() { return new FakeEditor(this); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    }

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

    @Test
    public void businessTypeDefaultsToRepair() {
        assertEquals("mobile_repair", ProfileStore.getBusinessType(new FakePrefs()));
    }

    @Test
    public void removedBusinessTypesAreReadAsRepair() {
        FakePrefs p = new FakePrefs();
        p.data.put("business_type", "laundry");
        assertEquals("mobile_repair", ProfileStore.getBusinessType(p));
        p.data.put("business_type", "electrical");
        assertEquals("mobile_repair", ProfileStore.getBusinessType(p));
        p.data.put("business_type", "auto_service");
        assertEquals("auto_service", ProfileStore.getBusinessType(p));
    }

    @Test
    public void wrongValueTypeDoesNotCrash() {
        FakePrefs p = new FakePrefs();
        p.data.put("business_type", 42);
        assertEquals("mobile_repair", ProfileStore.getBusinessType(p));
        p.data.put("business_profile_mobile_repair", 42);
        assertEquals("mobile_repair", ProfileStore.load(p).presetKey);
    }

    @Test
    public void setBusinessTypeNormalizes() {
        FakePrefs p = new FakePrefs();
        ProfileStore.setBusinessType(p, "tailoring");
        assertEquals("mobile_repair", p.data.get("business_type"));
    }

    @Test
    public void loadWithoutSavedProfileGivesPreset() {
        FakePrefs p = new FakePrefs();
        ProfileStore.setBusinessType(p, "auto_service");
        assertEquals("auto_service", ProfileStore.load(p).presetKey);
        assertEquals(5, ProfileStore.load(p).orderedFields().size());
    }

    @Test
    public void profilesAreStoredPerPreset() {
        FakePrefs p = new FakePrefs();
        BusinessProfile repair = ProfileStore.load(p, "mobile_repair");
        repair.find("device").labelRu = "Аппарат";
        ProfileStore.save(p, repair);

        assertEquals("Аппарат", ProfileStore.load(p, "mobile_repair").find("device").labelRu);
        assertEquals("", ProfileStore.load(p, "auto_service").find("model").labelRu);

        ProfileStore.setBusinessType(p, "auto_service");
        assertEquals("auto_service", ProfileStore.load(p).presetKey);
        ProfileStore.setBusinessType(p, "mobile_repair");
        assertEquals("Аппарат", ProfileStore.load(p).find("device").labelRu);
    }

    @Test
    public void exportAndImportRoundTrip() throws Exception {
        FakePrefs src = new FakePrefs();
        ProfileStore.setBusinessType(src, "auto_service");
        BusinessProfile auto = ProfileStore.load(src, "auto_service");
        FieldDef f = auto.addCustomField(FieldType.TEXT, "Цвет", "Color");
        auto.find("vin").required = true;
        ProfileStore.save(src, auto);

        JSONObject root = new JSONObject();
        ProfileStore.exportTo(root, src);
        assertEquals("auto_service", root.getString("businessType"));
        assertTrue(root.getJSONObject("businessProfiles").has("auto_service"));
        assertFalse(root.getJSONObject("businessProfiles").has("mobile_repair"));

        FakePrefs dst = new FakePrefs();
        ProfileStore.importFrom(new JSONObject(root.toString()), dst);
        assertEquals("auto_service", ProfileStore.getBusinessType(dst));
        BusinessProfile back = ProfileStore.load(dst);
        assertNotNull(back.find(f.key));
        assertTrue(back.find("vin").required);
        assertEquals("Цвет", back.find(f.key).labelRu);
    }

    @Test
    public void oldBackupWithoutProfileKeysChangesNothing() throws Exception {
        FakePrefs p = new FakePrefs();
        ProfileStore.setBusinessType(p, "auto_service");
        ProfileStore.importFrom(new JSONObject("{\"app\":\"FixList\"}"), p);
        assertEquals("auto_service", ProfileStore.getBusinessType(p));
        assertTrue(ProfileStore.getStoredProfiles(p).isEmpty());
    }

    @Test
    public void importedRemovedTypeIsNormalized() throws Exception {
        FakePrefs p = new FakePrefs();
        ProfileStore.importFrom(new JSONObject("{\"businessType\":\"laundry\"}"), p);
        assertEquals("mobile_repair", p.data.get("business_type"));
    }

    @Test
    public void importedBrokenProfileIsStoredAsValidPreset() {
        FakePrefs p = new FakePrefs();
        ProfileStore.putStoredProfile(p, "mobile_repair", "{\"schema\":1,\"fields\":\"мусор\"}");
        BusinessProfile loaded = ProfileStore.load(p, "mobile_repair");
        assertEquals(2, loaded.orderedFields().size());
    }

    @Test
    public void unknownPresetProfileIsIgnored() {
        FakePrefs p = new FakePrefs();
        ProfileStore.putStoredProfile(p, "laundry", "{\"schema\":1}");
        ProfileStore.putStoredProfile(p, "mobile_repair", "");
        ProfileStore.putStoredProfile(p, "mobile_repair", null);
        assertTrue(ProfileStore.getStoredProfiles(p).isEmpty());
        assertNull(p.data.get("business_profile_laundry"));
    }
}
