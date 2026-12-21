package com.fixlist.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.fixlist.data.database.entity.Order;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

public class OrderFieldCodecTest {

    private BusinessProfile repair;
    private BusinessProfile auto;

    @Before
    public void setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        repair = BusinessProfile.defaultFor("mobile_repair");
        auto = BusinessProfile.defaultFor("auto_service");
    }

    private static Map<String, String> map(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    private static Order legacyOrder(String device, String problem) {
        Order o = new Order();
        o.setDeviceInfo(device);
        o.setProblem(problem);
        return o;
    }

    // ---------------------------------------------------- чтение старых заказов

    @Test
    public void legacyRepairOrderIsReadAsWholeColumns() {
        Map<String, String> v = OrderFieldCodec.read(legacyOrder("iPhone 12", "Не включается"), repair);
        assertEquals("iPhone 12", v.get("device"));
        assertEquals("Не включается", v.get("problem"));
    }

    @Test
    public void legacyAutoOrderInRussianIsParsed() {
        Order o = legacyOrder("Марка: Lada, VIN: X1, Гос.номер: А123, Пробег: 100", "Замена масла");
        Map<String, String> v = OrderFieldCodec.read(o, auto);
        assertEquals("Lada", v.get("model"));
        assertEquals("X1", v.get("vin"));
        assertEquals("А123", v.get("plate"));
        assertEquals("100", v.get("mileage"));
        assertEquals("Замена масла", v.get("work_type"));
    }

    @Test
    public void legacyAutoOrderInEnglishIsParsed() {
        Order o = legacyOrder("Model: Kia, VIN: V2, Plate: B7, Mileage: 55", "Oil change");
        Map<String, String> v = OrderFieldCodec.read(o, auto);
        assertEquals("Kia", v.get("model"));
        assertEquals("V2", v.get("vin"));
        assertEquals("B7", v.get("plate"));
        assertEquals("55", v.get("mileage"));
        assertEquals("Oil change", v.get("work_type"));
    }

    @Test
    public void legacyOrderWithMissingPartsGivesEmptyValues() {
        Map<String, String> v = OrderFieldCodec.read(legacyOrder("Марка: Lada", ""), auto);
        assertEquals("Lada", v.get("model"));
        assertEquals("", v.get("vin"));
        assertEquals("", v.get("work_type"));
    }

    @Test
    public void nullColumnsDoNotCrash() {
        Order o = new Order();
        o.setDeviceInfo(null);
        o.setProblem(null);
        assertEquals("", OrderFieldCodec.read(o, repair).get("device"));
    }

    @Test
    public void customFieldsWinOverLegacyColumns() {
        Order o = legacyOrder("устаревшее", "устаревшее");
        o.setCustomFields("{\"device\":\"Pixel\",\"problem\":\"Экран\"}");
        Map<String, String> v = OrderFieldCodec.read(o, repair);
        assertEquals("Pixel", v.get("device"));
        assertEquals("Экран", v.get("problem"));
    }

    @Test
    public void malformedCustomFieldsFallBackToLegacy() {
        Order o = legacyOrder("iPhone", "Экран");
        o.setCustomFields("это не json");
        assertEquals("iPhone", OrderFieldCodec.read(o, repair).get("device"));
    }

    @Test
    public void blankCustomFieldsFallBackToLegacy() {
        Order o = legacyOrder("iPhone", "Экран");
        o.setCustomFields("   ");
        assertEquals("iPhone", OrderFieldCodec.read(o, repair).get("device"));
    }

    // ---------------------------------------------------- запись

    @Test
    public void writeRepairKeepsColumnsAsBefore() {
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone 12", "problem", "Экран"), "ru");
        assertEquals("iPhone 12", o.getDeviceInfo());
        assertEquals("Экран", o.getProblem());
        assertNotNull(o.getCustomFields());
    }

    @Test
    public void writeAutoGivesTheSameGluedStringAsOldForm() {
        Order o = new Order();
        Map<String, String> v = map("model", "Lada", "vin", "X1", "plate", "А123", "mileage", "100",
                "work_type", "Замена масла");
        OrderFieldCodec.write(o, auto, v, "ru");
        assertEquals("Марка: Lada, VIN: X1, Гос.номер: А123, Пробег: 100", o.getDeviceInfo());
        assertEquals("Замена масла", o.getProblem());

        Order en = new Order();
        OrderFieldCodec.write(en, auto, v, "en");
        assertEquals("Model: Lada, VIN: X1, Plate: А123, Mileage: 100", en.getDeviceInfo());
    }

    @Test
    public void writtenValuesReadBackExactly() {
        Order o = new Order();
        Map<String, String> v = map("model", "Lada", "vin", "X1", "plate", "А123", "mileage", "100",
                "work_type", "Замена масла");
        OrderFieldCodec.write(o, auto, v, "ru");
        Map<String, String> back = OrderFieldCodec.read(o, auto);
        for (Map.Entry<String, String> e : v.entrySet()) {
            assertEquals(e.getValue(), back.get(e.getKey()));
        }
    }

    @Test
    public void valueWithCommaAndColonSurvives() {
        Order o = new Order();
        OrderFieldCodec.write(o, auto, map("model", "Toyota, Corolla: 2019", "vin", "X1"), "ru");
        Map<String, String> back = OrderFieldCodec.read(o, auto);
        assertEquals("Toyota, Corolla: 2019", back.get("model"));
        assertEquals("X1", back.get("vin"));
    }

    @Test
    public void blankValuesAreNotStored() {
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone", "problem", "   "), "ru");
        JSONObject json = parse(o.getCustomFields());
        assertTrue(json.has("device"));
        assertTrue(!json.has("problem"));
        assertEquals("", o.getProblem());
    }

    @Test
    public void clearingEveryFieldResetsCustomFieldsToNull() {
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone"), "ru");
        OrderFieldCodec.write(o, repair, map("device", ""), "ru");
        assertNull(o.getCustomFields());
        assertEquals("", o.getDeviceInfo());
    }

    @Test
    public void fieldsMissingFromValuesKeepTheirValue() {
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone", "problem", "Экран"), "ru");
        OrderFieldCodec.write(o, repair, map("problem", "Батарея"), "ru");
        assertEquals("iPhone", OrderFieldCodec.read(o, repair).get("device"));
        assertEquals("Батарея", OrderFieldCodec.read(o, repair).get("problem"));
    }

    @Test
    public void unknownKeysInValuesAreIgnored() {
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone", "ghost", "x"), "ru");
        assertTrue(!parse(o.getCustomFields()).has("ghost"));
    }

    @Test
    public void nullValuesMapDoesNotCrash() {
        Order o = legacyOrder("iPhone", "Экран");
        OrderFieldCodec.write(o, repair, null, "ru");
        assertEquals("iPhone", o.getDeviceInfo());
        assertEquals("Экран", o.getProblem());
    }

    // ---------------------------------------------------- поля владельца

    @Test
    public void customFieldIsAppendedToDeviceColumnWithItsLabel() {
        FieldDef color = repair.addCustomField(FieldType.TEXT, "Цвет", "Color");
        Order o = new Order();
        Map<String, String> v = map("device", "iPhone 12", color.key, "Чёрный, матовый");
        OrderFieldCodec.write(o, repair, v, "ru");
        assertEquals("iPhone 12, Цвет: Чёрный, матовый", o.getDeviceInfo());
        assertEquals("Чёрный, матовый", OrderFieldCodec.read(o, repair).get(color.key));

        Order en = new Order();
        OrderFieldCodec.write(en, repair, v, "en");
        assertEquals("iPhone 12, Color: Чёрный, матовый", en.getDeviceInfo());
    }

    @Test
    public void choiceIsStoredAsIdAndShownByLabel() {
        FieldDef color = repair.addCustomField(FieldType.CHOICE, "Цвет", "Color");
        FieldDef.Option black = color.addOption("Чёрный", "Black");
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone", color.key, black.id), "ru");
        assertEquals(black.id, parse(o.getCustomFields()).optString(color.key));
        assertEquals("iPhone, Цвет: Чёрный", o.getDeviceInfo());

        // переименование варианта меняет показ, но не сохранённое значение
        black.ru = "Графит";
        OrderFieldCodec.write(o, repair, map("device", "iPhone"), "ru");
        assertEquals(black.id, OrderFieldCodec.read(o, repair).get(color.key));
        assertEquals("iPhone, Цвет: Графит", o.getDeviceInfo());
    }

    @Test
    public void deletedChoiceOptionIsShownEmpty() {
        FieldDef color = repair.addCustomField(FieldType.CHOICE, "Цвет", "Color");
        assertEquals("", OrderFieldCodec.displayValue(color, "o_gone", "ru"));
        // значение, не похожее на идентификатор варианта, показывается как есть
        assertEquals("Красный", OrderFieldCodec.displayValue(color, "Красный", "ru"));
    }

    @Test
    public void deletedChoiceOptionDoesNotAppearInListText() {
        FieldDef color = repair.addCustomField(FieldType.CHOICE, "Цвет", "Color");
        FieldDef.Option black = color.addOption("Чёрный", "Black");
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone", color.key, black.id), "ru");
        assertEquals("iPhone, Цвет: Чёрный", o.getDeviceInfo());
        color.options.clear();
        OrderFieldCodec.write(o, repair, map("device", "iPhone"), "ru");
        assertEquals("iPhone", o.getDeviceInfo());
    }

    @Test
    public void numberUsesDotAsSeparator() {
        FieldDef weight = repair.addCustomField(FieldType.NUMBER, "Вес", "Weight");
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "Весы", weight.key, " 12,5 "), "ru");
        assertEquals("12.5", OrderFieldCodec.read(o, repair).get(weight.key));
    }

    @Test
    public void dateIsShownInReadableForm() {
        FieldDef d = repair.addCustomField(FieldType.DATE, "Покупка", "Bought");
        assertEquals("14.11.2023", OrderFieldCodec.displayValue(d, "1700000000000", "ru"));
        assertEquals("11/14/2023", OrderFieldCodec.displayValue(d, "1700000000000", "en"));
        assertEquals("не дата", OrderFieldCodec.displayValue(d, "не дата", "ru"));
    }

    @Test
    public void customFieldWithoutLabelFallsBackToKey() {
        FieldDef f = repair.addCustomField(FieldType.TEXT, "", "");
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "X", f.key, "значение"), "ru");
        assertEquals("X, " + f.key + ": значение", o.getDeviceInfo());
    }

    // ---------------------------------------------------- скрытые и удалённые поля

    @Test
    public void hiddenFieldValueIsNotLost() {
        Order o = new Order();
        OrderFieldCodec.write(o, auto, map("model", "Lada", "vin", "X1"), "ru");
        auto.find("vin").visible = false;
        OrderFieldCodec.write(o, auto, map("model", "Niva"), "ru");
        assertEquals("X1", OrderFieldCodec.read(o, auto).get("vin"));
        assertEquals("Марка: Niva, VIN: X1", o.getDeviceInfo());
    }

    @Test
    public void legacyOrderKeepsHiddenValueAfterEditing() {
        Order o = legacyOrder("Марка: Lada, VIN: X1, Гос.номер: А123, Пробег: 100", "Замена масла");
        auto.find("vin").visible = false;
        OrderFieldCodec.write(o, auto, map("work_type", "Диагностика"), "ru");
        assertEquals("X1", OrderFieldCodec.read(o, auto).get("vin"));
        assertEquals("Lada", OrderFieldCodec.read(o, auto).get("model"));
        assertEquals("Диагностика", OrderFieldCodec.read(o, auto).get("work_type"));
    }

    @Test
    public void valueOfFieldRemovedFromProfileStaysInStoredJson() {
        FieldDef f = repair.addCustomField(FieldType.TEXT, "Метка", "");
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "X", f.key, "важно"), "ru");
        repair.removeCustomField(f.key);
        OrderFieldCodec.write(o, repair, map("device", "Y"), "ru");
        assertEquals("важно", parse(o.getCustomFields()).optString(f.key));
        assertEquals("Y", o.getDeviceInfo());
    }

    // ---------------------------------------------------- пресет заказа

    @Test
    public void presetIsRecordedWhenValuesAreWritten() {
        Order a = new Order();
        OrderFieldCodec.write(a, auto, map("model", "Lada"), "ru");
        assertEquals("auto_service", OrderFieldCodec.presetOf(a));

        Order r = new Order();
        OrderFieldCodec.write(r, repair, map("device", "iPhone"), "ru");
        assertEquals("mobile_repair", OrderFieldCodec.presetOf(r));
    }

    @Test
    public void legacyOrderHasNoPreset() {
        assertNull(OrderFieldCodec.presetOf(legacyOrder("iPhone", "Экран")));
    }

    @Test
    public void emptyOrderHasNoPresetMarker() {
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", ""), "ru");
        assertNull(o.getCustomFields());
        assertNull(OrderFieldCodec.presetOf(o));
    }

    @Test
    public void presetMarkerIsNotReturnedAsAFieldValue() {
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone"), "ru");
        assertTrue(!OrderFieldCodec.read(o, repair).containsKey(OrderFieldCodec.PRESET_KEY));
    }

    @Test
    public void unknownPresetMarkerIsIgnored() {
        Order o = new Order();
        o.setCustomFields("{\"_preset\":\"electrical\",\"device\":\"X\"}");
        assertNull(OrderFieldCodec.presetOf(o));
    }

    @Test
    public void editingAnOrderByItsOwnPresetKeepsItsListText() {
        // Заказ создан в «ремонте», затем владелец переключил тип бизнеса на «автосервис».
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone 12", "problem", "Экран"), "ru");

        // Форма открывает такой заказ по полям его пресета, а не активного профиля.
        BusinessProfile own = BusinessProfile.defaultFor(OrderFieldCodec.presetOf(o));
        OrderFieldCodec.write(o, own, OrderFieldCodec.read(o, own), "ru");

        assertEquals("iPhone 12", o.getDeviceInfo());
        assertEquals("Экран", o.getProblem());
    }

    @Test
    public void editingByAForeignPresetWouldLoseText() {
        // Фиксирует причину, по которой форма берёт профиль пресета заказа: по чужому профилю
        // значения не находятся и склеенный текст пустеет.
        Order o = new Order();
        OrderFieldCodec.write(o, repair, map("device", "iPhone 12"), "ru");
        OrderFieldCodec.write(o, auto, OrderFieldCodec.read(o, auto), "ru");
        assertEquals("", o.getDeviceInfo());
    }

    // ---------------------------------------------------- обязательные поля

    @Test
    public void missingRequiredReportsEmptyRequiredFields() {
        assertEquals(Collections.singletonList("device"),
                OrderFieldCodec.missingRequired(repair, new HashMap<String, String>()));
        assertEquals(Collections.singletonList("device"),
                OrderFieldCodec.missingRequired(repair, map("device", "   ")));
        assertEquals(Collections.<String>emptyList(),
                OrderFieldCodec.missingRequired(repair, map("device", "iPhone")));
        assertEquals(Collections.singletonList("device"),
                OrderFieldCodec.missingRequired(repair, null));
    }

    @Test
    public void hiddenRequiredFieldIsNotRequested() {
        repair.find("device").visible = false;
        assertEquals(Collections.<String>emptyList(),
                OrderFieldCodec.missingRequired(repair, new HashMap<String, String>()));
    }

    @Test
    public void customRequiredFieldIsRequested() {
        FieldDef f = repair.addCustomField(FieldType.TEXT, "Метка", "");
        f.required = true;
        List<String> missing = OrderFieldCodec.missingRequired(repair, map("device", "X"));
        assertEquals(Arrays.asList(f.key), missing);
    }

    // ---------------------------------------------------- кастомные профили с нуля

    @Test
    public void customProfileWritesFirstFieldToDeviceAndRestToProblem() {
        BusinessProfile salon = BusinessProfile.createCustom("Салон", "Salon", "💅", false);
        FieldDef service = salon.addCustomField(FieldType.TEXT, "Услуга", "Service");
        FieldDef style = salon.addCustomField(FieldType.TEXT, "Пожелание", "Style");
        FieldDef tier = salon.addCustomField(FieldType.CHOICE, "Уровень", "Tier");
        FieldDef.Option vip = tier.addOption("VIP", "VIP");

        Order o = new Order();
        OrderFieldCodec.write(o, salon, map(
                service.key, "Маникюр",
                style.key, "Френч, матовый",
                tier.key, vip.id
        ), "ru");

        assertEquals(salon.presetKey, OrderFieldCodec.presetOf(o));
        assertEquals("Услуга: Маникюр", o.getDeviceInfo());
        assertEquals("Пожелание: Френч, матовый, Уровень: VIP", o.getProblem());

        Map<String, String> back = OrderFieldCodec.read(o, salon);
        assertEquals("Маникюр", back.get(service.key));
        assertEquals("Френч, матовый", back.get(style.key));
        assertEquals(vip.id, back.get(tier.key));
    }

    @Test
    public void customProfileWithSingleFilledFieldLeavesProblemEmpty() {
        BusinessProfile custom = BusinessProfile.createCustom("Услуги", "Services", "", false);
        FieldDef first = custom.addCustomField(FieldType.TEXT, "Название", "Title");
        custom.addCustomField(FieldType.TEXT, "Комментарий", "Comment");

        Order o = new Order();
        OrderFieldCodec.write(o, custom, map(first.key, "Консультация"), "ru");

        assertEquals("Название: Консультация", o.getDeviceInfo());
        assertEquals("", o.getProblem());
    }

    @Test
    public void readRawDisplayEntriesSupportsDeletedCustomProfileFallback() {
        BusinessProfile custom = BusinessProfile.createCustom("Фотостудия", "Studio", "📷", false);
        FieldDef shoot = custom.addCustomField(FieldType.TEXT, "Съёмка", "Shoot");
        FieldDef notes = custom.addCustomField(FieldType.TEXT, "Детали", "Details");
        FieldDef date = custom.addCustomField(FieldType.DATE, "Дата", "Date");

        Order o = new Order();
        OrderFieldCodec.write(o, custom, map(
                shoot.key, "Портретная",
                notes.key, "Свет мягкий, фон серый",
                date.key, "1700000000000"
        ), "ru");

        // С живым профилем
        Map<String, String> withProfile = OrderFieldCodec.readRawDisplayEntries(o, custom, "ru");
        assertEquals("Портретная", withProfile.get("Съёмка"));
        assertEquals("Свет мягкий, фон серый", withProfile.get("Детали"));
        assertEquals("14.11.2023", withProfile.get("Дата"));

        // После удаления кастомного профиля (profile == null)
        Map<String, String> withoutProfile = OrderFieldCodec.readRawDisplayEntries(o, null, "ru");
        assertEquals("Портретная", withoutProfile.get("Съёмка"));
        assertEquals("Свет мягкий, фон серый", withoutProfile.get("Детали"));
        assertEquals("14.11.2023", withoutProfile.get("Дата"));

        // После удаления профиля, когда ProfileStore.load вернул пустой кастомный профиль
        BusinessProfile emptyCustom = BusinessProfile.defaultFor(custom.presetKey);
        Map<String, String> withEmptyProfile = OrderFieldCodec.readRawDisplayEntries(o, emptyCustom, "ru");
        assertEquals("Портретная", withEmptyProfile.get("Съёмка"));
        assertEquals("14.11.2023", withEmptyProfile.get("Дата"));

        // Если deviceInfo/problem пусты, fallback берёт сырые значения из customFields (без _preset)
        Order rawOnly = new Order();
        rawOnly.setCustomFields("{\"_preset\":\"c_12345678\",\"u_11111111\":\"Значение\"}");
        Map<String, String> rawFallback = OrderFieldCodec.readRawDisplayEntries(rawOnly, null, "ru");
        assertEquals(1, rawFallback.size());
        assertEquals("Значение", rawFallback.get("u_11111111"));
    }

    private static JSONObject parse(String json) {
        try {
            return new JSONObject(json);
        } catch (Exception e) {
            throw new AssertionError("customFields is not JSON: " + json);
        }
    }
}
