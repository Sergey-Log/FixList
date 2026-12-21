package com.fixlist.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Модульные тесты для настраиваемых статусов заказов ({@link StatusDef}, {@link OrderStatuses})
 * и их интеграции с {@link BusinessProfile}.
 */
public class OrderStatusesTest {

    private static List<Integer> codes(List<StatusDef> list) {
        List<Integer> res = new ArrayList<>();
        for (StatusDef s : list) res.add(s.code);
        return res;
    }

    @Test
    public void defaultStatusesHaveFiveStagesWithDefaultColors() {
        List<StatusDef> list = OrderStatuses.defaultStatuses();
        assertEquals(5, list.size());
        assertEquals(Arrays.asList(0, 1, 2, 3, 4), codes(list));
        assertEquals("blue", list.get(0).colorKey);
        assertEquals("orange", list.get(1).colorKey);
        assertEquals("purple", list.get(2).colorKey);
        assertEquals("green", list.get(3).colorKey);
        assertEquals("gray", list.get(4).colorKey);
        for (StatusDef s : list) {
            assertEquals("", s.nameRu);
            assertEquals("", s.nameEn);
            assertTrue(s.enabled);
        }
    }

    @Test
    public void requiredStatusesCannotBeDisabled() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        assertFalse(p.status(0).isToggleable());
        assertFalse(p.status(3).isToggleable());
        assertFalse(p.status(4).isToggleable());

        p.setStatus(0, "Принят", "Received", "teal", false);
        p.setStatus(3, "Выполнен", "Done", "green", false);
        p.setStatus(4, "Закрыт", "Closed", "gray", false);

