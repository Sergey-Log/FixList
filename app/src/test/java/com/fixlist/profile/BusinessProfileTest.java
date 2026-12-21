package com.fixlist.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class BusinessProfileTest {

    private static List<String> keys(BusinessProfile p) {
        List<String> keys = new ArrayList<>();
        for (FieldDef f : p.orderedFields()) keys.add(f.key);
        return keys;
    }

    @Test
    public void repairPresetHasDeviceAndProblem() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        assertEquals(Arrays.asList("device", "problem"), keys(p));
        assertTrue(p.find("device").required);
        assertFalse(p.find("problem").required);
        assertTrue(p.find("problem").multiline);
        assertEquals(LegacySource.DEVICE, p.find("device").legacySource);
        assertEquals(LegacySource.PROBLEM, p.find("problem").legacySource);
    }

    @Test
    public void autoPresetHasFiveFields() {
        BusinessProfile p = BusinessProfile.defaultFor("auto_service");
        assertEquals(Arrays.asList("model", "vin", "plate", "mileage", "work_type"), keys(p));
        assertEquals(LegacySource.PROBLEM, p.find("work_type").legacySource);
        assertEquals("Марка:", p.find("model").legacyKeyRu);
        assertEquals("Model:", p.find("model").legacyKeyEn);
    }

    // ---------------------------------------------------- названия

    @Test
    public void repairHasNoOwnTermsAndAutoHasPresetOnes() {
        assertEquals("", BusinessProfile.defaultFor("mobile_repair").getTerm("orders", "ru"));
        BusinessProfile auto = BusinessProfile.defaultFor("auto_service");
        assertEquals("Заказ-наряды", auto.getTerm("orders", "ru"));
        assertEquals("Work orders", auto.getTerm("orders", "en"));
        assertEquals("Приёмщик", auto.getTerm("received_by", "ru"));
        assertEquals("", auto.getTerm("clients", "ru"));
    }

    @Test
    public void termFallsBackToOtherLanguageAndClearsWhenBothEmpty() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        p.setTerm("clients", "Владельцы", "");
        assertEquals("Владельцы", p.getTerm("clients", "ru"));
        assertEquals("Владельцы", p.getTerm("clients", "en"));
        p.setTerm("clients", "  ", null);
        assertEquals("", p.getTerm("clients", "ru"));
    }

    @Test
    public void unknownTermKeyIsIgnored() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        p.setTerm("price", "Цена", "Price");
        assertEquals("", p.getTerm("price", "ru"));
    }

    @Test
    public void termsSurviveJsonRoundTrip() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        p.setTerm("orders", "Заявки", "Requests");
        p.setTerm("completed_by", "Мастер", "");
        BusinessProfile back = BusinessProfile.fromJson(p.toJson().toString(), "mobile_repair");
        assertEquals("Заявки", back.getTerm("orders", "ru"));
        assertEquals("Requests", back.getTerm("orders", "en"));
        assertEquals("Мастер", back.getTerm("completed_by", "en"));
        assertEquals("", back.getTerm("clients", "ru"));
    }

    @Test
    public void profileSavedBeforeTermsExistedGetsPresetTerms() {
        String old = "{\"schema\":1,\"preset\":\"auto_service\",\"fields\":[]}";
        assertEquals("Заказ-наряды", BusinessProfile.fromJson(old, "auto_service").getTerm("orders", "ru"));
        assertEquals("", BusinessProfile.fromJson(old, "mobile_repair").getTerm("orders", "ru"));
    }

    @Test
    public void explicitlyEmptyTermsOverridePresetTerms() {
        BusinessProfile auto = BusinessProfile.defaultFor("auto_service");
        auto.setTerm("orders", "", "");
        auto.setTerm("received_by", "", "");
        auto.setTerm("completed_by", "", "");
        BusinessProfile back = BusinessProfile.fromJson(auto.toJson().toString(), "auto_service");
        assertEquals("", back.getTerm("orders", "ru"));
    }

    @Test
    public void termCopyIsIndependent() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        p.setTerm("orders", "Заявки", "");
        BusinessProfile c = p.copy();
        c.setTerm("orders", "Другое", "");
        assertEquals("Заявки", p.getTerm("orders", "ru"));
        assertEquals("Другое", c.getTerm("orders", "ru"));
    }

    @Test
    public void rawTermReturnsBothLanguages() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        p.setTerm("clients", "Клиенты", "Customers");
        assertEquals(Arrays.asList("Клиенты", "Customers"), Arrays.asList(p.getTermRaw("clients")));
        assertEquals(Arrays.asList("", ""), Arrays.asList(p.getTermRaw("orders")));
    }

    @Test
    public void mileageIsANumberField() {
        assertEquals(FieldType.NUMBER, BusinessProfile.defaultFor("auto_service").find("mileage").type);
    }

    @Test
    public void requiredMarkIsStrippedFromLabels() {
        assertEquals("Устройство", FieldDef.stripRequiredMark("Устройство *"));
        assertEquals("Device", FieldDef.stripRequiredMark("Device*"));
        assertEquals("Устройство", FieldDef.stripRequiredMark("Устройство  *  "));
        assertEquals("Описание проблемы", FieldDef.stripRequiredMark("Описание проблемы"));
        assertEquals("A * B", FieldDef.stripRequiredMark("A * B"));
        assertEquals("", FieldDef.stripRequiredMark(null));
    }

    @Test
    public void unknownPresetGivesRepair() {
        assertEquals("mobile_repair", BusinessProfile.defaultFor("electrical").presetKey);
    }

    @Test
    public void customChoiceFieldSurvivesJsonRoundTrip() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        FieldDef color = p.addCustomField(FieldType.CHOICE, "Цвет", "Color");
        color.required = true;
        FieldDef.Option black = color.addOption("Чёрный", "Black");
        color.addOption("Белый", "");

        BusinessProfile back = BusinessProfile.fromJson(p.toJson().toString(), "mobile_repair");

        assertEquals(keys(p), keys(back));
        FieldDef c = back.find(color.key);
        assertNotNull(c);
        assertFalse(c.builtin);
        assertEquals(FieldType.CHOICE, c.type);
        assertTrue(c.required);
        assertEquals("Цвет", c.labelRu);
        assertEquals("Color", c.labelEn);
        assertEquals(2, c.options.size());
        assertEquals(black.id, c.options.get(0).id);
        assertEquals("Black", c.options.get(0).en);
        assertEquals("Белый", c.options.get(1).ru);
    }

    @Test
    public void builtinOverridesArePersisted() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        p.find("device").visible = false;
        p.find("device").labelRu = "Аппарат";
        p.find("problem").required = true;

        BusinessProfile back = BusinessProfile.fromJson(p.toJson().toString(), "mobile_repair");

        assertFalse(back.find("device").visible);
        assertEquals("Аппарат", back.find("device").labelRu);
        assertTrue(back.find("problem").required);
        assertEquals(1, back.visibleFields().size());
    }

    @Test
    public void builtinStaticPartsComeFromCodeNotFromJson() {
        String json = "{\"schema\":1,\"fields\":[{\"key\":\"device\",\"builtin\":true,"
                + "\"type\":\"date\",\"multiline\":true,\"visible\":true,\"required\":true,\"order\":0}]}";
        BusinessProfile p = BusinessProfile.fromJson(json, "mobile_repair");
        assertEquals(FieldType.TEXT, p.find("device").type);
        assertFalse(p.find("device").multiline);
    }

    @Test
    public void unknownBuiltinKeyIsDroppedAndCustomKeyIsKept() {
        String json = "{\"schema\":1,\"fields\":["
                + "{\"key\":\"bogus\",\"builtin\":true,\"order\":0},"
                + "{\"key\":\"u_ab12\",\"type\":\"number\",\"labelRu\":\"Вес\",\"order\":1}]}";
        BusinessProfile p = BusinessProfile.fromJson(json, "mobile_repair");
        assertNull(p.find("bogus"));
        assertNotNull(p.find("u_ab12"));
        assertEquals(FieldType.NUMBER, p.find("u_ab12").type);
    }

    @Test
    public void missingPresetFieldsAreAppendedAtTheEnd() {
        String json = "{\"schema\":1,\"fields\":[{\"key\":\"device\",\"order\":0}]}";
        BusinessProfile p = BusinessProfile.fromJson(json, "mobile_repair");
        assertEquals(Arrays.asList("device", "problem"), keys(p));
    }

    @Test
    public void duplicateKeysAreIgnored() {
        String json = "{\"schema\":1,\"fields\":["
                + "{\"key\":\"device\",\"labelRu\":\"Первое\",\"order\":0},"
                + "{\"key\":\"device\",\"labelRu\":\"Второе\",\"order\":1}]}";
        BusinessProfile p = BusinessProfile.fromJson(json, "mobile_repair");
        assertEquals(2, p.orderedFields().size());
        assertEquals("Первое", p.find("device").labelRu);
    }

    @Test
    public void invalidCustomKeyIsDropped() {
        String json = "{\"schema\":1,\"fields\":[{\"key\":\"u_BAD KEY\",\"order\":0}]}";
        BusinessProfile p = BusinessProfile.fromJson(json, "mobile_repair");
        assertEquals(Arrays.asList("device", "problem"), keys(p));
    }

    @Test
    public void brokenInputFallsBackToPreset() {
        assertEquals(Arrays.asList("device", "problem"), keys(BusinessProfile.fromJson(null, "mobile_repair")));
        assertEquals(Arrays.asList("device", "problem"), keys(BusinessProfile.fromJson("", "mobile_repair")));
        assertEquals(Arrays.asList("device", "problem"), keys(BusinessProfile.fromJson("не json", "mobile_repair")));
        assertEquals(Arrays.asList("device", "problem"), keys(BusinessProfile.fromJson("[1,2]", "mobile_repair")));
    }

    @Test
    public void newerSchemaFallsBackToPreset() {
        String json = "{\"schema\":99,\"fields\":[{\"key\":\"device\",\"labelRu\":\"X\",\"order\":0}]}";
        BusinessProfile p = BusinessProfile.fromJson(json, "mobile_repair");
        assertEquals("", p.find("device").labelRu);
    }

    @Test
    public void removedPresetKeyIsNormalizedWhenLoading() {
        BusinessProfile p = BusinessProfile.fromJson(null, "electrical");
        assertEquals("mobile_repair", p.presetKey);
    }

    @Test
    public void customFieldCanBeRemovedButBuiltinCannot() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        FieldDef f = p.addCustomField(FieldType.TEXT, "Метка", "");
        assertTrue(p.removeCustomField(f.key));
        assertNull(p.find(f.key));
        assertFalse(p.removeCustomField("device"));
        assertNotNull(p.find("device"));
        assertEquals(Arrays.asList("device", "problem"), keys(p));
    }

    @Test
    public void moveFieldChangesOrder() {
        BusinessProfile p = BusinessProfile.defaultFor("auto_service");
        p.moveField("vin", 0);
        assertEquals(Arrays.asList("vin", "model", "plate", "mileage", "work_type"), keys(p));
        p.moveField("vin", 99);
        assertEquals(Arrays.asList("model", "plate", "mileage", "work_type", "vin"), keys(p));
        for (int i = 0; i < p.orderedFields().size(); i++) {
            assertEquals(i, p.orderedFields().get(i).order);
        }
    }

    @Test
    public void moveUpAndDownShiftByOnePosition() {
        BusinessProfile p = BusinessProfile.defaultFor("auto_service");
        p.moveDown("model");
        assertEquals(Arrays.asList("vin", "model", "plate", "mileage", "work_type"), keys(p));
        p.moveUp("plate");
        assertEquals(Arrays.asList("vin", "plate", "model", "mileage", "work_type"), keys(p));
        p.moveUp("vin");   // первое поле остаётся на месте
        p.moveDown("work_type");   // последнее поле остаётся на месте
        p.moveUp("нет такого");
        assertEquals(Arrays.asList("vin", "plate", "model", "mileage", "work_type"), keys(p));
    }

    @Test
    public void generatedCustomKeysAreValidAndUnique() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        FieldDef a = p.addCustomField(FieldType.TEXT, "А", "");
        FieldDef b = p.addCustomField(FieldType.TEXT, "Б", "");
        assertTrue(FieldDef.isValidCustomKey(a.key));
        assertTrue(FieldDef.isValidCustomKey(b.key));
        assertFalse(a.key.equals(b.key));
    }

    @Test
    public void copyIsIndependent() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        BusinessProfile c = p.copy();
        c.find("device").visible = false;
        assertTrue(p.find("device").visible);
    }

    @Test
    public void labelFallsBackToOtherLanguage() {
        FieldDef f = FieldDef.custom("u_x1", FieldType.TEXT, "Цвет", "");
        assertEquals("Цвет", f.label("ru"));
        assertEquals("Цвет", f.label("en"));
        FieldDef g = FieldDef.custom("u_x2", FieldType.TEXT, "", "");
        assertEquals("", g.label("ru"));
    }

    @Test
    public void jsonContainsSchemaAndPreset() throws Exception {
        JSONObject o = BusinessProfile.defaultFor("auto_service").toJson();
        assertEquals(BusinessProfile.SCHEMA, o.getInt("schema"));
        assertEquals(2, o.getInt("schema"));
        assertEquals("auto_service", o.getString("preset"));
        assertFalse(o.getBoolean("custom"));
        assertTrue(o.getBoolean("useStock"));
        assertEquals(5, o.getJSONArray("fields").length());
    }

    // ---------------------------------------------------- кастомные профили с нуля и schema=2

    @Test
    public void createCustomProfileFromScratchSurvivesJsonAndCopy() {
        BusinessProfile p = BusinessProfile.createCustom("Салон красоты", "Beauty salon", "💅", false);
        assertTrue(p.custom);
        assertTrue(BusinessTypes.isCustomId(p.presetKey));
        assertFalse(p.useStock);
        assertEquals("Салон красоты", p.displayName("ru"));
        assertEquals("Beauty salon", p.displayName("en"));
        assertEquals("💅", p.emoji);
        assertTrue(p.orderedFields().isEmpty());

        FieldDef service = p.addCustomField(FieldType.TEXT, "Услуга", "Service");
        service.required = true;
        FieldDef master = p.addCustomField(FieldType.CHOICE, "Категория", "Category");
        master.addOption("Стандарт", "Standard");
        p.setTerm(Terms.ORDERS, "Записи", "Bookings");
        p.setTerm(Terms.STOCK, "Материалы", "Supplies");

        BusinessProfile back = BusinessProfile.fromJson(p.toJson().toString(), p.presetKey);
        assertTrue(back.custom);
        assertEquals(p.presetKey, back.presetKey);
        assertEquals("Салон красоты", back.nameRu);
        assertEquals("Beauty salon", back.nameEn);
        assertEquals("💅", back.emoji);
        assertFalse(back.useStock);
        assertEquals(2, back.orderedFields().size());
        assertEquals("Услуга", back.find(service.key).labelRu);
        assertTrue(back.find(service.key).required);
        assertEquals("Записи", back.getTerm(Terms.ORDERS, "ru"));
        assertEquals("Материалы", back.getTerm(Terms.STOCK, "ru"));
        assertEquals("Supplies", back.getTerm(Terms.STOCK, "en"));

        BusinessProfile copy = back.copy();
        copy.nameRu = "Другое";
        copy.useStock = true;
        assertEquals("Салон красоты", back.nameRu);
        assertFalse(back.useStock);
        assertTrue(copy.useStock);
    }

    @Test
    public void displayNameFallsBackToOtherLanguage() {
        BusinessProfile onlyRu = BusinessProfile.createCustom("Ателье", "", "🧵", true);
        assertEquals("Ателье", onlyRu.displayName("ru"));
        assertEquals("Ателье", onlyRu.displayName("en"));

        BusinessProfile onlyEn = BusinessProfile.createCustom("", "Tailor", "", true);
        assertEquals("Tailor", onlyEn.displayName("ru"));
        assertEquals("Tailor", onlyEn.displayName("en"));
    }

    @Test
    public void customProfileHasNoBuiltinFieldsAndEveryFieldCanBeRemoved() {
        String id = BusinessTypes.newCustomId();
        assertTrue(BusinessPresets.builtinFields(id).isEmpty());
        BusinessProfile empty = BusinessPresets.createDefault(id);
        assertTrue(empty.custom);
        assertEquals(id, empty.presetKey);
        assertTrue(empty.orderedFields().isEmpty());
        assertTrue(empty.useStock);

        FieldDef f1 = empty.addCustomField(FieldType.TEXT, "Поле 1", "");
        FieldDef f2 = empty.addCustomField(FieldType.NUMBER, "Поле 2", "");
        assertFalse(f1.builtin);
        assertTrue(empty.removeCustomField(f1.key));
        assertTrue(empty.removeField(f2.key));
        assertTrue(empty.orderedFields().isEmpty());
    }

    @Test
    public void schema1JsonRemainsFullyBackwardsCompatible() {
        String v1 = "{\"schema\":1,\"preset\":\"auto_service\","
                + "\"fields\":[{\"key\":\"model\",\"builtin\":true,\"visible\":true,\"required\":true,\"order\":0,\"labelRu\":\"Авто\",\"labelEn\":\"\"}],"
                + "\"terms\":{\"orders\":{\"ru\":\"Наряды\",\"en\":\"Jobs\"}}}";
        BusinessProfile p = BusinessProfile.fromJson(v1, "auto_service");
        assertFalse(p.custom);
        assertTrue(p.useStock);
        assertEquals("Автосервис", p.displayName("ru"));
        assertEquals("Авто", p.find("model").labelRu);
        assertTrue(p.find("model").required);
        assertEquals(5, p.orderedFields().size());
        assertEquals("Наряды", p.getTerm(Terms.ORDERS, "ru"));
        assertEquals("", p.getTerm(Terms.STOCK, "ru"));
    }

    @Test
    public void termsIncludesFiveKeysWithStock() {
        assertEquals(Arrays.asList(
                Terms.ORDERS, Terms.STOCK, Terms.CLIENTS, Terms.RECEIVED_BY, Terms.COMPLETED_BY
        ), Arrays.asList(Terms.keys()));
        assertTrue(Terms.isValidKey(Terms.STOCK));
        assertEquals(com.fixlist.R.string.nav_warehouse, Terms.defaultResId(Terms.STOCK));
    }

    @Test
    public void presetsRegistryContainsBuiltins() {
        List<BusinessPresets.PresetInfo> presets = BusinessPresets.presets();
        assertEquals(5, presets.size());
        assertEquals(BusinessTypes.MOBILE_REPAIR, presets.get(0).key);
        assertEquals(BusinessTypes.AUTO_SERVICE, presets.get(1).key);
        assertEquals(BusinessTypes.TAILORING, presets.get(2).key);
        assertEquals(BusinessTypes.LAUNDRY, presets.get(3).key);
        assertEquals(BusinessTypes.BEAUTY_SALON, presets.get(4).key);
        assertNotNull(BusinessPresets.findPreset(BusinessTypes.AUTO_SERVICE));
        assertNotNull(BusinessPresets.findPreset(BusinessTypes.TAILORING));
        assertNotNull(BusinessPresets.findPreset(BusinessTypes.LAUNDRY));
        assertNotNull(BusinessPresets.findPreset(BusinessTypes.BEAUTY_SALON));
        assertNull(BusinessPresets.findPreset("c_12345678"));
    }

    @Test
    public void tailoringLaundryAndBeautySalonPresetsHaveExpectedDefaults() {
        BusinessProfile tailoring = BusinessProfile.defaultFor(BusinessTypes.TAILORING);
        assertTrue(tailoring.useStock);
        assertEquals(4, tailoring.orderedFields().size());
        assertEquals(FieldType.CHOICE, tailoring.find("tailor_work").type);
        assertEquals(4, tailoring.find("tailor_work").options.size());
        assertEquals("Фурнитура", tailoring.getTerm(Terms.STOCK, "ru"));
        assertEquals("Примерка", tailoring.status(OrderStatuses.CODE_WAITING).nameRu);

        BusinessProfile laundry = BusinessProfile.defaultFor(BusinessTypes.LAUNDRY);
        assertFalse(laundry.useStock);
        assertEquals(4, laundry.orderedFields().size());
        assertEquals(FieldType.NUMBER, laundry.find("items_count").type);
        assertEquals(FieldType.CHOICE, laundry.find("cleaning_type").type);
        assertEquals("Сушка и глажка", laundry.status(OrderStatuses.CODE_WAITING).nameRu);
        assertEquals(OrderStatuses.COLOR_TEAL, laundry.status(OrderStatuses.CODE_WAITING).colorKey);

        BusinessProfile beauty = BusinessProfile.defaultFor(BusinessTypes.BEAUTY_SALON);
        assertFalse(beauty.useStock);
        assertEquals(3, beauty.orderedFields().size());
        assertEquals(FieldType.CHOICE, beauty.find("beauty_service").type);
        assertEquals(FieldType.DATE, beauty.find("visit_date").type);
        assertEquals("Записи", beauty.getTerm(Terms.ORDERS, "ru"));
        assertEquals("Гости", beauty.getTerm(Terms.CLIENTS, "ru"));
        assertEquals(4, beauty.enabledStatuses().size());
        assertFalse(beauty.status(OrderStatuses.CODE_WAITING).enabled);

        // Round-trip через JSON сохраняет дефолтные статусы и настройки нового пресета
        BusinessProfile beautyBack = BusinessProfile.fromJson(beauty.toJson().toString(), BusinessTypes.BEAUTY_SALON);
        assertFalse(beautyBack.useStock);
        assertFalse(beautyBack.status(OrderStatuses.CODE_WAITING).enabled);
        assertEquals("Записан", beautyBack.status(OrderStatuses.CODE_NEW).nameRu);
    }
}
