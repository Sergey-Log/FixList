package com.fixlist.ui.orders;

import android.app.DatePickerDialog;
import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;

import com.fixlist.R;
import com.fixlist.profile.BusinessProfile;
import com.fixlist.profile.FieldDef;
import com.fixlist.profile.FieldType;
import com.fixlist.profile.OrderFieldCodec;
import com.fixlist.ui.common.SeamlessDropdownHelper;
import com.fixlist.ui.common.SeamlessDropdownView;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Строит поля карточки заказа по профилю бизнеса и собирает значения обратно.
 * Заменяет четыре прежних макета (ремонт, автосервис, химчистка, ателье).
 * <p>
 * Показываются только видимые поля профиля. Значение поля это строка: текст как есть, число
 * с точкой, дата в миллисекундах, выбор из списка как идентификатор варианта. Преобразование
 * в колонки заказа делает {@link OrderFieldCodec}.
 */
public final class OrderFormBuilder {

    private static final class FieldView {
        final FieldDef def;
        final TextInputLayout layout;
        final EditText edit;
        /** Значение полей «дата» и «выбор»; у текстовых и числовых значение читается из самого EditText. */
        String value = "";
        /** Варианты поля «выбор» в порядке показа в списке (без пункта «Не выбрано»). */
        List<FieldDef.Option> options = new ArrayList<>();
        /** Есть ли пункт «Не выбрано» на нулевой позиции списка (для необязательных полей выбора). */
        boolean choiceHasNone = false;
        /** Хелпер цельного выпадающего списка для полей типа CHOICE. */
        @Nullable
        SeamlessDropdownHelper dropdownHelper;

        FieldView(FieldDef def, TextInputLayout layout, EditText edit) {
            this.def = def;
            this.layout = layout;
            this.edit = edit;
        }
    }

    private final Context context;
    private final BusinessProfile profile;
    private final String lang;
    private final Map<String, FieldView> views = new LinkedHashMap<>();

    private OrderFormBuilder(Context context, BusinessProfile profile) {
        this.context = context;
        this.profile = profile;
        this.lang = detectLang(context);
    }