        assertTrue(p.status(0).enabled);
        assertTrue(p.status(3).enabled);
        assertTrue(p.status(4).enabled);
        assertEquals(5, p.enabledStatuses().size());
    }

    @Test
    public void intermediateStatusesCanBeDisabledAndReenabled() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        assertTrue(p.status(1).isToggleable());
        assertTrue(p.status(2).isToggleable());

        p.setStatus(1, "", "", "orange", false);
        p.setStatus(2, "", "", "purple", false);

        assertFalse(p.status(1).enabled);
        assertFalse(p.status(2).enabled);
        assertEquals(Arrays.asList(0, 3, 4), codes(p.enabledStatuses()));

        p.setStatus(1, "Диагностика", "Diagnostics", "amber", true);
        assertTrue(p.status(1).enabled);
        assertEquals(Arrays.asList(0, 1, 3, 4), codes(OrderStatuses.enabledStatuses(p)));
    }

    @Test
    public void selectableStatusesPreserveDisabledCurrentOrderStatus() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        p.setStatus(1, "В работе", "", "orange", false);
        p.setStatus(2, "Ожидание", "", "purple", false);

        // Для нового заказа (currentCode = -1) и для заказа со статусом 0 — только включённые
        assertEquals(Arrays.asList(0, 3, 4), codes(OrderStatuses.selectableStatuses(p, -1)));
        assertEquals(Arrays.asList(0, 3, 4), codes(OrderStatuses.selectableStatuses(p, 0)));

        // Для старого заказа, оставшегося в отключённом статусе 2 — код 2 сохраняется на своей позиции
        assertEquals(Arrays.asList(0, 2, 3, 4), codes(OrderStatuses.selectableStatuses(p, 2)));
        assertEquals(Arrays.asList(0, 1, 3, 4), codes(OrderStatuses.selectableStatuses(p, 1)));
    }

    @Test
    public void renameRuEnWithLanguageFallback() {
        StatusDef onlyRu = new StatusDef(0, "Принят", "", "blue", true);
        assertEquals("Принят", onlyRu.label("ru"));
        assertEquals("Принят", onlyRu.label("en"));

        StatusDef onlyEn = new StatusDef(1, "", "In repair", "orange", true);
        assertEquals("In repair", onlyEn.label("ru"));
        assertEquals("In repair", onlyEn.label("en"));

        StatusDef both = new StatusDef(3, "Готово к выдаче", "Ready for pickup", "green", true);
        assertEquals("Готово к выдаче", both.label("ru"));
        assertEquals("Ready for pickup", both.label("en"));

        StatusDef empty = new StatusDef(4, "  ", null, "gray", true);
        assertEquals("", empty.label("ru"));
        assertEquals("", empty.label("en"));
    }

    @Test
    public void colorKeyValidationAndNormalization() {
        String[] palette = OrderStatuses.colorKeys();
        assertEquals(8, palette.length);
        for (String key : palette) {
            assertTrue(OrderStatuses.isValidColorKey(key));
            assertEquals(key, OrderStatuses.normalizeColorKey(key, 0));
        }
        assertFalse(OrderStatuses.isValidColorKey(null));
        assertFalse(OrderStatuses.isValidColorKey(""));
        assertFalse(OrderStatuses.isValidColorKey("pink"));

        assertEquals("blue", OrderStatuses.normalizeColorKey("invalid", 0));
        assertEquals("orange", OrderStatuses.normalizeColorKey(null, 1));
        assertEquals("purple", OrderStatuses.normalizeColorKey("  ", 2));
        assertEquals("green", OrderStatuses.normalizeColorKey("neon", 3));
        assertEquals("gray", OrderStatuses.normalizeColorKey("unknown", 4));
    }

    @Test
    public void statusesSurviveJsonRoundTripAndEnforceInvariants() throws Exception {
        BusinessProfile p = BusinessProfile.createCustom("Ателье", "Tailor", "✂️", false);
        p.setStatus(0, "Заявка", "Request", "teal", true);
        p.setStatus(1, "Пошив", "Sewing", "amber", true);
        p.setStatus(2, "Примерка", "Fitting", "red", false);
        p.setStatus(3, "Готово", "Ready", "green", true);
        p.setStatus(4, "Выдано", "Picked up", "gray", true);

        JSONObject json = p.toJson();
        JSONArray arr = json.getJSONArray("statuses");
        assertEquals(5, arr.length());

        BusinessProfile back = BusinessProfile.fromJson(json.toString(), p.presetKey);
        assertEquals("Заявка", back.status(0).nameRu);
        assertEquals("Request", back.status(0).nameEn);
        assertEquals("teal", back.status(0).colorKey);
        assertTrue(back.status(0).enabled);

        assertEquals("Пошив", back.status(1).nameRu);
        assertEquals("amber", back.status(1).colorKey);
        assertTrue(back.status(1).enabled);

        assertEquals("Примерка", back.status(2).nameRu);
        assertEquals("red", back.status(2).colorKey);
        assertFalse(back.status(2).enabled);

        assertEquals("Готово", back.status(3).nameRu);
        assertEquals("Выдано", back.status(4).nameRu);
        assertEquals(Arrays.asList(0, 1, 3, 4), codes(back.enabledStatuses()));

        // Попытка подсунуть enabled=false для обязательного статуса 0 или невалидный colorKey в JSON
        String tampered = "{\"schema\":2,\"preset\":\"mobile_repair\",\"fields\":[],"
                + "\"statuses\":[{\"code\":0,\"nameRu\":\"Старт\",\"nameEn\":\"\",\"colorKey\":\"bogus\",\"enabled\":false},"
                + "{\"code\":99,\"nameRu\":\"Лишний\",\"enabled\":true}]}";
        BusinessProfile parsed = BusinessProfile.fromJson(tampered, "mobile_repair");
        assertTrue(parsed.status(0).enabled);
        assertEquals("blue", parsed.status(0).colorKey);
        assertEquals("Старт", parsed.status(0).nameRu);
        assertNull(parsed.status(99));
        assertNotNull(parsed.status(4));
    }

    @Test
    public void legacyJsonWithoutStatusesFallsBackToDefaults() {
        String oldV1 = "{\"schema\":1,\"preset\":\"auto_service\",\"fields\":[]}";
        BusinessProfile p1 = BusinessProfile.fromJson(oldV1, "auto_service");
        assertEquals(5, p1.statuses().size());
        assertEquals(Arrays.asList(0, 1, 2, 3, 4), codes(p1.enabledStatuses()));
        assertEquals("blue", p1.status(0).colorKey);
        assertEquals("", p1.status(0).nameRu);

        String oldV2 = "{\"schema\":2,\"preset\":\"c_12345678\",\"custom\":true,\"nameRu\":\"Мойка\",\"fields\":[]}";
        BusinessProfile p2 = BusinessProfile.fromJson(oldV2, "c_12345678");
        assertEquals(5, p2.statuses().size());
        assertEquals(5, p2.enabledStatuses().size());
    }

    @Test
    public void profileCopyCopiesStatusesIndependently() {
        BusinessProfile p = BusinessProfile.defaultFor("mobile_repair");
        p.setStatus(1, "Ремонт", "Repair", "teal", false);
        BusinessProfile copy = p.copy();

        copy.setStatus(1, "Другое", "Other", "red", true);
        assertEquals("Ремонт", p.status(1).nameRu);
        assertEquals("teal", p.status(1).colorKey);
        assertFalse(p.status(1).enabled);

        assertEquals("Другое", copy.status(1).nameRu);
        assertEquals("red", copy.status(1).colorKey);
        assertTrue(copy.status(1).enabled);
    }
}
