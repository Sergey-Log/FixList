package com.fixlist.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.access.AccessPolicy;
import com.fixlist.access.OwnerPinStore;
import com.fixlist.access.SessionStore;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.Employee;
import com.fixlist.profile.BusinessPresets;
import com.fixlist.profile.BusinessTypes;
import com.fixlist.profile.ProfileStore;
import com.fixlist.ui.orders.OrderFormBuilder;
import com.fixlist.ui.settings.ProfileEditorActivity;
import com.fixlist.utils.FirebaseAuthHelper;
import com.fixlist.utils.FirebaseDataSync;
import com.fixlist.utils.FirebaseProfileSync;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseUser;

import java.util.List;

/**
 * Онбординг из двух шагов: аккаунт (вход/регистрация/без регистрации) → выбор типа бизнеса → MainActivity.
 * Тема по умолчанию системная, язык русский — пользователь меняет в настройках.
 */
public class OnboardingActivity extends AppCompatActivity {

    private static final String PREFS             = "fixlist_settings";
    private static final String KEY_ONBOARDING    = "onboarding_completed";
    private static final String KEY_BUSINESS      = "business_type";
    /** Согласие владельца аккаунта на обработку персональных данных (152-ФЗ), отмечается один раз при регистрации. */
    public static final String KEY_CONSENT_GIVEN  = "owner_consent_given";
    public static final String KEY_CONSENT_DATE   = "owner_consent_date";

    private final FirebaseAuthHelper authHelper = new FirebaseAuthHelper();
    private final FirebaseProfileSync profileSync = new FirebaseProfileSync();

