package com.fixlist.ui.common;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Filter;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fixlist.R;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Помощник для привязки цельного выпадающего списка:
 * связывает TextInputLayout (OutlinedBox.ExposedDropdownMenu) + SeamlessDropdownView + список пунктов,
 * скрывает уже выбранный пункт из раскрытого меню, использует нефильтрующий ArrayAdapter,
 * вызывает колбэк выбора через view.post(...) и позволяет обновлять подписи без пересоздания экрана.
 */
public final class SeamlessDropdownHelper {

    /** Колбэк выбора пункта пользователем. */
    public interface OnItemSelectedListener {
        void onItemSelected(int index, @NonNull String label);
    }

    private final TextInputLayout inputLayout;
    private final SeamlessDropdownView dropdownView;
    private final NonFilteringArrayAdapter adapter;

    private final List<String> allLabels = new ArrayList<>();
    private final List<SeamlessDropdownFilter.Entry> visibleEntries = new ArrayList<>();
    private int selectedIndex = -1;
    private boolean hideSelectedItem = true;

    @Nullable
    private OnItemSelectedListener listener;

    private SeamlessDropdownHelper(@NonNull TextInputLayout inputLayout,
                                   @NonNull SeamlessDropdownView dropdownView,
                                   @Nullable OnItemSelectedListener listener) {
        this.inputLayout = inputLayout;
        this.dropdownView = dropdownView;
        this.listener = listener;
        this.adapter = new NonFilteringArrayAdapter(dropdownView.getContext());

        this.dropdownView.attachTextInputLayout(inputLayout);
        this.dropdownView.applyDropdownDefaults();
        this.dropdownView.setAdapter(this.adapter);
        this.dropdownView.setOnItemClickListener((parent, view, position, id) -> handleItemClick(position));
    }

    /** Привязывает список строк к TextInputLayout и SeamlessDropdownView. */
    @NonNull
    public static SeamlessDropdownHelper bind(@NonNull TextInputLayout inputLayout,
                                              @NonNull SeamlessDropdownView dropdownView,
                                              @NonNull List<String> labels,
                                              int selectedIndex,
                                              @Nullable OnItemSelectedListener listener) {
        SeamlessDropdownHelper helper = new SeamlessDropdownHelper(inputLayout, dropdownView, listener);
        helper.setItems(labels, selectedIndex);
        return helper;
    }

    /** Перегрузка для массива строк. */
    @NonNull
    public static SeamlessDropdownHelper bind(@NonNull TextInputLayout inputLayout,
                                              @NonNull SeamlessDropdownView dropdownView,
                                              @NonNull String[] labels,
                                              int selectedIndex,
                                              @Nullable OnItemSelectedListener listener) {
        return bind(inputLayout, dropdownView, Arrays.asList(labels), selectedIndex, listener);
    }

    /**
     * Обновляет список подписей и выбранный индекс без пересоздания экрана
     * (например, при смене языка на лету). Колбэк выбора при этом не вызывается.
     */
    public void setItems(@NonNull List<String> labels, int selectedIndex) {
        allLabels.clear();
        for (String label : labels) {
            allLabels.add(label != null ? label : "");
        }
        this.selectedIndex = SeamlessDropdownFilter.clampSelectedIndex(allLabels, selectedIndex);
        rebuildVisibleItemsAndText();
    }

    /** Перегрузка обновления списка подписей для массива строк. */
    public void setItems(@NonNull String[] labels, int selectedIndex) {
        setItems(Arrays.asList(labels), selectedIndex);
    }

    /** Программно меняет выбранный индекс без вызова пользовательского колбэка. */
    public void setSelectedIndex(int selectedIndex) {
        this.selectedIndex = SeamlessDropdownFilter.clampSelectedIndex(allLabels, selectedIndex);
        rebuildVisibleItemsAndText();
    }

    /**
     * Управляет скрытием выбранного пункта из раскрытого списка (по умолчанию true).
     */
    public void setHideSelectedItem(boolean hideSelectedItem) {
        if (this.hideSelectedItem != hideSelectedItem) {
            this.hideSelectedItem = hideSelectedItem;
            rebuildVisibleItemsAndText();
        }
    }

    /** Обновляет слушатель выбора пункта. */
    public void setOnItemSelectedListener(@Nullable OnItemSelectedListener listener) {
        this.listener = listener;
    }

