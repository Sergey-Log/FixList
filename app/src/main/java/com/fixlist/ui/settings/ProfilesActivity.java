package com.fixlist.ui.settings;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.profile.BusinessPresets;
import com.fixlist.profile.BusinessProfile;
import com.fixlist.profile.ProfileStore;
import com.fixlist.ui.orders.OrderFormBuilder;
import com.fixlist.utils.FirebaseProfileSync;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.util.List;

/**
 * Отдельный экран управления профилями бизнеса:
 * создание кастомного профиля с нуля, переключение активного профиля,
 * редактирование/удаление пользовательских профилей и копирование готовых шаблонов.
 */
public class ProfilesActivity extends AppCompatActivity {

    private final FirebaseProfileSync profileSync = new FirebaseProfileSync();

    private SharedPreferences prefs;
    private String lang;
    private LinearLayout containerCustom;
    private LinearLayout containerPresets;
    private TextView textCustomEmpty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!AccessManager.isOwner()) {
            Toast.makeText(this, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        setContentView(R.layout.activity_profiles);

        prefs = getSharedPreferences(ProfileStore.PREFS_NAME, MODE_PRIVATE);
        lang = OrderFormBuilder.detectLang(this);

        ImageButton btnClose = findViewById(R.id.btn_close);
        btnClose.setOnClickListener(v -> finish());

        containerCustom = findViewById(R.id.container_custom_profiles);
        containerPresets = findViewById(R.id.container_preset_profiles);
        textCustomEmpty = findViewById(R.id.text_custom_profiles_empty);

        findViewById(R.id.btn_create_custom_profile).setOnClickListener(v -> {
            Intent intent = new Intent(this, ProfileEditorActivity.class);
            intent.putExtra(ProfileEditorActivity.EXTRA_CREATE_NEW, true);
            startActivity(intent);
        });

        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs != null) {
            lang = OrderFormBuilder.detectLang(this);
            render();
        }
    }

    /** Перерисовывает списки пользовательских профилей и встроенных шаблонов. */
    private void render() {
        String activeId = ProfileStore.getBusinessType(prefs);
        LayoutInflater inflater = LayoutInflater.from(this);

        // Секция «Мои профили»
        containerCustom.removeAllViews();
        List<BusinessProfile> customProfiles = ProfileStore.listCustomProfiles(prefs);
        textCustomEmpty.setVisibility(customProfiles.isEmpty() ? View.VISIBLE : View.GONE);
        for (BusinessProfile profile : customProfiles) {
            addProfileCard(inflater, containerCustom, profile, profile.presetKey.equals(activeId), true);
        }

        // Секция «Готовые шаблоны» (строится динамически по BusinessPresets.presets())
        containerPresets.removeAllViews();
        for (BusinessPresets.PresetInfo preset : BusinessPresets.presets()) {
            BusinessProfile profile = ProfileStore.load(prefs, preset.key);
            addProfileCard(inflater, containerPresets, profile, preset.key.equals(activeId), false);
        }
    }

    private void addProfileCard(LayoutInflater inflater, LinearLayout container,
                                final BusinessProfile profile, boolean isActive, boolean isCustom) {
        View item = inflater.inflate(R.layout.item_business_profile, container, false);
        MaterialCardView card = item.findViewById(R.id.card_profile_item);
        TextView textName = item.findViewById(R.id.text_profile_name);
        TextView textActive = item.findViewById(R.id.text_profile_active_badge);
        TextView textMeta = item.findViewById(R.id.text_profile_meta);
        MaterialButton btnSecondary = item.findViewById(R.id.btn_profile_secondary);
        MaterialButton btnConfigure = item.findViewById(R.id.btn_profile_configure);

        final String title = formatProfileTitle(profile);
        textName.setText(title);
        textActive.setVisibility(isActive ? View.VISIBLE : View.GONE);

        int fieldCount = profile.orderedFields().size();
        textMeta.setText(getString(
                profile.useStock ? R.string.profiles_meta_stock_on : R.string.profiles_meta_stock_off,
                fieldCount));

        // Подсветка активного профиля оранжевой обводкой 2dp
        int strokeColor = isActive
                ? ContextCompat.getColor(this, R.color.orange)
                : resolveThemeColor(com.google.android.material.R.attr.colorOutlineVariant,
                ContextCompat.getColor(this, R.color.on_surface_variant));
        card.setStrokeColor(strokeColor);
        card.setStrokeWidth(dpToPx(isActive ? 2 : 1));

        card.setOnClickListener(v -> {
            if (!isActive) {
                ProfileStore.setBusinessType(prefs, profile.presetKey);
                syncToFirebase();
                Toast.makeText(this, getString(R.string.profiles_switched, title), Toast.LENGTH_SHORT).show();
                render();
            }
        });

        btnConfigure.setOnClickListener(v -> openEditor(profile.presetKey));

        if (isCustom) {
            btnSecondary.setText(R.string.action_delete);
            btnSecondary.setTextColor(resolveThemeColor(
                    com.google.android.material.R.attr.colorError,
                    ContextCompat.getColor(this, R.color.orange_dark)));
            btnSecondary.setOnClickListener(v -> confirmDelete(profile, title));
        } else {
            btnSecondary.setText(R.string.profiles_action_duplicate);
            btnSecondary.setTextColor(resolveThemeColor(
                    com.google.android.material.R.attr.colorOnSurfaceVariant,
                    ContextCompat.getColor(this, R.color.on_surface_variant)));
            btnSecondary.setOnClickListener(v -> duplicatePreset(profile));
        }

        container.addView(item);
    }

    private void openEditor(String profileId) {
        Intent intent = new Intent(this, ProfileEditorActivity.class);
        intent.putExtra(ProfileEditorActivity.EXTRA_PROFILE_ID, profileId);
        startActivity(intent);
    }

    /** Создаёт копию готового шаблона, синхронизирует и сразу открывает её для настройки. */
    private void duplicatePreset(BusinessProfile source) {
        String baseRu = source.nameRu != null && !source.nameRu.trim().isEmpty()
                ? source.nameRu.trim() : source.presetKey;
        String baseEn = source.nameEn != null && !source.nameEn.trim().isEmpty()
                ? source.nameEn.trim() : baseRu;
        String copyRu = baseRu + " (копия)";
        String copyEn = baseEn + " (copy)";
        BusinessProfile copy = ProfileStore.duplicateFrom(prefs, source.presetKey, copyRu, copyEn, source.emoji);
        syncToFirebase();
        Toast.makeText(this, R.string.profiles_duplicated, Toast.LENGTH_SHORT).show();
        render();
        openEditor(copy.presetKey);
    }

    private void confirmDelete(final BusinessProfile profile, String title) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.profiles_delete_title)
                .setMessage(getString(R.string.profiles_delete_message, title))
                .setPositiveButton(R.string.action_delete, (d, w) -> {
                    if (ProfileStore.deleteCustom(prefs, profile.presetKey)) {
                        syncToFirebase();
                        Toast.makeText(this, R.string.profiles_deleted, Toast.LENGTH_SHORT).show();
                        render();
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /** Синхронизирует активный профиль и все сохранённые профили с облаком. */
    private void syncToFirebase() {
        String biz = ProfileStore.getBusinessType(prefs);
        int theme = prefs.getInt("theme_mode", 2);
        int langIdx = prefs.getInt("language", 0);
        profileSync.saveProfile(biz, theme, langIdx);
        profileSync.saveBusinessProfiles(prefs);
    }

    /** Форматирует отображаемое имя профиля с эмодзи (если задан). */
    public String formatProfileTitle(BusinessProfile profile) {
        String name = profile.displayName(lang);
        if (name.isEmpty()) name = getString(R.string.profiles_unnamed);
        if (profile.emoji != null && !profile.emoji.trim().isEmpty()) {
            return profile.emoji.trim() + "  " + name;
        }
        return name;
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
