package com.fixlist.ui.settings;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.profile.BusinessProfile;
import com.fixlist.profile.BusinessTypes;
import com.fixlist.profile.FieldDef;
import com.fixlist.profile.FieldType;
import com.fixlist.profile.OrderStatuses;
import com.fixlist.profile.ProfileStore;
import com.fixlist.profile.ProfileValidation;
import com.fixlist.profile.StatusDef;
import com.fixlist.profile.Terms;
import com.fixlist.ui.common.SeamlessDropdownHelper;
import com.fixlist.ui.common.SeamlessDropdownView;
import com.fixlist.ui.orders.OrderFormBuilder;
import com.fixlist.utils.FirebaseProfileSync;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Конструктор профиля бизнеса: поддерживает создание нового кастомного профиля с нуля
 * ({@link #EXTRA_CREATE_NEW}) и редактирование существующего кастомного или встроенного профиля
 * ({@link #EXTRA_PROFILE_ID}).
 * <p>
 * Позволяет настраивать название, иконку-эмодзи, использование склада и запчастей,
 * поля карточки заказа и 5 настраиваемых терминов (вкладки и роли).
 */
public class ProfileEditorActivity extends AppCompatActivity {

    /** Открыть конструктор в режиме создания нового кастомного профиля с нуля. */
    public static final String EXTRA_CREATE_NEW = "extra_create_new";
    /** Идентификатор редактируемого профиля (встроенный пресет или {@code c_...}). */
    public static final String EXTRA_PROFILE_ID = "extra_profile_id";

    /** Набор эмодзи-иконок профиля (пустая строка = без иконки). */
    private static final String[] EMOJI_CHOICES = {
            "", "🔧", "🚗", "✂️", "📸", "🧹", "🚲", "💼", "🏠"
    };

    private final FirebaseProfileSync profileSync = new FirebaseProfileSync();

    private SharedPreferences prefs;
    private BusinessProfile profile;
    private boolean createNew;
    private boolean statusesExpanded = false;
    private boolean termsExpanded = false;
    private boolean bindingMeta = false;
    private String lang;

    private NestedScrollView scrollView;
    private TextView textPreset;
    private TextView textEditorHint;
    private View blockCustomName;
    private TextInputLayout layoutNameRu;
    private EditText editNameRu;
    private EditText editNameEn;
    private LinearLayout containerEmojiPicker;
    private SwitchMaterial switchUseStock;
    private TextView textFieldsEmpty;
    private LinearLayout containerFields;
    private TextView textStatusesSummary;
    private ImageView imgStatusesChevron;
    private View bodyStatusesCollapsible;
    private LinearLayout containerStatuses;
    private TextView textTermsSummary;
    private ImageView imgTermsChevron;
    private View bodyTermsCollapsible;
    private LinearLayout containerTerms;
    private View btnCreateProfile;
    private View btnResetProfile;
    private View btnDeleteProfile;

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

        createNew = getIntent().getBooleanExtra(EXTRA_CREATE_NEW, false);
        if (createNew) {
            profile = BusinessProfile.createCustom("", "", "", true);
        } else {
            String requestedId = getIntent().getStringExtra(EXTRA_PROFILE_ID);
            String targetId = BusinessTypes.isValidId(requestedId)
                    ? requestedId
                    : ProfileStore.getBusinessType(prefs);
            profile = ProfileStore.load(prefs, targetId);
        }

        Toolbar toolbar = findViewById(R.id.toolbar_profile_editor);
        if (createNew && toolbar != null) {
            toolbar.setTitle(R.string.profile_editor_new_title);
        }

        ImageButton btnClose = findViewById(R.id.btn_close);
        btnClose.setOnClickListener(v -> finish());

        scrollView = findViewById(R.id.scroll_profile_editor);
        textPreset = findViewById(R.id.text_profile_preset);
        textEditorHint = findViewById(R.id.text_profile_editor_hint);
        blockCustomName = findViewById(R.id.block_custom_name);
        layoutNameRu = findViewById(R.id.layout_profile_name_ru);
        editNameRu = findViewById(R.id.edit_profile_name_ru);
        editNameEn = findViewById(R.id.edit_profile_name_en);
        containerEmojiPicker = findViewById(R.id.container_emoji_picker);
        switchUseStock = findViewById(R.id.switch_use_stock);
        textFieldsEmpty = findViewById(R.id.text_fields_empty);
        containerFields = findViewById(R.id.container_fields);
        textStatusesSummary = findViewById(R.id.text_statuses_summary);
        imgStatusesChevron = findViewById(R.id.img_statuses_chevron);
        bodyStatusesCollapsible = findViewById(R.id.body_statuses_collapsible);
        containerStatuses = findViewById(R.id.container_statuses);
        textTermsSummary = findViewById(R.id.text_terms_summary);
        imgTermsChevron = findViewById(R.id.img_terms_chevron);
        bodyTermsCollapsible = findViewById(R.id.body_terms_collapsible);
        containerTerms = findViewById(R.id.container_terms);
        btnCreateProfile = findViewById(R.id.btn_create_profile);
        btnResetProfile = findViewById(R.id.btn_reset_profile);
        btnDeleteProfile = findViewById(R.id.btn_delete_profile);

        setupMetaControls();
        setupStatusesCollapse();
        setupTermsCollapse();

        findViewById(R.id.btn_add_field).setOnClickListener(v -> showFieldDialog(null));
        btnCreateProfile.setOnClickListener(v -> saveNewProfile());
        btnResetProfile.setOnClickListener(v -> confirmReset());
        btnDeleteProfile.setOnClickListener(v -> confirmDeleteProfile());

        render();
    }

    // ------------------------------------------------------------------ секция «Основное»

    private void setupMetaControls() {
        blockCustomName.setVisibility(profile.custom ? View.VISIBLE : View.GONE);

        bindingMeta = true;
        editNameRu.setText(profile.nameRu);
        editNameEn.setText(profile.nameEn);
        switchUseStock.setChecked(profile.useStock);
        bindingMeta = false;

        editNameRu.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (bindingMeta) return;
                String trimmed = s != null ? s.toString().trim() : "";
                if (!trimmed.isEmpty()) {
                    layoutNameRu.setError(null);
                    profile.nameRu = trimmed;
                    updateHeaderBanner();
                    if (!createNew) persist();
                } else {
                    profile.nameRu = "";
                    updateHeaderBanner();
                }
            }
        });

        editNameEn.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (bindingMeta) return;
                profile.nameEn = s != null ? s.toString().trim() : "";
                updateHeaderBanner();
                if (!createNew && !profile.nameRu.isEmpty()) persist();
            }
        });

        switchUseStock.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingMeta) return;
            profile.useStock = isChecked;
            updateTermsSummary();
            if (!createNew) persist();
        });
    }

    private void renderEmojiPicker() {
        containerEmojiPicker.removeAllViews();
        String current = profile.emoji != null ? profile.emoji.trim() : "";
        int orange = ContextCompat.getColor(this, R.color.orange);
        int outline = resolveThemeColor(
                com.google.android.material.R.attr.colorOutline,
                ContextCompat.getColor(this, R.color.on_surface_variant));
        int onSurface = resolveThemeColor(
                com.google.android.material.R.attr.colorOnSurface,
                ContextCompat.getColor(this, R.color.on_surface));

        for (final String emoji : EMOJI_CHOICES) {
            boolean selected = emoji.equals(current);
            TextView chip = new TextView(this);
            chip.setText(emoji.isEmpty() ? getString(R.string.profile_emoji_none) : emoji);
            chip.setTextSize(emoji.isEmpty() ? 13f : 18f);
            chip.setTextColor(selected ? orange : onSurface);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dpToPx(40));
            int padH = dpToPx(emoji.isEmpty() ? 12 : 14);
            chip.setPadding(padH, dpToPx(6), padH, dpToPx(6));

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dpToPx(10));
            bg.setColor(selected ? 0x1AFF6F00 : Color.TRANSPARENT);
            bg.setStroke(dpToPx(selected ? 2 : 1), selected ? orange : outline);
            chip.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dpToPx(8));
            chip.setLayoutParams(lp);

            chip.setOnClickListener(v -> {
                profile.emoji = emoji;
                renderEmojiPicker();
                updateHeaderBanner();
                if (!createNew) persist();
            });
            containerEmojiPicker.addView(chip);
        }
    }

    private void setupStatusesCollapse() {
        findViewById(R.id.header_statuses_toggle).setOnClickListener(v -> {
            statusesExpanded = !statusesExpanded;
            bodyStatusesCollapsible.setVisibility(statusesExpanded ? View.VISIBLE : View.GONE);
            imgStatusesChevron.animate().rotation(statusesExpanded ? 180f : 0f).setDuration(200).start();
        });
    }

    private void setupTermsCollapse() {
        findViewById(R.id.header_terms_toggle).setOnClickListener(v -> {
            termsExpanded = !termsExpanded;
            bodyTermsCollapsible.setVisibility(termsExpanded ? View.VISIBLE : View.GONE);
            imgTermsChevron.animate().rotation(termsExpanded ? 180f : 0f).setDuration(200).start();
        });
    }

    // ------------------------------------------------------------------ отрисовка

    private void render() {
        updateHeaderBanner();
        renderEmojiPicker();

        // Поля карточки заказа
        containerFields.removeAllViews();
        List<FieldDef> fields = profile.orderedFields();
        textFieldsEmpty.setVisibility(fields.isEmpty() ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < fields.size(); i++) {
            addRow(inflater, fields.get(i), i, fields.size());
        }

        // Статусы заказов (все 5) и сводка в свёрнутой шапке
        renderStatuses(inflater);
        updateStatusesSummary();

        // Термины (все 5) и сводка в свёрнутой шапке
        renderTerms(inflater);
        updateTermsSummary();

        // Нижние кнопки зависят от режима
        btnCreateProfile.setVisibility(createNew ? View.VISIBLE : View.GONE);
        btnResetProfile.setVisibility(!createNew && !profile.custom ? View.VISIBLE : View.GONE);
        btnDeleteProfile.setVisibility(!createNew && profile.custom ? View.VISIBLE : View.GONE);
    }

    private void updateHeaderBanner() {
        if (createNew) {
            String typed = profile.displayName(lang);
            if (typed.isEmpty()) {
                textPreset.setText(R.string.profile_editor_new_header);
            } else {
                String prefix = profile.emoji != null && !profile.emoji.isEmpty() ? profile.emoji + "  " : "";
                textPreset.setText(prefix + typed);
            }
            textEditorHint.setText(R.string.profile_editor_new_hint);
        } else {
            String name = profile.displayName(lang);
            if (name.isEmpty()) name = getString(R.string.profiles_unnamed);
            String prefix = profile.emoji != null && !profile.emoji.isEmpty() ? profile.emoji + "  " : "";
            textPreset.setText(prefix + name);
            textEditorHint.setText(R.string.profile_editor_hint);
        }
    }

    private void updateStatusesSummary() {
        List<StatusDef> enabled = profile.enabledStatuses();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < enabled.size(); i++) {
            if (i > 0) sb.append(" • ");
            sb.append(OrderStatuses.resolveLabel(this, profile, enabled.get(i).code, lang));
        }
        textStatusesSummary.setText(sb.toString());
    }

    private void updateTermsSummary() {
        String orders = Terms.resolve(this, profile, Terms.ORDERS, lang);
        String stock = Terms.resolve(this, profile, Terms.STOCK, lang);
        String clients = Terms.resolve(this, profile, Terms.CLIENTS, lang);
        if (profile.useStock) {
            textTermsSummary.setText(orders + " • " + stock + " • " + clients);
        } else {
            textTermsSummary.setText(orders + " • " + clients);
        }
    }

    // ------------------------------------------------------------------ статусы заказов (все 5)

    private void renderStatuses(LayoutInflater inflater) {
        containerStatuses.removeAllViews();
        for (final StatusDef s : profile.statuses()) {
            View row = inflater.inflate(R.layout.item_profile_status, containerStatuses, false);

            View colorDot = row.findViewById(R.id.view_status_color);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(OrderStatuses.resolveColor(this, profile, s.code));
            colorDot.setBackground(dotBg);
            colorDot.setAlpha(s.enabled ? 1f : 0.35f);

            TextView textRole = row.findViewById(R.id.text_status_role);
            TextView textName = row.findViewById(R.id.text_status_name);
            String roleText = statusRoleCaption(s.code);
            if (!s.enabled) {
                roleText = roleText + " • " + getString(R.string.profile_status_disabled_badge);
            }
            textRole.setText(roleText);
            textName.setText(OrderStatuses.resolveLabel(this, profile, s.code, lang));
            textName.setAlpha(s.enabled ? 1f : 0.45f);

            SwitchMaterial switchEnabled = row.findViewById(R.id.switch_status_enabled);
            if (s.isToggleable()) {
                switchEnabled.setVisibility(View.VISIBLE);
                switchEnabled.setChecked(s.enabled);
                switchEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
                    profile.setStatus(s.code, s.nameRu, s.nameEn, s.colorKey, isChecked);
                    if (!createNew) persist();
                    renderStatuses(LayoutInflater.from(this));
                    updateStatusesSummary();
                });
            } else {
                switchEnabled.setVisibility(View.GONE);
            }

            View.OnClickListener open = v -> showStatusDialog(s);
            row.setOnClickListener(open);
            row.findViewById(R.id.btn_status_edit).setOnClickListener(open);
            containerStatuses.addView(row);
        }
    }

    private String statusRoleCaption(int code) {
        switch (code) {
            case OrderStatuses.CODE_IN_PROGRESS: return getString(R.string.profile_status_role_in_progress);
            case OrderStatuses.CODE_WAITING:     return getString(R.string.profile_status_role_waiting);
            case OrderStatuses.CODE_READY:       return getString(R.string.profile_status_role_ready);
            case OrderStatuses.CODE_ISSUED:      return getString(R.string.profile_status_role_issued);
            case OrderStatuses.CODE_NEW:
            default:                             return getString(R.string.profile_status_role_new);
        }
    }

    /** Диалог настройки названия и цвета статуса (крестик 48dp сверху, «Сбросить» и «Сохранить» внутри разметки). */
    private void showStatusDialog(final StatusDef status) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_profile_status, null);
        TextView textTitle = view.findViewById(R.id.text_dialog_status_title);
        ImageButton btnClose = view.findViewById(R.id.btn_dialog_status_close);
        TextInputLayout layoutRu = view.findViewById(R.id.layout_status_ru);
        TextInputLayout layoutEn = view.findViewById(R.id.layout_status_en);
        final EditText editRu = view.findViewById(R.id.edit_status_ru);
        final EditText editEn = view.findViewById(R.id.edit_status_en);
        final LinearLayout containerColors = view.findViewById(R.id.container_status_colors);
        View btnReset = view.findViewById(R.id.btn_dialog_status_reset);
        View btnSave = view.findViewById(R.id.btn_dialog_status_save);

        String defaultName = getString(OrderStatuses.defaultNameResId(status.code));
        textTitle.setText(defaultName);
        editRu.setText(status.nameRu);
        editEn.setText(status.nameEn);
        String hint = getString(R.string.profile_term_default_hint, defaultName);
        layoutRu.setHelperText(hint);
        layoutEn.setHelperText(hint);

        final String[] selectedColor = { OrderStatuses.normalizeColorKey(status.colorKey, status.code) };
        final Runnable[] renderPalette = new Runnable[1];
        renderPalette[0] = () -> {
            containerColors.removeAllViews();
            int onSurface = resolveThemeColor(
                    com.google.android.material.R.attr.colorOnSurface,
                    ContextCompat.getColor(this, R.color.on_surface));
            int badgeTextColor = ContextCompat.getColor(this, R.color.white);
            int size = dpToPx(36);
            int marginEnd = dpToPx(10);

            for (final String colorKey : OrderStatuses.colorKeys()) {
                boolean selected = colorKey.equals(selectedColor[0]);
                TextView circle = new TextView(this);
                circle.setGravity(Gravity.CENTER);
                circle.setText(selected ? "✓" : "");
                circle.setTextSize(16f);
                circle.setTextColor(badgeTextColor);

                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(OrderStatuses.resolveColorByKey(this, colorKey, status.code));
                if (selected) {
                    bg.setStroke(dpToPx(2), onSurface);
                }
                circle.setBackground(bg);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
                lp.setMarginEnd(marginEnd);
                circle.setLayoutParams(lp);
                circle.setOnClickListener(v -> {
                    selectedColor[0] = colorKey;
                    renderPalette[0].run();
                });
                containerColors.addView(circle);
            }
        };
        renderPalette[0].run();

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnReset.setOnClickListener(v -> {
            profile.setStatus(status.code, "", "", OrderStatuses.defaultColorKey(status.code), status.enabled);
            if (!createNew) persist();
            render();
            dialog.dismiss();
        });
        btnSave.setOnClickListener(v -> {
            profile.setStatus(status.code, editRu.getText().toString(), editEn.getText().toString(),
                    selectedColor[0], status.enabled);
            if (!createNew) persist();
            render();
            dialog.dismiss();
        });

        dialog.show();
    }

    // ------------------------------------------------------------------ термины (все 5)

    private void renderTerms(LayoutInflater inflater) {
        containerTerms.removeAllViews();
        for (final String key : Terms.keys()) {
            View row = inflater.inflate(R.layout.item_profile_term, containerTerms, false);
            ((TextView) row.findViewById(R.id.text_term_caption)).setText(termCaption(key));
            ((TextView) row.findViewById(R.id.text_term_value)).setText(Terms.resolve(this, profile, key, lang));
            View.OnClickListener open = v -> showTermDialog(key);
            row.setOnClickListener(open);
            row.findViewById(R.id.btn_term_edit).setOnClickListener(open);
            containerTerms.addView(row);
        }
    }

    private String termCaption(String key) {
        if (Terms.STOCK.equals(key)) return getString(R.string.profile_term_stock);
        if (Terms.CLIENTS.equals(key)) return getString(R.string.profile_term_clients);
        if (Terms.RECEIVED_BY.equals(key)) return getString(R.string.profile_term_received_by);
        if (Terms.COMPLETED_BY.equals(key)) return getString(R.string.profile_term_completed_by);
        return getString(R.string.profile_term_orders);
    }

    /** Диалог изменения термина (крестик 48dp сверху, «Сбросить» и «Сохранить» внутри разметки). */
    private void showTermDialog(final String key) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_profile_term, null);
        TextView textTitle = view.findViewById(R.id.text_dialog_term_title);
        ImageButton btnClose = view.findViewById(R.id.btn_dialog_term_close);
        TextInputLayout layoutRu = view.findViewById(R.id.layout_term_ru);
        TextInputLayout layoutEn = view.findViewById(R.id.layout_term_en);
        final EditText editRu = view.findViewById(R.id.edit_term_ru);
        final EditText editEn = view.findViewById(R.id.edit_term_en);
        View btnReset = view.findViewById(R.id.btn_dialog_term_reset);
        View btnSave = view.findViewById(R.id.btn_dialog_term_save);

        textTitle.setText(termCaption(key));
        String[] raw = profile.getTermRaw(key);
        editRu.setText(raw[0]);
        editEn.setText(raw[1]);
        String hint = getString(R.string.profile_term_default_hint, getString(Terms.defaultResId(key)));
        layoutRu.setHelperText(hint);
        layoutEn.setHelperText(hint);

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnReset.setOnClickListener(v -> {
            profile.setTerm(key, "", "");
            if (!createNew) persist();
            render();
            dialog.dismiss();
        });
        btnSave.setOnClickListener(v -> {
            profile.setTerm(key, editRu.getText().toString(), editEn.getText().toString());
            if (!createNew) persist();
            render();
            dialog.dismiss();
        });

        dialog.show();
    }

    // ------------------------------------------------------------------ список полей

    private void addRow(LayoutInflater inflater, final FieldDef f, final int index, int count) {
        View row = inflater.inflate(R.layout.item_profile_field, containerFields, false);

        ((TextView) row.findViewById(R.id.text_field_label)).setText(OrderFormBuilder.baseLabel(this, f, lang));
        boolean isBuiltinField = !profile.custom && f.builtin;
        ((TextView) row.findViewById(R.id.text_field_meta)).setText(
                typeName(f.type) + " • "
                        + getString(isBuiltinField ? R.string.profile_field_source_builtin : R.string.profile_field_source_custom));

        View up = row.findViewById(R.id.btn_field_up);
        View down = row.findViewById(R.id.btn_field_down);
        boolean canUp = index > 0;
        boolean canDown = index < count - 1;
        up.setEnabled(canUp);
        up.setAlpha(canUp ? 1f : 0.3f);
        down.setEnabled(canDown);
        down.setAlpha(canDown ? 1f : 0.3f);
        up.setOnClickListener(v -> {
            profile.moveUp(f.key);
            if (!createNew) persist();
            render();
        });
        down.setOnClickListener(v -> {
            profile.moveDown(f.key);
            if (!createNew) persist();
            render();
        });

        CheckBox visible = row.findViewById(R.id.check_field_visible);
        visible.setChecked(f.visible);
        visible.setOnCheckedChangeListener((button, checked) -> {
            f.visible = checked;
            if (!createNew) persist();
        });

        CheckBox required = row.findViewById(R.id.check_field_required);
        required.setChecked(f.required);
        required.setOnCheckedChangeListener((button, checked) -> {
            f.required = checked;
            if (!createNew) persist();
        });

        row.findViewById(R.id.btn_field_edit).setOnClickListener(v -> showFieldDialog(f));

        View delete = row.findViewById(R.id.btn_field_delete);
        if (isBuiltinField) {
            delete.setVisibility(View.GONE); // поля встроенного пресета нельзя удалить, только скрыть
        } else {
            delete.setVisibility(View.VISIBLE);
            delete.setOnClickListener(v -> confirmDeleteField(f, null));
        }

        containerFields.addView(row);
    }

    // ------------------------------------------------------------------ сохранение и действия

    /** Сохраняет новый кастомный профиль (режим EXTRA_CREATE_NEW), активирует его и возвращает RESULT_OK. */
    private void saveNewProfile() {
        String nameRu = editNameRu.getText() != null ? editNameRu.getText().toString().trim() : "";
        String nameEn = editNameEn.getText() != null ? editNameEn.getText().toString().trim() : "";
        if (nameRu.isEmpty() && nameEn.isEmpty()) {
            layoutNameRu.setError(getString(R.string.profile_error_name_empty));
            if (scrollView != null) scrollView.smoothScrollTo(0, 0);
            editNameRu.requestFocus();
            return;
        }
        profile.nameRu = !nameRu.isEmpty() ? nameRu : nameEn;
        profile.nameEn = nameEn;
        profile.useStock = switchUseStock.isChecked();

        ProfileStore.save(prefs, profile);
        ProfileStore.setBusinessType(prefs, profile.presetKey);
        syncActiveAndProfiles();

        Toast.makeText(this, R.string.profile_created, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    /** Сохраняет профиль локально и отправляет в облако (если вход не выполнен, облако пропускается). */
    private void persist() {
        ProfileStore.save(prefs, profile);
        profileSync.saveBusinessProfiles(prefs);
    }

    private void syncActiveAndProfiles() {
        String biz = ProfileStore.getBusinessType(prefs);
        int theme = prefs.getInt("theme_mode", 2);
        int langIdx = prefs.getInt("language", 0);
        profileSync.saveProfile(biz, theme, langIdx);
        profileSync.saveBusinessProfiles(prefs);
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
                    bindingMeta = true;
                    switchUseStock.setChecked(profile.useStock);
                    bindingMeta = false;
                    persist();
                    render();
                    Toast.makeText(this, R.string.profile_reset_done, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void confirmDeleteProfile() {
        String title = profile.displayName(lang);
        if (title.isEmpty()) title = getString(R.string.profiles_unnamed);
        new AlertDialog.Builder(this)
                .setTitle(R.string.profiles_delete_title)
                .setMessage(getString(R.string.profiles_delete_message, title))
                .setPositiveButton(R.string.action_delete, (d, w) -> {
                    if (ProfileStore.deleteCustom(prefs, profile.presetKey)) {
                        syncActiveAndProfiles();
                        Toast.makeText(this, R.string.profiles_deleted, Toast.LENGTH_SHORT).show();
                        setResult(RESULT_OK);
                        finish();
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void confirmDeleteField(final FieldDef f, @Nullable final Runnable afterDeleted) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.profile_delete_field_title)
                .setMessage(getString(R.string.profile_delete_field_message, OrderFormBuilder.baseLabel(this, f, lang)))
                .setPositiveButton(R.string.action_delete, (d, w) -> {
                    profile.removeField(f.key);
                    if (!createNew) persist();
                    render();
                    if (afterDeleted != null) afterDeleted.run();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ диалог поля

    /**
     * Диалог создания (existing == null) и правки поля по новым UX-принципам:
     * крестик 48dp справа сверху, выбор типа через SeamlessDropdownView + SeamlessDropdownHelper,
     * явная строка ошибки и нижние кнопки «Удалить» / «Сохранить» внутри разметки (без setOnShowListener).
     */
    private void showFieldDialog(@Nullable final FieldDef existing) {
        final boolean isNew = existing == null;
        final boolean isBuiltin = existing != null && !profile.custom && existing.builtin;

        View view = LayoutInflater.from(this).inflate(R.layout.dialog_profile_field, null);
        TextView textTitle = view.findViewById(R.id.text_dialog_field_title);
        ImageButton btnClose = view.findViewById(R.id.btn_dialog_field_close);
        final TextInputLayout layoutRu = view.findViewById(R.id.layout_label_ru);
        final TextInputLayout layoutEn = view.findViewById(R.id.layout_label_en);
        final EditText editRu = view.findViewById(R.id.edit_label_ru);
        final EditText editEn = view.findViewById(R.id.edit_label_en);
        final View blockType = view.findViewById(R.id.block_field_type);
        final TextInputLayout layoutFieldType = view.findViewById(R.id.layout_field_type);
        final SeamlessDropdownView dropType = view.findViewById(R.id.spinner_field_type);
        final View textTypeLocked = view.findViewById(R.id.text_type_locked);
        final CheckBox checkMultiline = view.findViewById(R.id.check_field_multiline);
        final View blockOptions = view.findViewById(R.id.container_options_block);
        final LinearLayout containerOptions = view.findViewById(R.id.container_options);
        final TextView textError = view.findViewById(R.id.text_field_dialog_error);
        final View btnDelete = view.findViewById(R.id.btn_dialog_field_delete);
        final View btnSave = view.findViewById(R.id.btn_dialog_field_save);

        textTitle.setText(isNew ? R.string.profile_new_field_title : R.string.profile_edit_field_title);
        layoutRu.setHint(getString(isBuiltin
                ? R.string.profile_field_name_main_optional
                : R.string.profile_field_name_main));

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

        // Очищаем явную ошибку при редактировании названия
        editRu.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                layoutRu.setError(null);
                textError.setVisibility(View.GONE);
            }
        });

        final FieldType[] types = FieldType.values();
        final FieldType[] selected = { existing != null ? existing.type : FieldType.TEXT };
        int initialTypeIndex = 0;
        for (int i = 0; i < types.length; i++) {
            if (types[i] == selected[0]) {
                initialTypeIndex = i;
                break;
            }
        }

        final Runnable refresh = () -> {
            checkMultiline.setVisibility(!isBuiltin && selected[0] == FieldType.TEXT ? View.VISIBLE : View.GONE);
            blockOptions.setVisibility(!isBuiltin && selected[0] == FieldType.CHOICE ? View.VISIBLE : View.GONE);
        };

        if (isBuiltin) {
            blockType.setVisibility(View.GONE);
        } else {
            String[] names = new String[types.length];
            for (int i = 0; i < types.length; i++) names[i] = typeName(types[i]);
            SeamlessDropdownHelper.bind(layoutFieldType, dropType, names, initialTypeIndex,
                    (index, label) -> {
                        selected[0] = types[index];
                        textError.setVisibility(View.GONE);
                        refresh.run();
                    });
            if (!isNew) {
                layoutFieldType.setEnabled(false);
                dropType.setEnabled(false);
                textTypeLocked.setVisibility(View.VISIBLE);
            }
        }

        if (existing != null && existing.type == FieldType.CHOICE) {
            for (FieldDef.Option o : existing.options) addOptionRow(containerOptions, o.id, o.ru, o.en);
        } else if (isNew) {
            addOptionRow(containerOptions, null, "", "");
        }
        view.findViewById(R.id.btn_add_option).setOnClickListener(v -> {
            textError.setVisibility(View.GONE);
            addOptionRow(containerOptions, null, "", "");
        });
        refresh.run();

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .create();

        btnClose.setOnClickListener(v -> dialog.dismiss());

        if (!isNew && !isBuiltin) {
            btnDelete.setVisibility(View.VISIBLE);
            btnDelete.setOnClickListener(v -> confirmDeleteField(existing, dialog::dismiss));
        }

        btnSave.setOnClickListener(v -> {
            layoutRu.setError(null);
            textError.setVisibility(View.GONE);

            String ru = editRu.getText().toString().trim();
            String en = editEn.getText().toString().trim();
            FieldType type = isBuiltin ? existing.type : selected[0];
            List<FieldDef.Option> options = isBuiltin
                    ? new ArrayList<FieldDef.Option>()
                    : collectOptions(containerOptions);

            if (!isBuiltin) {
                ProfileValidation.Problem problem = ProfileValidation.checkCustomField(ru, en, type, options);
                if (problem == ProfileValidation.Problem.LABEL_EMPTY) {
                    String err = getString(R.string.profile_error_label_empty);
                    layoutRu.setError(err);
                    textError.setText(err);
                    textError.setVisibility(View.VISIBLE);
                    return;
                }
                if (problem == ProfileValidation.Problem.NO_OPTIONS) {
                    textError.setText(R.string.profile_error_no_options);
                    textError.setVisibility(View.VISIBLE);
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
            if (!createNew) persist();
            render();
            dialog.dismiss();
        });

        dialog.show();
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
            String id = tag instanceof String && FieldDef.isValidOptionId((String) tag)
                    ? (String) tag
                    : FieldDef.newOptionId();
            result.add(new FieldDef.Option(id, ru, en));
        }
        return result;
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    @ColorInt
    private int resolveThemeColor(@AttrRes int attrRes, @ColorInt int fallback) {
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(attrRes, tv, true)) {
            if (tv.resourceId != 0) return ContextCompat.getColor(this, tv.resourceId);
            if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return tv.data;
            }
        }
        return fallback;
    }
}
