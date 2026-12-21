package com.fixlist.ui.common;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Модульные тесты чистой логики фильтрации выбранного пункта в SeamlessDropdownFilter.
 */
public class SeamlessDropdownFilterTest {

    @Test
    public void hidesSelectedMiddleItemAndMapsIndicesBack() {
        List<String> themes = Arrays.asList("Светлая", "Тёмная", "Системная");

        List<SeamlessDropdownFilter.Entry> visible =
                SeamlessDropdownFilter.filterExcludingSelected(themes, 1);

        assertEquals(Arrays.asList("Светлая", "Системная"), SeamlessDropdownFilter.extractLabels(visible));
        assertEquals(0, SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(visible, 0));
        assertEquals(2, SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(visible, 1));
    }

    @Test
    public void hidesFirstItemAndRebuildsAfterSelectionChange() {
        List<String> languages = Arrays.asList("Русский", "English");

        List<SeamlessDropdownFilter.Entry> initial =
                SeamlessDropdownFilter.filterExcludingSelected(languages, 0);
        assertEquals(Collections.singletonList("English"), SeamlessDropdownFilter.extractLabels(initial));
        int chosen = SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(initial, 0);
        assertEquals(1, chosen);

        List<SeamlessDropdownFilter.Entry> afterSwitch =
                SeamlessDropdownFilter.filterExcludingSelected(languages, chosen);
        assertEquals(Collections.singletonList("Русский"), SeamlessDropdownFilter.extractLabels(afterSwitch));
        assertEquals(0, SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(afterSwitch, 0));
    }

    @Test
    public void returnsAllItemsWhenNoSelection() {
        List<String> items = Arrays.asList("Экспорт JSON", "Импорт JSON");

        List<SeamlessDropdownFilter.Entry> visible =
                SeamlessDropdownFilter.filterExcludingSelected(items, -1);

        assertEquals(items, SeamlessDropdownFilter.extractLabels(visible));
        assertEquals(0, SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(visible, 0));
        assertEquals(1, SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(visible, 1));
    }

    @Test
    public void handlesSingleItemEmptyAndOutOfBoundsSafely() {
        List<String> single = Collections.singletonList("Единственный");
        assertTrue(SeamlessDropdownFilter.filterExcludingSelected(single, 0).isEmpty());

        assertTrue(SeamlessDropdownFilter.filterExcludingSelected(Collections.emptyList(), 0).isEmpty());
        assertTrue(SeamlessDropdownFilter.filterExcludingSelected(null, 0).isEmpty());

        assertEquals(-1, SeamlessDropdownFilter.clampSelectedIndex(single, -1));
        assertEquals(-1, SeamlessDropdownFilter.clampSelectedIndex(single, 5));
        assertEquals(0, SeamlessDropdownFilter.clampSelectedIndex(single, 0));

        List<SeamlessDropdownFilter.Entry> visible =
                SeamlessDropdownFilter.filterExcludingSelected(Arrays.asList("A", "B"), 99);
        assertEquals(Arrays.asList("A", "B"), SeamlessDropdownFilter.extractLabels(visible));
        assertEquals(-1, SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(visible, -1));
        assertEquals(-1, SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(visible, 2));
    }

    @Test
    public void replacesNullLabelsWithEmptyString() {
        List<String> labels = Arrays.asList("Первый", null, "Третий");

        List<SeamlessDropdownFilter.Entry> visible =
                SeamlessDropdownFilter.filterExcludingSelected(labels, 0);

        assertEquals(Arrays.asList("", "Третий"), SeamlessDropdownFilter.extractLabels(visible));
        assertEquals(1, SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(visible, 0));
    }
}
