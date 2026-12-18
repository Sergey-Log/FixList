package com.fixlist.ui.settings;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.profile.BusinessProfile;
import com.fixlist.profile.BusinessTypes;
import com.fixlist.profile.FieldDef;
import com.fixlist.profile.FieldType;
import com.fixlist.profile.ProfileStore;
import com.fixlist.profile.ProfileValidation;
import com.fixlist.profile.Terms;
import com.fixlist.ui.orders.OrderFormBuilder;
import com.fixlist.utils.FirebaseProfileSync;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Редактор полей карточки заказа для выбранного типа бизнеса: скрыть поле, переименовать,
 * сделать обязательным, поменять порядок, добавить своё поле (текст, число, дата, выбор из списка).
 * Каждое изменение сразу сохраняется в профиль и уходит в облако, если вход выполнен.
 */
public class ProfileEditorActivity extends AppCompatActivity {

    private final FirebaseProfileSync profileSync = new FirebaseProfileSync();

    private SharedPreferences prefs;
    private BusinessProfile profile;
    private LinearLayout containerFields;
    private LinearLayout containerTerms;
    private TextView textPreset;
    private String lang;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!AccessManager.isOwner()) {
            Toast.makeText(this, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        setContentView(R.layout.activity_profile_editor);

        lang = OrderFormBuilder.detectLang(this);
        prefs = getSharedPreferences(ProfileStore.PREFS_NAME, MODE_PRIVATE);
        profile = ProfileStore.load(prefs);

        ImageButton btnClose = findViewById(R.id.btn_close);
        btnClose.setOnClickListener(v -> finish());

        textPreset = findViewById(R.id.text_profile_preset);
        containerFields = findViewById(R.id.container_fields);
        containerTerms = findViewById(R.id.container_terms);
        findViewById(R.id.btn_add_field).setOnClickListener(v -> showFieldDialog(null));
        findViewById(R.id.btn_reset_profile).setOnClickListener(v -> confirmReset());

        render();
    }

    // ------------------------------------------------------------------ список полей

    private void render() {
        textPreset.setText(getString(R.string.profile_editor_preset, presetLabel()));
        containerFields.removeAllViews();
        List<FieldDef> fields = profile.orderedFields();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < fields.size(); i++) {
            addRow(inflater, fields.get(i), i, fields.size());
        }
        renderTerms(inflater);
    }

    // ------------------------------------------------------------------ названия

    private void renderTerms(LayoutInflater inflater) {
        containerTerms.removeAllViews();
        for (final String key : Terms.keys()) {
            View row = inflater.inflate(R.layout.item_profile_term, containerTerms, false);
            ((TextView) row.findViewById(R.id.text_term_caption)).setText(termCaption(key));
            ((TextView) row.findViewById(R.id.text_term_value)).setText(Terms.resolve(this, profile, key, lang));
            row.findViewById(R.id.btn_term_edit).setOnClickListener(v -> showTermDialog(key));
            containerTerms.addView(row);
        }
    }

    private String termCaption(String key) {
        if (Terms.CLIENTS.equals(key)) return getString(R.string.profile_term_clients);
        if (Terms.RECEIVED_BY.equals(key)) return getString(R.string.profile_term_received_by);
        if (Terms.COMPLETED_BY.equals(key)) return getString(R.string.profile_term_completed_by);
        return getString(R.string.profile_term_orders);
    }

    /** Диалог названия. Оба поля пустые = вернуть стандартный текст приложения. */
    private void showTermDialog(final String key) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_profile_term, null);
        TextInputLayout layoutRu = view.findViewById(R.id.layout_term_ru);
        TextInputLayout layoutEn = view.findViewById(R.id.layout_term_en);
        final EditText editRu = view.findViewById(R.id.edit_term_ru);
        final EditText editEn = view.findViewById(R.id.edit_term_en);

        String[] raw = profile.getTermRaw(key);
        editRu.setText(raw[0]);
        editEn.setText(raw[1]);
        String hint = getString(R.string.profile_term_default_hint, getString(Terms.defaultResId(key)));
        layoutRu.setHelperText(hint);
        layoutEn.setHelperText(hint);

        new AlertDialog.Builder(this)
                .setTitle(termCaption(key))
                .setView(view)
                .setPositiveButton(R.string.action_save, (d, w) -> {
                    profile.setTerm(key, editRu.getText().toString(), editEn.getText().toString());
                    persist();
                    render();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void addRow(LayoutInflater inflater, final FieldDef f, final int index, int count) {
        View row = inflater.inflate(R.layout.item_profile_field, containerFields, false);

        ((TextView) row.findViewById(R.id.text_field_label)).setText(OrderFormBuilder.baseLabel(this, f, lang));
        ((TextView) row.findViewById(R.id.text_field_meta)).setText(
                typeName(f.type) + " • "
                        + getString(f.builtin ? R.string.profile_field_source_builtin : R.string.profile_field_source_custom));

        TextView up = row.findViewById(R.id.btn_field_up);
        TextView down = row.findViewById(R.id.btn_field_down);
        boolean canUp = index > 0;
        boolean canDown = index < count - 1;
        up.setEnabled(canUp);
        up.setAlpha(canUp ? 1f : 0.3f);
        down.setEnabled(canDown);
        down.setAlpha(canDown ? 1f : 0.3f);
        up.setOnClickListener(v -> {
            profile.moveUp(f.key);
            persist();
            render();
        });
        down.setOnClickListener(v -> {
            profile.moveDown(f.key);
            persist();
            render();
        });

        CheckBox visible = row.findViewById(R.id.check_field_visible);
        visible.setChecked(f.visible);
        visible.setOnCheckedChangeListener((button, checked) -> {
            f.visible = checked;
            persist();
        });

        CheckBox required = row.findViewById(R.id.check_field_required);
        required.setChecked(f.required);
        required.setOnCheckedChangeListener((button, checked) -> {
            f.required = checked;
            persist();
        });

        row.findViewById(R.id.btn_field_edit).setOnClickListener(v -> showFieldDialog(f));

        View delete = row.findViewById(R.id.btn_field_delete);
        if (f.builtin) {
            delete.setVisibility(View.GONE);   // поля набора нельзя удалить, только скрыть
        } else {
            delete.setOnClickListener(v -> confirmDelete(f));
        }

        containerFields.addView(row);
    }

    /** Сохраняет профиль локально и отправляет в облако (если вход не выполнен, облако пропускается). */
    private void persist() {
        ProfileStore.save(prefs, profile);
        profileSync.saveBusinessProfiles(prefs);
    }

    private String presetLabel() {
        String[] labels = getResources().getStringArray(R.array.business_type_labels);
        String[] keys = BusinessTypes.all();
        for (int i = 0; i < keys.length && i < labels.length; i++) {
            if (keys[i].equals(profile.presetKey)) return labels[i];
        }
        return profile.presetKey;
    }

    private String typeName(FieldType type) {
        switch (type) {
            case NUMBER: return getString(R.string.profile_type_number);
            case DATE:   return getString(R.string.profile_type_date);
            case CHOICE: return getString(R.string.profile_type_choice);
            case TEXT:
            default:     return getString(R.string.profile_type_text);
        }
    }

    // ------------------------------------------------------------------ подтверждения

    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.profile_reset_title)
                .setMessage(R.string.profile_reset_message)
                .setPositiveButton(R.string.profile_reset, (d, w) -> {
                    profile = BusinessProfile.defaultFor(profile.presetKey);
                    persist();
                    render();
                    Toast.makeText(this, R.string.profile_reset_done, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void confirmDelete(final FieldDef f) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.profile_delete_field_title)
                .setMessage(getString(R.string.profile_delete_field_message, OrderFormBuilder.baseLabel(this, f, lang)))
                .setPositiveButton(R.string.action_delete, (d, w) -> {
                    profile.removeCustomField(f.key);
                    persist();
                    render();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ диалог поля

    /**
     * Диалог создания (existing == null) и правки поля. Поле набора: только названия, пустое
     * название возвращает стандартное. Своё поле: названия, многострочность, варианты списка;
     * тип выбирается при создании и потом не меняется, иначе сохранённые значения потеряют смысл.
     */
    private void showFieldDialog(@Nullable final FieldDef existing) {
        final boolean isNew = existing == null;
        final boolean isBuiltin = existing != null && existing.builtin;

        View view = LayoutInflater.from(this).inflate(R.layout.dialog_profile_field, null);
        final TextInputLayout layoutRu = view.findViewById(R.id.layout_label_ru);
        final TextInputLayout layoutEn = view.findViewById(R.id.layout_label_en);
        final EditText editRu = view.findViewById(R.id.edit_label_ru);
        final EditText editEn = view.findViewById(R.id.edit_label_en);
        final View blockType = view.findViewById(R.id.block_field_type);
        final AutoCompleteTextView dropType = view.findViewById(R.id.spinner_field_type);
        final View textTypeLocked = view.findViewById(R.id.text_type_locked);
        final CheckBox checkMultiline = view.findViewById(R.id.check_field_multiline);
        final View blockOptions = view.findViewById(R.id.container_options_block);
        final LinearLayout containerOptions = view.findViewById(R.id.container_options);

        if (existing != null) {
            editRu.setText(existing.labelRu);
            editEn.setText(existing.labelEn);
            checkMultiline.setChecked(existing.multiline);
            if (isBuiltin && existing.labelResId != 0) {
                String hint = getString(R.string.profile_label_default_hint,
                        FieldDef.stripRequiredMark(getString(existing.labelResId)));
                layoutRu.setHelperText(hint);
                layoutEn.setHelperText(hint);
            }
        }

        final FieldType[] types = FieldType.values();
        final FieldType[] selected = { existing != null ? existing.type : FieldType.TEXT };

        final Runnable refresh = () -> {
            checkMultiline.setVisibility(!isBuiltin && selected[0] == FieldType.TEXT ? View.VISIBLE : View.GONE);
            blockOptions.setVisibility(!isBuiltin && selected[0] == FieldType.CHOICE ? View.VISIBLE : View.GONE);
        };

        if (isBuiltin) {
            blockType.setVisibility(View.GONE);
        } else {
            String[] names = new String[types.length];
            for (int i = 0; i < types.length; i++) names[i] = typeName(types[i]);
            dropType.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, names));
            dropType.setText(typeName(selected[0]), false);
            dropType.setOnItemClickListener((parent, v, position, id) -> {
                selected[0] = types[position];
                refresh.run();
            });
            if (!isNew) {
                dropType.setEnabled(false);
                textTypeLocked.setVisibility(View.VISIBLE);
            }
        }

        if (existing != null && existing.type == FieldType.CHOICE) {
            for (FieldDef.Option o : existing.options) addOptionRow(containerOptions, o.id, o.ru, o.en);
        } else if (isNew) {
            addOptionRow(containerOptions, null, "", "");
        }
        view.findViewById(R.id.btn_add_option).setOnClickListener(v -> addOptionRow(containerOptions, null, "", ""));
        refresh.run();

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(isNew ? R.string.profile_new_field_title : R.string.profile_edit_field_title)
                .setView(view)
                .setPositiveButton(R.string.action_save, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();
        dialog.show();

        // Кнопка «Сохранить» переопределена, чтобы при ошибке диалог не закрывался.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String ru = editRu.getText().toString().trim();
            String en = editEn.getText().toString().trim();
            FieldType type = isBuiltin ? existing.type : selected[0];
            List<FieldDef.Option> options = isBuiltin ? new ArrayList<FieldDef.Option>() : collectOptions(containerOptions);

            if (!isBuiltin) {
                ProfileValidation.Problem problem = ProfileValidation.checkCustomField(ru, en, type, options);
                if (problem == ProfileValidation.Problem.LABEL_EMPTY) {
                    layoutRu.setError(getString(R.string.profile_error_label_empty));
                    return;
                }
                if (problem == ProfileValidation.Problem.NO_OPTIONS) {
                    Toast.makeText(this, R.string.profile_error_no_options, Toast.LENGTH_SHORT).show();
                    return;
                }
            }

            FieldDef target;
            if (isNew) {
                target = profile.addCustomField(type, ru, en);
            } else {
                target = existing;
                target.labelRu = ru;
                target.labelEn = en;
            }
            if (!isBuiltin) {
                target.multiline = type == FieldType.TEXT && checkMultiline.isChecked();
                if (type == FieldType.CHOICE) {
                    target.options.clear();
                    target.options.addAll(options);
                }
            }
            persist();
            render();
            dialog.dismiss();
        });
    }

    /** Строка варианта списка. Идентификатор существующего варианта хранится в tag, у нового null. */
    private void addOptionRow(final LinearLayout container, @Nullable String id, String ru, String en) {
        final View row = LayoutInflater.from(this).inflate(R.layout.item_profile_option, container, false);
        row.setTag(id);
        ((EditText) row.findViewById(R.id.edit_option_ru)).setText(ru);
        ((EditText) row.findViewById(R.id.edit_option_en)).setText(en);
        row.findViewById(R.id.btn_option_delete).setOnClickListener(v -> container.removeView(row));
        container.addView(row);
    }

    /** Варианты из строк диалога; полностью пустые строки пропускаются, идентификаторы сохраняются. */
    private List<FieldDef.Option> collectOptions(LinearLayout container) {
        List<FieldDef.Option> result = new ArrayList<>();
        for (int i = 0; i < container.getChildCount(); i++) {
            View row = container.getChildAt(i);
            String ru = ((EditText) row.findViewById(R.id.edit_option_ru)).getText().toString().trim();
            String en = ((EditText) row.findViewById(R.id.edit_option_en)).getText().toString().trim();
            if (ru.isEmpty() && en.isEmpty()) continue;
            Object tag = row.getTag();
            String id = tag instanceof String && FieldDef.isValidOptionId((String) tag) ? (String) tag : FieldDef.newOptionId();
            result.add(new FieldDef.Option(id, ru, en));
        }
        return result;
    }
}
