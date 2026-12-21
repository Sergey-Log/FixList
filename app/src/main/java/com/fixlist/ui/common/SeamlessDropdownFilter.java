package com.fixlist.ui.common;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Чистая логика фильтрации пунктов для цельного выпадающего списка:
 * скрывает текущий выбранный пункт из раскрытого меню и сопоставляет
 * видимые позиции обратно с исходными индексами.
 */
public final class SeamlessDropdownFilter {

    /**
     * Элемент раскрытого списка: исходный индекс и отображаемая подпись.
     */
    public static final class Entry {
        public final int originalIndex;
        @NonNull
        public final String label;

        public Entry(int originalIndex, @NonNull String label) {
            this.originalIndex = originalIndex;
            this.label = label;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Entry)) return false;
            Entry other = (Entry) o;
            return originalIndex == other.originalIndex && label.equals(other.label);
        }

        @Override
        public int hashCode() {
            return 31 * originalIndex + label.hashCode();
        }

        @NonNull
        @Override
        public String toString() {
            return label;
        }
    }

    private SeamlessDropdownFilter() {
    }

    /**
     * Нормализует выбранный индекс: возвращает индекс в пределах списка либо -1,
     * если список пуст или индекс выходит за границы.
     */
    public static int clampSelectedIndex(@Nullable List<String> allLabels, int selectedIndex) {
        if (allLabels == null || selectedIndex < 0 || selectedIndex >= allLabels.size()) {
            return -1;
        }
        return selectedIndex;
    }

    /**
     * Формирует список пунктов для раскрытого меню, исключая уже выбранный элемент.
     * Если выбранный индекс вне границ (например, -1), возвращаются все пункты.
     */
    @NonNull
    public static List<Entry> filterExcludingSelected(@Nullable List<String> allLabels, int selectedIndex) {
        if (allLabels == null || allLabels.isEmpty()) {
            return Collections.emptyList();
        }
        int clamped = clampSelectedIndex(allLabels, selectedIndex);
        List<Entry> result = new ArrayList<>(Math.max(0, allLabels.size() - (clamped >= 0 ? 1 : 0)));
        for (int i = 0; i < allLabels.size(); i++) {
            if (i == clamped) {
                continue;
            }
            String raw = allLabels.get(i);
            result.add(new Entry(i, raw != null ? raw : ""));
        }
        return result;
    }

    /**
     * Извлекает подписи видимых пунктов для передачи в адаптер.
     */
    @NonNull
    public static List<String> extractLabels(@Nullable List<Entry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> labels = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            labels.add(entry.label);
        }
        return labels;
    }

    /**
     * Переводит позицию в отфильтрованном списке обратно в исходный индекс.
     * Возвращает -1, если позиция некорректна.
     */
    public static int mapVisiblePositionToOriginalIndex(@Nullable List<Entry> visibleEntries, int visiblePosition) {
        if (visibleEntries == null || visiblePosition < 0 || visiblePosition >= visibleEntries.size()) {
            return -1;
        }
        return visibleEntries.get(visiblePosition).originalIndex;
    }
}
