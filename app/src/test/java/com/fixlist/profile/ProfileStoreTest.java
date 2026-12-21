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
        p.data.put("business_type", "plumbing");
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
        ProfileStore.setBusinessType(p, "electrical");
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
        ProfileStore.importFrom(new JSONObject("{\"businessType\":\"electrical\"}"), p);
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
        ProfileStore.putStoredProfile(p, "electrical", "{\"schema\":1}");
        ProfileStore.putStoredProfile(p, "mobile_repair", "");
        ProfileStore.putStoredProfile(p, "mobile_repair", null);
        assertTrue(ProfileStore.getStoredProfiles(p).isEmpty());
        assertNull(p.data.get("business_profile_electrical"));
    }

    // ---------------------------------------------------- пользовательские профили

    @Test
    public void savingCustomProfileRegistersItAndPreservesBusinessType() {
        FakePrefs p = new FakePrefs();
        BusinessProfile salon = BusinessProfile.createCustom("Салон", "Salon", "✂️", false);
        FieldDef service = salon.addCustomField(FieldType.TEXT, "Услуга", "Service");
        ProfileStore.save(p, salon);
        ProfileStore.setBusinessType(p, salon.presetKey);

        assertEquals(salon.presetKey, ProfileStore.getBusinessType(p));
        assertEquals(java.util.Collections.singletonList(salon.presetKey), ProfileStore.getCustomProfileIds(p));
        assertEquals(
                java.util.Arrays.asList("mobile_repair", "auto_service", "tailoring", "laundry", "beauty_salon", salon.presetKey),
                ProfileStore.listAllProfileIds(p)
        );
        assertEquals(5, ProfileStore.listBuiltinProfiles(p).size());
        assertEquals(1, ProfileStore.listCustomProfiles(p).size());
        assertTrue(ProfileStore.exists(p, salon.presetKey));
        assertTrue(ProfileStore.exists(p, "mobile_repair"));
        assertFalse(ProfileStore.exists(p, "c_deadbeef"));

        BusinessProfile loaded = ProfileStore.load(p);
        assertTrue(loaded.custom);
        assertFalse(loaded.useStock);
        assertEquals("Салон", loaded.nameRu);
        assertNotNull(loaded.find(service.key));
        assertTrue(ProfileStore.getStoredProfiles(p).containsKey(salon.presetKey));
    }

    @Test
    public void duplicateFromBuiltinConvertsAllFieldsToEditableCustomFields() {
        FakePrefs p = new FakePrefs();
        BusinessProfile auto = ProfileStore.load(p, "auto_service");
        auto.find("model").required = true;
        auto.setTerm(Terms.STOCK, "Запчасти СТО", "Auto parts");
        FieldDef extra = auto.addCustomField(FieldType.CHOICE, "Срочность", "Urgency");
        extra.addOption("Обычная", "Normal");
        extra.addOption("Срочно", "Urgent");
        ProfileStore.save(p, auto);

        BusinessProfile dup = ProfileStore.duplicateFrom(p, "auto_service", "Детейлинг", "Detailing", "✨");
        assertTrue(dup.custom);
        assertTrue(BusinessTypes.isCustomId(dup.presetKey));
        assertEquals("Детейлинг", dup.nameRu);
        assertEquals("Detailing", dup.nameEn);
        assertEquals("✨", dup.emoji);
        assertEquals(auto.useStock, dup.useStock);
        assertEquals(6, dup.orderedFields().size());

        for (FieldDef f : dup.orderedFields()) {
            assertFalse("Все поля копии должны быть не-builtin", f.builtin);
            assertTrue("Ключ поля должен быть формата u_...", FieldDef.isValidCustomKey(f.key));
            assertFalse("Подпись поля не должна быть пустой", f.label("ru").isEmpty());
            assertFalse("Английская подпись не должна быть пустой", f.label("en").isEmpty());
        }
        // Проверяем перенос флагов, вариантов и терминов
        assertTrue(dup.orderedFields().get(0).required);
        assertEquals(FieldType.NUMBER, dup.orderedFields().get(3).type);
        assertEquals(FieldType.CHOICE, dup.orderedFields().get(5).type);
        assertEquals(2, dup.orderedFields().get(5).options.size());
        assertEquals("Заказ-наряды", dup.getTerm(Terms.ORDERS, "ru"));
        assertEquals("Запчасти СТО", dup.getTerm(Terms.STOCK, "ru"));

        // Любое поле можно удалить
        assertTrue(dup.removeCustomField(dup.orderedFields().get(0).key));
        assertEquals(5, dup.orderedFields().size());
        // Дубликат уже сохранён и зарегистрирован
        assertTrue(ProfileStore.getCustomProfileIds(p).contains(dup.presetKey));
    }

    @Test
    public void deleteCustomSwitchesActiveBusinessTypeProperlyAndProtectsBuiltins() {
        FakePrefs p = new FakePrefs();
        assertFalse(ProfileStore.deleteCustom(p, "mobile_repair"));
        assertFalse(ProfileStore.deleteCustom(p, "auto_service"));
        assertFalse(ProfileStore.deleteCustom(p, "c_missing1"));

        BusinessProfile first = BusinessProfile.createCustom("Первый", "First", "", true);
        BusinessProfile second = BusinessProfile.createCustom("Второй", "Second", "", false);
        ProfileStore.save(p, first);
        ProfileStore.save(p, second);
        ProfileStore.setBusinessType(p, first.presetKey);

        // Удаляем активный первый -> должен переключиться на второй оставшийся кастомный
        assertTrue(ProfileStore.deleteCustom(p, first.presetKey));
        assertFalse(ProfileStore.exists(p, first.presetKey));
        assertNull(p.data.get("business_profile_" + first.presetKey));
        assertEquals(second.presetKey, ProfileStore.getBusinessType(p));

        // Удаляем последний активный кастомный -> должен переключиться на DEFAULT (mobile_repair)
        assertTrue(ProfileStore.deleteCustom(p, second.presetKey));
        assertEquals(BusinessTypes.DEFAULT, ProfileStore.getBusinessType(p));
        assertTrue(ProfileStore.getCustomProfileIds(p).isEmpty());
    }

    @Test
    public void exportAndImportPreservesCustomProfilesAndSupportsLegacyWithoutCustomIdsArray() throws Exception {
        FakePrefs src = new FakePrefs();
        BusinessProfile custom = BusinessProfile.createCustom("Клининг", "Cleaning", "🧹", false);
        FieldDef area = custom.addCustomField(FieldType.NUMBER, "Площадь", "Area");
        custom.setTerm(Terms.STOCK, "Химия", "Chemicals");
        ProfileStore.save(src, custom);
        ProfileStore.setBusinessType(src, custom.presetKey);

        JSONObject root = new JSONObject();
        ProfileStore.exportTo(root, src);
        assertEquals(custom.presetKey, root.getString("businessType"));
        assertEquals(1, root.getJSONArray("customProfileIds").length());
        assertEquals(custom.presetKey, root.getJSONArray("customProfileIds").getString(0));
        assertTrue(root.getJSONObject("businessProfiles").has(custom.presetKey));

        // Полный импорт с customProfileIds
        FakePrefs dst = new FakePrefs();
        ProfileStore.importFrom(new JSONObject(root.toString()), dst);
        assertEquals(custom.presetKey, ProfileStore.getBusinessType(dst));
        assertEquals(java.util.Collections.singletonList(custom.presetKey), ProfileStore.getCustomProfileIds(dst));
        BusinessProfile restored = ProfileStore.load(dst);
        assertTrue(restored.custom);
        assertFalse(restored.useStock);
        assertEquals("Клининг", restored.nameRu);
        assertNotNull(restored.find(area.key));
        assertEquals("Химия", restored.getTerm(Terms.STOCK, "ru"));

        // Импорт JSON, где customProfileIds отсутствует, но c_... есть в businessProfiles
        JSONObject withoutIds = new JSONObject(root.toString());
        withoutIds.remove("customProfileIds");
        FakePrefs dstLegacy = new FakePrefs();
        ProfileStore.importFrom(withoutIds, dstLegacy);
        assertEquals(custom.presetKey, ProfileStore.getBusinessType(dstLegacy));
        assertTrue(ProfileStore.getCustomProfileIds(dstLegacy).contains(custom.presetKey));
        assertEquals("Клининг", ProfileStore.load(dstLegacy).nameRu);
    }

    @Test
    public void putStoredProfileAcceptsAndRegistersCustomId() {
        FakePrefs p = new FakePrefs();
        BusinessProfile custom = BusinessProfile.createCustom("Ателье", "Tailor", "🧵", false);
        custom.addCustomField(FieldType.TEXT, "Изделие", "Garment");

        ProfileStore.putStoredProfile(p, custom.presetKey, custom.toJson().toString());
        assertTrue(ProfileStore.getCustomProfileIds(p).contains(custom.presetKey));
        assertEquals("Ателье", ProfileStore.load(p, custom.presetKey).nameRu);
        assertFalse(ProfileStore.load(p, custom.presetKey).useStock);
    }
}