    /** Возвращает текущий выбранный индекс в исходном списке или -1, если ничего не выбрано. */
    public int getSelectedIndex() {
        return selectedIndex;
    }

    /** Возвращает текущую выбранную подпись или null, если пункт не выбран. */
    @Nullable
    public String getSelectedLabel() {
        if (selectedIndex < 0 || selectedIndex >= allLabels.size()) {
            return null;
        }
        return allLabels.get(selectedIndex);
    }

    /** Возвращает неизменяемый список подписей, которые сейчас видны в раскрытом меню. */
    @NonNull
    public List<String> getVisibleLabels() {
        return Collections.unmodifiableList(SeamlessDropdownFilter.extractLabels(visibleEntries));
    }

    @NonNull
    public TextInputLayout getInputLayout() {
        return inputLayout;
    }

    @NonNull
    public SeamlessDropdownView getDropdownView() {
        return dropdownView;
    }

    private void handleItemClick(int visiblePosition) {
        final int chosenOriginalIndex = SeamlessDropdownFilter.mapVisiblePositionToOriginalIndex(
                visibleEntries, visiblePosition
        );
        if (chosenOriginalIndex < 0 || chosenOriginalIndex >= allLabels.size()) {
            return;
        }
        final String chosenLabel = allLabels.get(chosenOriginalIndex);
        this.selectedIndex = chosenOriginalIndex;
        rebuildVisibleItemsAndText();

        final OnItemSelectedListener callback = this.listener;
        if (callback != null) {
            // Вызываем колбэк через post, чтобы попап успел полностью закрыться до смены темы/языка.
            dropdownView.post(() -> callback.onItemSelected(chosenOriginalIndex, chosenLabel));
        }
    }

    private void rebuildVisibleItemsAndText() {
        visibleEntries.clear();
        int excludeIndex = hideSelectedItem ? selectedIndex : -1;
        visibleEntries.addAll(SeamlessDropdownFilter.filterExcludingSelected(allLabels, excludeIndex));
        adapter.replaceAll(SeamlessDropdownFilter.extractLabels(visibleEntries));

        String currentLabel = (selectedIndex >= 0 && selectedIndex < allLabels.size())
                ? allLabels.get(selectedIndex)
                : "";
        dropdownView.setText(currentLabel, false);
    }

    /**
     * Нефильтрующий ArrayAdapter: встроенный Filter всегда возвращает все доступные пункты,
     * чтобы AutoCompleteTextView никогда не сужал список по тексту выбранного значения.
     */
    private static final class NonFilteringArrayAdapter extends ArrayAdapter<String> {

        private final List<String> items = new ArrayList<>();
        private final Filter passThroughFilter = new Filter() {
            @Override
            protected FilterResults performFiltering(CharSequence constraint) {
                FilterResults results = new FilterResults();
                List<String> snapshot = new ArrayList<>(items);
                results.values = snapshot;
                results.count = snapshot.size();
                return results;
            }

            @Override
            protected void publishResults(CharSequence constraint, FilterResults results) {
                notifyDataSetChanged();
            }
        };

        NonFilteringArrayAdapter(@NonNull Context context) {
            super(context, android.R.layout.simple_list_item_1, new ArrayList<>());
        }

        void replaceAll(@NonNull List<String> newItems) {
            items.clear();
            items.addAll(newItems);
            setNotifyOnChange(false);
            clear();
            addAll(newItems);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Filter getFilter() {
            return passThroughFilter;
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            View view = super.getView(position, convertView, parent);
            if (view instanceof TextView) {
                TextView tv = (TextView) view;
                tv.setTextColor(resolveOnSurfaceColor(parent.getContext()));
            }
            return view;
        }

        @ColorInt
        private static int resolveOnSurfaceColor(@NonNull Context context) {
            TypedValue tv = new TypedValue();
            if (context.getTheme().resolveAttribute(
                    com.google.android.material.R.attr.colorOnSurface, tv, true)) {
                if (tv.resourceId != 0) {
                    return ContextCompat.getColor(context, tv.resourceId);
                }
                if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                        && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                    return tv.data;
                }
            }
            return ContextCompat.getColor(context, R.color.on_surface);
        }
    }
}