    /** Очищает контейнер и создаёт в нём поля видимой части профиля. */
    public static OrderFormBuilder build(Context context, ViewGroup container, BusinessProfile profile) {
        OrderFormBuilder form = new OrderFormBuilder(context, profile);
        container.removeAllViews();
        // Поля кладутся в собственный вертикальный столбец. Контейнер в диалоге заказа это FrameLayout,
        // а он накладывает дочерние view друг на друга; со столбцом форма не зависит от типа контейнера.
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        container.addView(column, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LayoutInflater inflater = LayoutInflater.from(context);
        for (FieldDef f : profile.visibleFields()) {
            form.addField(inflater, column, f);
        }
        return form;
    }

    public BusinessProfile getProfile() { return profile; }

    /** Язык подписей в склеенных колонках заказа: "ru" или "en". */
    public String getLang() { return lang; }

    /**
     * Заполняет поля значениями (ключ поля, значение). Поля, которых нет в {@code values},
     * и значения для скрытых полей остаются нетронутыми.
     */
    public void fill(Map<String, String> values) {
        if (values == null) return;
        for (Map.Entry<String, String> e : values.entrySet()) {
            FieldView fv = views.get(e.getKey());
            if (fv != null) setValue(fv, e.getValue() != null ? e.getValue() : "");
        }
    }

    /** Значения всех показанных полей: ключ поля, значение без пробелов по краям. */
    public Map<String, String> collect() {
        Map<String, String> result = new LinkedHashMap<>();
        for (FieldView fv : views.values()) {
            String v;
            if (fv.def.type == FieldType.CHOICE) {
                v = resolveChoiceValue(fv);
            } else if (fv.def.type == FieldType.DATE) {
                v = fv.value;
            } else {
                v = fv.edit.getText() != null ? fv.edit.getText().toString() : "";
            }
            result.put(fv.def.key, v != null ? v.trim() : "");
        }
        return result;
    }

    /**
     * Читает актуальное значение поля CHOICE. Приоритет у {@link SeamlessDropdownHelper#getSelectedIndex()},
     * так как индекс обновляется синхронно при клике (до отложенного post-колбэка).
     * Если выбран «Не выбрано» (индекс 0 при choiceHasNone), возвращает пустую строку.
     */
    private String resolveChoiceValue(FieldView fv) {
        if (fv.dropdownHelper != null) {
            int selected = fv.dropdownHelper.getSelectedIndex();
            if (selected >= 0) {
                int optIdx = fv.choiceHasNone ? selected - 1 : selected;
                return (optIdx >= 0 && optIdx < fv.options.size())
                        ? fv.options.get(optIdx).id
                        : "";
            }
        }
        return fv.value;
    }

    /**
     * Проверяет обязательные поля: у пустых показывает ошибку, первое из них получает фокус.
     * @return true, если все обязательные поля заполнены
     */
    public boolean validate() {
        List<String> missing = OrderFieldCodec.missingRequired(profile, collect());
        boolean focused = false;
        for (String key : missing) {
            FieldView fv = views.get(key);
            if (fv == null) continue;
            fv.layout.setError(context.getString(R.string.field_required));
            if (!focused) {
                fv.edit.requestFocus();
                focused = true;
            }
        }
        return missing.isEmpty();
    }

    // ------------------------------------------------------------------ построение полей

    private void addField(LayoutInflater inflater, ViewGroup container, FieldDef f) {
        boolean choice = f.type == FieldType.CHOICE;
        TextInputLayout layout = (TextInputLayout) inflater.inflate(
                choice ? R.layout.item_order_field_choice : R.layout.item_order_field, container, false);
        EditText edit = layout.findViewById(choice ? R.id.order_field_choice : R.id.order_field_edit);
        layout.setHint(labelFor(f));

        FieldView fv = new FieldView(f, layout, edit);
        switch (f.type) {
            case NUMBER:
                edit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                edit.setMaxLines(1);
                clearErrorOnTyping(fv);
                break;
            case DATE:
                setupDate(fv);
                break;
            case CHOICE:
                setupChoice(fv);
                break;
            case TEXT:
            default:
                if (f.multiline) {
                    edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                    edit.setMinLines(3);
                    edit.setGravity(Gravity.TOP | Gravity.START);
                } else {
                    edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    edit.setMaxLines(1);
                }
                clearErrorOnTyping(fv);
                break;
        }
        container.addView(layout);
        views.put(f.key, fv);
    }

    private void setupDate(final FieldView fv) {
        fv.edit.setInputType(InputType.TYPE_NULL);
        fv.edit.setFocusable(false);
        fv.edit.setCursorVisible(false);
        fv.layout.setEndIconMode(TextInputLayout.END_ICON_CUSTOM);
        fv.layout.setEndIconDrawable(android.R.drawable.ic_menu_close_clear_cancel);
        fv.layout.setEndIconVisible(false);
        fv.layout.setEndIconOnClickListener(v -> setValue(fv, ""));
        fv.edit.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            try {
                if (!fv.value.isEmpty()) cal.setTimeInMillis(Long.parseLong(fv.value));
            } catch (NumberFormatException ignored) {
                // Некорректное сохранённое значение: календарь откроется на сегодня.
            }
            new DatePickerDialog(context, (picker, year, month, day) -> {
                Calendar chosen = Calendar.getInstance();
                chosen.clear();
                chosen.set(year, month, day);
                setValue(fv, String.valueOf(chosen.getTimeInMillis()));
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
        });
    }

    private void setupChoice(final FieldView fv) {
        fv.options = new ArrayList<>(fv.def.options);
        fv.choiceHasNone = !fv.def.required;
        List<String> labels = new ArrayList<>();
        if (fv.choiceHasNone) labels.add(context.getString(R.string.field_choice_none));
        for (FieldDef.Option o : fv.options) labels.add(o.label(lang));

        // Для необязательного поля сразу выделяем «Не выбрано» (индекс 0), чтобы в раскрытом меню
        // не дублировался этот пункт и показывались только реальные варианты; при выборе варианта
        // «Не выбрано» появится в списке, позволяя сбросить выбор. Для обязательного поля индекс -1.
        int initialIndex = fv.choiceHasNone ? 0 : -1;
        SeamlessDropdownView dropdown = (SeamlessDropdownView) fv.edit;
        fv.dropdownHelper = SeamlessDropdownHelper.bind(
                fv.layout,
                dropdown,
                labels,
                initialIndex,
                (index, label) -> {
                    int optIdx = fv.choiceHasNone ? index - 1 : index;
                    fv.value = (optIdx >= 0 && optIdx < fv.options.size())
                            ? fv.options.get(optIdx).id
                            : "";
                    fv.layout.setError(null);
                }
        );
    }

    private void clearErrorOnTyping(final FieldView fv) {
        fv.edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { fv.layout.setError(null); }
        });
    }

    private void setValue(FieldView fv, String value) {
        fv.value = value;
        fv.layout.setError(null);
        switch (fv.def.type) {
            case CHOICE:
                applyChoiceValue(fv, value);
                break;
            case DATE:
                fv.edit.setText(OrderFieldCodec.displayValue(fv.def, value, lang));
                fv.layout.setEndIconVisible(!value.isEmpty());
                break;
            default:
                fv.edit.setText(value);
                break;
        }
    }

    /** Применяет сохранённое значение (id варианта, пустую строку или устаревший текст) к цельному списку. */
    private void applyChoiceValue(FieldView fv, String value) {
        if (fv.dropdownHelper == null) return;
        if (value == null || value.isEmpty()) {
            fv.dropdownHelper.setSelectedIndex(fv.choiceHasNone ? 0 : -1);
            return;
        }
        int matchedOptionIndex = -1;
        for (int i = 0; i < fv.options.size(); i++) {
            if (fv.options.get(i).id.equals(value)) {
                matchedOptionIndex = i;
                break;
            }
        }
        if (matchedOptionIndex >= 0) {
            int listIndex = fv.choiceHasNone ? matchedOptionIndex + 1 : matchedOptionIndex;
            fv.dropdownHelper.setSelectedIndex(listIndex);
            return;
        }
        // Вариант был удалён из профиля либо хранится старый сырой текст: не теряем fv.value до явного выбора.
        fv.dropdownHelper.setSelectedIndex(-1);
        String displayed = OrderFieldCodec.displayValue(fv.def, value, lang);
        fv.dropdownHelper.getDropdownView().setText(displayed, false);
    }

    /** Подпись поля в форме: базовая подпись, а звёздочка ставится по флагу required. */
    private String labelFor(FieldDef f) {
        String text = baseLabel(context, f, lang);
        return f.required ? text + " *" : text;
    }

    /**
     * Подпись поля без звёздочки: заданная владельцем (на нужном языке, иначе на другом),
     * иначе ресурс пресета, иначе ключ поля. Используется и формой заказа, и редактором профиля.
     */
    public static String baseLabel(Context context, FieldDef f, String lang) {
        String text = FieldDef.stripRequiredMark(f.label(lang));
        if (text.isEmpty()) {
            if (f.builtin && f.labelResId != 0) {
                text = FieldDef.stripRequiredMark(context.getString(f.labelResId));
            } else {
                text = f.key;
            }
        }
        return text;
    }

    /** Язык интерфейса для подписей: "ru" или "en". */
    public static String detectLang(Context context) {
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        return "en".equals(locale.getLanguage()) ? "en" : "ru";
    }
}