    private ActivityResultLauncher<Intent> createCustomProfileLauncher;
    private RadioGroup radioBusinessGroup;
    private TextView tvTitle;
    private TextView tvSubtitle;
    private FrameLayout stepContent;
    private MaterialButton btnNext;
    private View dot1;
    private View dot2;
    private int currentStep = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Тема по умолчанию — как в системе
        AppCompatDelegate.setDefaultNightMode(
                getSharedPreferences(PREFS, MODE_PRIVATE)
                        .getInt("theme_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);

        dot1 = findViewById(R.id.dot1);
        dot2 = findViewById(R.id.dot2);
        tvTitle = findViewById(R.id.tv_step_title);
        tvSubtitle = findViewById(R.id.tv_step_subtitle);
        stepContent = findViewById(R.id.step_content);
        btnNext = findViewById(R.id.btn_next);

        createCustomProfileLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK) {
                        finishOnboarding();
                    }
                });

        showStep(0);
    }

    private void showStep(int step) {
        currentStep = step;
        stepContent.removeAllViews();
        updateDots();

        if (step == 0) {
            tvTitle.setText(R.string.onboarding_step_auth_title);
            tvSubtitle.setText(R.string.onboarding_step_auth_subtitle);
            btnNext.setVisibility(View.GONE);

            View form = LayoutInflater.from(this)
                    .inflate(R.layout.onboarding_step_auth, stepContent, false);
            stepContent.addView(form);

            form.findViewById(R.id.btn_onboarding_register).setOnClickListener(v -> showRegisterDialog());
            form.findViewById(R.id.btn_onboarding_login).setOnClickListener(v -> showLoginDialog());
            form.findViewById(R.id.btn_onboarding_skip).setOnClickListener(v -> showStep(1));
        } else {
            tvTitle.setText(R.string.onboarding_step_business_title);
            tvSubtitle.setText(R.string.onboarding_step_business_subtitle);
            btnNext.setVisibility(View.VISIBLE);
            btnNext.setText(R.string.onboarding_btn_start);

            View form = LayoutInflater.from(this)
                    .inflate(R.layout.onboarding_step_business, stepContent, false);
            radioBusinessGroup = form.findViewById(R.id.radio_business);
            View cardCreateCustom = form.findViewById(R.id.card_onboarding_create_custom);
            if (cardCreateCustom != null) {
                cardCreateCustom.setOnClickListener(v -> {
                    Intent intent = new Intent(this, ProfileEditorActivity.class);
                    intent.putExtra(ProfileEditorActivity.EXTRA_CREATE_NEW, true);
                    createCustomProfileLauncher.launch(intent);
                });
            }
            stepContent.addView(form);
            populateBusinessPresets(getSavedBusinessType());

            btnNext.setOnClickListener(v -> {
                saveBusinessType();
                finishOnboarding();
            });
        }
    }

    /** Динамически строит карточки выбора готовых шаблонов по BusinessPresets.presets(). */
    private void populateBusinessPresets(String savedKey) {
        if (radioBusinessGroup == null) return;
        radioBusinessGroup.removeAllViews();
        String lang = OrderFormBuilder.detectLang(this);
        List<BusinessPresets.PresetInfo> presets = BusinessPresets.presets();
        int padH = dpToPx(16);
        int height = dpToPx(56);
        int marginBottom = dpToPx(10);
        int checkedId = View.NO_ID;
        int firstId = View.NO_ID;

        for (BusinessPresets.PresetInfo info : presets) {
            RadioButton rb = new RadioButton(this);
            int id = View.generateViewId();
            rb.setId(id);
            rb.setTag(info.key);
            String name = "en".equals(lang) ? info.nameEn : info.nameRu;
            String label = (info.emoji != null && !info.emoji.isEmpty()) ? info.emoji + "  " + name : name;
            rb.setText(label);
            rb.setTextSize(15f);
            rb.setPadding(padH, 0, padH, 0);
            rb.setGravity(Gravity.CENTER_VERTICAL);
            rb.setButtonDrawable(null);
            rb.setBackgroundResource(R.drawable.selector_business_item);

            RadioGroup.LayoutParams lp = new RadioGroup.LayoutParams(
                    RadioGroup.LayoutParams.MATCH_PARENT, height);
            lp.bottomMargin = marginBottom;
            rb.setLayoutParams(lp);
            radioBusinessGroup.addView(rb);

            if (firstId == View.NO_ID) firstId = id;
            if (info.key.equals(savedKey)) checkedId = id;
        }

        if (checkedId != View.NO_ID) {
            radioBusinessGroup.check(checkedId);
        } else if (firstId != View.NO_ID) {
            radioBusinessGroup.check(firstId);
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void updateDots() {
        if (dot1 == null || dot2 == null) return;
        int active = getColorCompat(R.color.orange);
        int inactive = getColorCompat(android.R.color.darker_gray);
        dot1.setBackgroundColor(currentStep == 0 ? active : inactive);
        dot2.setBackgroundColor(currentStep == 1 ? active : inactive);
    }

    private int getColorCompat(int colorRes) {
        return androidx.core.content.ContextCompat.getColor(this, colorRes);
    }

    private void saveBusinessType() {
        if (radioBusinessGroup == null) return;
        int checkedId = radioBusinessGroup.getCheckedRadioButtonId();
        String key = BusinessTypes.DEFAULT;
        if (checkedId != View.NO_ID) {
            View checkedView = radioBusinessGroup.findViewById(checkedId);
            if (checkedView != null && checkedView.getTag() instanceof String) {
                key = (String) checkedView.getTag();
            }
        }
        ProfileStore.setBusinessType(getSharedPreferences(PREFS, MODE_PRIVATE), key);
    }

    private void finishOnboarding() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_ONBOARDING, true).apply();

        // Если пользователь вошёл/зарегистрировался — отправляем выбранный тип бизнеса и профили в облако,
        // чтобы на других устройствах при входе они подтянулись автоматически.
        if (authHelper.isLoggedIn()) {
            String biz = ProfileStore.getBusinessType(prefs);
            int theme = prefs.getInt("theme_mode", 2);
            int lang = prefs.getInt("language", 0);
            profileSync.saveProfile(biz, theme, lang);
            profileSync.saveBusinessProfiles(prefs);
            profileSync.savePayoutSettings(prefs);
            profileSync.saveOwnerPinHash(prefs);
        }

        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    /**
     * После входа в существующий аккаунт: дожидаемся загрузки всех профилей бизнеса,
     * хэша PIN владельца, настроек выплат и данных (включая сотрудников с их pinHash/pinSalt).
     * Если у аккаунта задан PIN владельца или есть сотрудники с доступом, сбрасываем локальную
     * сессию, чтобы MainActivity сразу потребовал выбор роли и ввод PIN.
     */
    private void pullExistingAccountOrPickBusiness() {
        final SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        profileSync.loadProfile(new FirebaseProfileSync.ProfileCallback() {
            @Override
            public void onLoaded(@androidx.annotation.Nullable String businessType, int themeMode, int language) {
                if (isFinishing() || isDestroyed()) return;
                if (businessType == null) {
                    showStep(1);
                    return;
                }
                prefs.edit()
                        .putString(KEY_BUSINESS, BusinessTypes.normalize(businessType))
                        .putInt("theme_mode", themeMode)
                        .putInt("language", language)
                        .apply();

                profileSync.loadBusinessProfiles(prefs, () -> {
                    if (isFinishing() || isDestroyed()) return;
                    profileSync.loadOwnerPinHash(prefs, () -> {
                        if (isFinishing() || isDestroyed()) return;
                        profileSync.loadPayoutSettings(prefs, () -> {
                            if (isFinishing() || isDestroyed()) return;
                            new FirebaseDataSync().pullAllData(OnboardingActivity.this, new FirebaseDataSync.SyncCallback() {
                                @Override
                                public void onComplete() {
                                    if (isFinishing() || isDestroyed()) return;
                                    final Context appCtx = getApplicationContext();
                                    new Thread(() -> {
                                        List<Employee> employees = AppDatabase.getInstance(appCtx)
                                                .employeeDao().getAllSync();
                                        boolean ownerHasPin = OwnerPinStore.hasPin(prefs);
                                        if (AccessPolicy.isLoginRequired(ownerHasPin, employees)) {
                                            SessionStore.clear(prefs);
                                            AccessManager.reset();
                                        }
                                        runOnUiThread(() -> {
                                            if (isFinishing() || isDestroyed()) return;
                                            prefs.edit().putBoolean(KEY_ONBOARDING, true).apply();
                                            startActivity(new Intent(OnboardingActivity.this, MainActivity.class));
                                            finish();
                                        });
                                    }).start();
                                }

                                @Override
                                public void onError(String msg) {
                                    if (isFinishing() || isDestroyed()) return;
                                    // Не удалось подтянуть данные — не блокируем пользователя, даём продолжить вручную
                                    showStep(1);
                                }
                            });
                        });
                    });
                });
            }

            @Override
            public void onError(@NonNull String message) {
                if (isFinishing() || isDestroyed()) return;
                showStep(1);
            }
        });
    }

    private String getSavedBusinessType() {
        try {
            return com.fixlist.profile.BusinessTypes.normalize(getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString(KEY_BUSINESS, "mobile_repair"));
        } catch (ClassCastException e) {
            getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit().remove(KEY_BUSINESS).apply();
            return "mobile_repair";
        }
    }

    // ---- Вход / регистрация (упрощённые версии диалогов из SettingsActivity) ----

    private void showLoginDialog() {
        View form = buildAuthForm(false);
        EditText editEmail = form.findViewById(1001);
        EditText editPassword = form.findViewById(1002);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.auth_login)
                .setView(form)
                .setPositiveButton(R.string.auth_login_button, null)
                .setNegativeButton(R.string.auth_cancel, (d, w) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String email = editEmail.getText().toString().trim();
                    String password = editPassword.getText().toString();

                    if (!FirebaseAuthHelper.isValidEmail(email)) {
                        Toast.makeText(this, R.string.auth_invalid_email, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (password.isEmpty()) {
                        Toast.makeText(this, R.string.auth_empty_password, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    authHelper.login(this, email, password, new FirebaseAuthHelper.AuthCallback() {
                        @Override
                        public void onSuccess(@NonNull FirebaseUser user) {
                            Toast.makeText(OnboardingActivity.this,
                                    R.string.auth_login_success, Toast.LENGTH_SHORT).show();
                            dialog.dismiss();
                            pullExistingAccountOrPickBusiness();
                        }

                        @Override
                        public void onError(@NonNull String message) {
                            Toast.makeText(OnboardingActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    });
                }));

        dialog.show();
    }

    private void showRegisterDialog() {
        View form = buildAuthForm(true);
        EditText editEmail    = form.findViewById(1001);
        EditText editPassword = form.findViewById(1002);
        EditText editConfirm  = form.findViewById(1003);
        EditText editDisplayName = form.findViewById(1004);
        android.widget.CheckBox checkboxConsent = form.findViewById(1005);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.auth_register)
                .setView(form)
                .setPositiveButton(R.string.auth_register_button, null)
                .setNegativeButton(R.string.auth_cancel, (d, w) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String email    = editEmail.getText().toString().trim();
                    String password = editPassword.getText().toString();
                    String confirm  = editConfirm.getText().toString();
                    String displayName = editDisplayName.getText().toString().trim();

                    if (!FirebaseAuthHelper.isValidEmail(email)) {
                        Toast.makeText(this, R.string.auth_invalid_email, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!FirebaseAuthHelper.isValidPassword(password)) {
                        Toast.makeText(this, R.string.auth_password_too_short, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!password.equals(confirm)) {
                        Toast.makeText(this, R.string.auth_passwords_mismatch, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (displayName.isEmpty()) {
                        editDisplayName.setError(getString(R.string.auth_display_name_required));
                        return;
                    }
                    if (!checkboxConsent.isChecked()) {
                        Toast.makeText(this, R.string.auth_consent_required, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    authHelper.register(this, email, password, new FirebaseAuthHelper.AuthCallback() {
                        @Override
                        public void onSuccess(@NonNull FirebaseUser user) {
                            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                    .putBoolean(KEY_CONSENT_GIVEN, true)
                                    .putLong(KEY_CONSENT_DATE, System.currentTimeMillis())
                                    .apply();
                            authHelper.updateDisplayName(OnboardingActivity.this, displayName, () -> {
                                Toast.makeText(OnboardingActivity.this,
                                        R.string.auth_register_success, Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                                showStep(1);
                            }, new FirebaseAuthHelper.AuthCallback() {
                                @Override
                                public void onSuccess(@NonNull FirebaseUser u) {}

                                @Override
                                public void onError(@NonNull String message) {
                                    Toast.makeText(OnboardingActivity.this, message, Toast.LENGTH_LONG).show();
                                    dialog.dismiss();
                                    showStep(1);
                                }
                            });
                        }

                        @Override
                        public void onError(@NonNull String message) {
                            Toast.makeText(OnboardingActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    });
                }));

        dialog.show();
    }

    /** Форма email+пароль (+подтверждение пароля для регистрации). */
    /** Оборачивает поле пароля контейнером с кнопкой-глазком для показа/скрытия текста. */
    private View wrapPasswordField(EditText editText) {
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT));

        int toggleSize = (int) (40 * getResources().getDisplayMetrics().density);
        editText.setPadding(editText.getPaddingLeft(), editText.getPaddingTop(),
                toggleSize, editText.getPaddingBottom());
        editText.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        container.addView(editText);

        android.widget.ImageView toggle = new android.widget.ImageView(this);
        toggle.setImageResource(R.drawable.ic_eye);
        toggle.setAlpha(0.5f);
        android.widget.FrameLayout.LayoutParams toggleParams = new android.widget.FrameLayout.LayoutParams(
                toggleSize, toggleSize, android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        toggle.setLayoutParams(toggleParams);
        int innerPad = (int) (8 * getResources().getDisplayMetrics().density);
        toggle.setPadding(innerPad, innerPad, innerPad, innerPad);
        toggle.setOnClickListener(v -> {
            boolean hidden = editText.getTransformationMethod() != null;
            if (hidden) {
                editText.setTransformationMethod(null);
                toggle.setAlpha(1f);
            } else {
                editText.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
                toggle.setAlpha(0.5f);
            }
            editText.setSelection(editText.getText().length());
        });
        container.addView(toggle);

        return container;
    }

    private View buildAuthForm(boolean withConfirm) {
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad / 2, pad, 0);

        EditText editEmail = new EditText(this);
        editEmail.setId(1001);
        editEmail.setHint(R.string.auth_email);
        editEmail.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        layout.addView(editEmail);

        android.widget.LinearLayout.LayoutParams p = new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = pad / 2;

        EditText editPassword = new EditText(this);
        editPassword.setId(1002);
        editPassword.setHint(withConfirm ? R.string.auth_password_hint : R.string.auth_password);
        editPassword.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        View wrappedPassword = wrapPasswordField(editPassword);
        wrappedPassword.setLayoutParams(p);
        layout.addView(wrappedPassword);

        if (withConfirm) {
            android.widget.LinearLayout.LayoutParams p2 = new android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            p2.topMargin = pad / 2;

            EditText editConfirm = new EditText(this);
            editConfirm.setId(1003);
            editConfirm.setHint(R.string.auth_confirm_password);
            editConfirm.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            View wrappedConfirm = wrapPasswordField(editConfirm);
            wrappedConfirm.setLayoutParams(p2);
            layout.addView(wrappedConfirm);

            android.widget.LinearLayout.LayoutParams p3 = new android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            p3.topMargin = pad / 2;

            EditText editDisplayName = new EditText(this);
            editDisplayName.setId(1004);
            editDisplayName.setHint(R.string.auth_display_name_hint);
            editDisplayName.setLayoutParams(p3);
            layout.addView(editDisplayName);

            // Обязательное согласие на обработку персональных данных владельца аккаунта
            // (email, отображаемое имя) — одноразовое действие при регистрации.
            android.widget.LinearLayout.LayoutParams p4 = new android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT);
            p4.topMargin = pad / 2;

            android.widget.LinearLayout consentRow = new android.widget.LinearLayout(this);
            consentRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            consentRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
            consentRow.setLayoutParams(p4);

            android.widget.CheckBox checkboxConsent = new android.widget.CheckBox(this);
            checkboxConsent.setId(1005);
            checkboxConsent.setText(R.string.auth_consent_checkbox);
            checkboxConsent.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                    0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            consentRow.addView(checkboxConsent);

            android.widget.ImageButton btnConsentInfo = new android.widget.ImageButton(this);
            btnConsentInfo.setId(1006);
            btnConsentInfo.setImageResource(android.R.drawable.ic_menu_info_details);
            btnConsentInfo.setBackground(null);
            btnConsentInfo.setContentDescription(getString(R.string.client_consent_policy_title));
            btnConsentInfo.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle(R.string.client_consent_policy_title)
                    .setMessage(R.string.auth_consent_policy_text)
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
            consentRow.addView(btnConsentInfo);

            layout.addView(consentRow);
        }

        return layout;
    }
}
