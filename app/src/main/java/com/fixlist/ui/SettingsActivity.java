package com.fixlist.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.Toolbar;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.Employee;
import com.fixlist.sync.OrgManager;
import com.fixlist.sync.OrgStore;
import com.fixlist.sync.OrgSyncManager;
import com.fixlist.utils.FirebaseAuthHelper;
import com.fixlist.utils.FirebaseDataSync;
import com.fixlist.utils.FirebaseProfileSync;
import com.fixlist.utils.JsonExportHelper;
import com.fixlist.utils.JsonImportHelper;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseUser;

import java.util.List;
import java.util.Locale;

public class SettingsActivity extends AppCompatActivity {

    private static final String PREFS = "fixlist_settings";
    private final FirebaseAuthHelper authHelper = new FirebaseAuthHelper();
    private final FirebaseProfileSync profileSync = new FirebaseProfileSync();

    private AutoCompleteTextView spinnerBusiness;
    private AutoCompleteTextView spinnerTheme;
    private AutoCompleteTextView spinnerLanguage;

    private LinearLayout layoutAuth;
    private LinearLayout layoutNotLoggedIn;
    private LinearLayout layoutLoggedIn;
    private TextView textUserName;
    private MaterialButton btnLogin;
    private MaterialButton btnRegister;
    private MaterialButton btnLogout;
    private MaterialButton btnChangePassword;

    private String[] businessLabels;
    // Типы бизнеса (пресеты). Порядок совпадает с массивом business_type_labels в strings.xml.
    private final String[] businessKeys = {
            "mobile_repair", "auto_service"
    };
    private String[] themeLabels;
    private final String[] languageLabels = { "Русский", "English" };

    private ActivityResultLauncher<Intent> exportJsonLauncher;
    private ActivityResultLauncher<Intent> importJsonLauncher;
    private TextView textLastSync;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applySavedTheme();
        applySavedLocale();
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        bindScreen();
        // registerForActivityResult можно вызвать только один раз за жизнь Activity
        // и обязательно до перехода в STARTED — поэтому не в bindScreen(), а только тут.
        registerLaunchers();
    }

    /**
     * ✅ Обрабатываем смену языка сами — без пересоздания Activity.
     * SettingsActivity объявлена в манифесте как android:configChanges="locale|layoutDirection",
     * поэтому при смене языка (AppCompatDelegate.setApplicationLocales) система НЕ уничтожает
     * и не пересоздаёт экран (как это происходит при смене темы) — а просто зовёт этот метод.
     * Мы заново инфлейтим ту же разметку (это подхватит строки уже на новом языке) прямо
     * в то же самое окно и заново развешиваем те же обработчики — без пересоздания самого
     * окна/Activity вспышки не возникает, экран просто мгновенно перерисовывается.
     */
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        setContentView(R.layout.activity_settings);
        bindScreen();
    }

    /** Находит все View и настраивает экран — общая часть для onCreate() и onConfigurationChanged(). */
    private void bindScreen() {
        Toolbar toolbar = findViewById(R.id.toolbar_settings);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(false);
        }

        ImageButton btnClose = findViewById(R.id.btn_close);
        if (btnClose != null) {
            btnClose.setOnClickListener(v -> finish());
        }

        toolbar.setNavigationOnClickListener(v -> finish());

        spinnerBusiness = findViewById(R.id.spinner_business);
        spinnerTheme = findViewById(R.id.spinner_theme);
        spinnerLanguage = findViewById(R.id.spinner_language);

        initAuthViews();
        // Загружаем строки из ресурсов — чтобы переводились при смене языка
        businessLabels = getResources().getStringArray(R.array.business_type_labels);
        themeLabels = new String[]{
                getString(R.string.settings_theme_light),
                getString(R.string.settings_theme_dark),
                getString(R.string.settings_theme_system)
        };
        setupSpinners();
        setupBackup();
        setupEmployees();
        setupPayoutSettings();
        setupOrganizationCard();
        setupAbout();

        applyOwnerOnlyVisibility();
        updateAuthUI();
    }

    /**
     * Для не-владельца скрываем разделы бизнеса (тип, сотрудники, выплаты, шаблоны,
     * редактор профиля, PIN) и ручного резервного копирования.
     * Облачный сотрудник (на своём телефоне) видит «Аккаунт» и «Команда и синхронизация»,
     * чтобы синхронизироваться по кнопке и при желании выйти из организации.
     */
    private void applyOwnerOnlyVisibility() {
        boolean isOwner = AccessManager.isOwner();
        boolean isCloudEmployee = OrgStore.isCloudEmployee(getSharedPreferences(PREFS, MODE_PRIVATE));
        int ownerVis = isOwner ? View.VISIBLE : View.GONE;
        int authAndOrgVis = (isOwner || isCloudEmployee) ? View.VISIBLE : View.GONE;

        View cardAuth = findViewById(R.id.card_settings_auth);
        if (cardAuth != null) cardAuth.setVisibility(authAndOrgVis);
        View cardOrg = findViewById(R.id.card_settings_org);
        if (cardOrg != null) cardOrg.setVisibility(authAndOrgVis);
        View cardBusiness = findViewById(R.id.card_settings_business);
        if (cardBusiness != null) cardBusiness.setVisibility(ownerVis);
        View cardBackup = findViewById(R.id.card_settings_backup);
        if (cardBackup != null) cardBackup.setVisibility(ownerVis);
    }

    private void setupOrganizationCard() {
        TextView textOrgStatus = findViewById(R.id.text_org_status);
        MaterialButton btnSyncMerge = findViewById(R.id.btn_sync_merge);
        MaterialButton btnJoinOrg = findViewById(R.id.btn_join_org);
        MaterialButton btnLeaveOrg = findViewById(R.id.btn_leave_org);
        if (textOrgStatus == null || btnSyncMerge == null || btnJoinOrg == null || btnLeaveOrg == null) return;

        Runnable refreshOrgUi = () -> {
            OrgStore.Membership m = OrgStore.load(getSharedPreferences(PREFS, MODE_PRIVATE));
            if (m.isCloudEmployee()) {
                textOrgStatus.setText(getString(R.string.org_status_employee, m.orgName.isEmpty() ? m.orgId : m.orgName));
                btnJoinOrg.setVisibility(View.GONE);
                btnLeaveOrg.setVisibility(View.VISIBLE);
            } else if (m.isOwner()) {
                textOrgStatus.setText(getString(R.string.org_status_owner, m.orgName.isEmpty() ? m.orgId : m.orgName));
                btnJoinOrg.setVisibility(View.VISIBLE);
                btnLeaveOrg.setVisibility(View.GONE);
            } else {
                textOrgStatus.setText(R.string.org_status_personal);
                btnJoinOrg.setVisibility(View.VISIBLE);
                btnLeaveOrg.setVisibility(View.GONE);
            }
            applyOwnerOnlyVisibility();
        };
        refreshOrgUi.run();

        btnSyncMerge.setOnClickListener(v -> {
            btnSyncMerge.setEnabled(false);
            btnSyncMerge.setText(R.string.org_sync_in_progress);
            OrgSyncManager.syncNow(this, new OrgSyncManager.SyncCallback() {
                @Override
                public void onSuccess(@NonNull String summary) {
                    if (isFinishing() || isDestroyed()) return;
                    btnSyncMerge.setEnabled(true);
                    btnSyncMerge.setText(R.string.org_sync_button);
                    updateLastSyncLabel();
                    refreshOrgUi.run();
                    Toast.makeText(SettingsActivity.this, summary, Toast.LENGTH_LONG).show();
                }

                @Override
                public void onError(@NonNull String message) {
                    if (isFinishing() || isDestroyed()) return;
                    btnSyncMerge.setEnabled(true);
                    btnSyncMerge.setText(R.string.org_sync_button);
                    Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                }
            });
        });

        btnJoinOrg.setOnClickListener(v -> {
            if (authHelper.getCurrentUser() == null) {
                Toast.makeText(this, R.string.org_need_cloud_login, Toast.LENGTH_SHORT).show();
                return;
            }
            int pad = (int) (20 * getResources().getDisplayMetrics().density);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(pad, pad / 2, pad, 0);

            EditText editCode = new EditText(this);
            editCode.setHint(R.string.org_join_code_hint);
            editCode.setSingleLine(true);
            editCode.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            box.addView(editCode);

            AlertDialog joinDialog = new AlertDialog.Builder(this)
                    .setTitle(R.string.org_join_dialog_title)
                    .setView(box)
                    .setPositiveButton(R.string.org_join_button, null)
                    .setNegativeButton(R.string.action_cancel, null)
                    .create();
            joinDialog.show();
            joinDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn -> {
                String code = editCode.getText().toString().trim();
                btn.setEnabled(false);
                OrgManager.joinByInviteCode(this, code, new OrgManager.JoinCallback() {
                    @Override
                    public void onJoined(@NonNull String orgName, @NonNull String employeeName) {
                        if (isFinishing() || isDestroyed()) return;
                        joinDialog.dismiss();
                        Toast.makeText(SettingsActivity.this,
                                getString(R.string.org_joined_success, orgName, employeeName),
                                Toast.LENGTH_LONG).show();
                        refreshOrgUi.run();
                        // Сразу подтягиваем общие данные организации после присоединения
                        OrgSyncManager.syncNow(SettingsActivity.this, new OrgSyncManager.SyncCallback() {
                            @Override
                            public void onSuccess(@NonNull String summary) {
                                if (isFinishing() || isDestroyed()) return;
                                Toast.makeText(SettingsActivity.this, summary, Toast.LENGTH_SHORT).show();
                                finish();
                            }

                            @Override
                            public void onError(@NonNull String message) {
                                if (isFinishing() || isDestroyed()) return;
                                Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                            }
                        });
                    }

                    @Override
                    public void onError(@NonNull String message) {
                        if (isFinishing() || isDestroyed()) return;
                        btn.setEnabled(true);
                        Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
            });
        });

        btnLeaveOrg.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.org_leave_confirm_title)
                .setMessage(R.string.org_leave_confirm_message)
                .setPositiveButton(R.string.org_leave_button, (d, w) -> {
                    OrgManager.leaveOrg(this);
                    Toast.makeText(this, R.string.org_left_done, Toast.LENGTH_SHORT).show();
                    finish();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show());
    }

    private void initAuthViews() {
        layoutAuth = findViewById(R.id.layout_auth);
        layoutNotLoggedIn = findViewById(R.id.layout_not_logged_in);
        layoutLoggedIn = findViewById(R.id.layout_logged_in);
        textUserName = findViewById(R.id.text_user_name);
        btnLogin = findViewById(R.id.btn_login);
        btnRegister = findViewById(R.id.btn_register);
        btnLogout = findViewById(R.id.btn_logout);
        btnChangePassword = findViewById(R.id.btn_change_password);

        if (btnLogin != null) {
            btnLogin.setOnClickListener(v -> showLoginDialog());
        }
        if (btnRegister != null) {
            btnRegister.setOnClickListener(v -> showRegisterDialog());
        }
        if (btnLogout != null) {
            btnLogout.setOnClickListener(v -> signOut());
        }
        if (btnChangePassword != null) {
            btnChangePassword.setOnClickListener(v -> showChangePasswordDialog());
        }
    }

    private void updateAuthUI() {
        FirebaseUser user = authHelper.getCurrentUser();

        if (user != null && layoutLoggedIn != null && layoutNotLoggedIn != null) {
            layoutLoggedIn.setVisibility(View.VISIBLE);
            layoutNotLoggedIn.setVisibility(View.GONE);

            if (textUserName != null) {
                String displayName = user.getDisplayName();
                if (displayName != null && !displayName.trim().isEmpty()) {
                    textUserName.setText(displayName);
                } else {
                    String email = user.getEmail();
                    textUserName.setText(email != null ? email : getString(R.string.auth_user));
                }
                textUserName.setOnClickListener(v -> showEditDisplayNameDialog());
            }
        } else if (layoutLoggedIn != null && layoutNotLoggedIn != null) {
            layoutLoggedIn.setVisibility(View.GONE);
            layoutNotLoggedIn.setVisibility(View.VISIBLE);
        }
    }

    /** Диалог смены ника/названия бизнеса — открывается тапом по имени в шапке настроек. */
    private void showEditDisplayNameDialog() {
        FirebaseUser user = authHelper.getCurrentUser();
        if (user == null) return;

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);

        EditText editName = new EditText(this);
        editName.setHint(R.string.auth_display_name_hint);
        String current = user.getDisplayName();
        if (current != null) editName.setText(current);
        form.addView(editName);

        new AlertDialog.Builder(this)
                .setTitle(R.string.auth_edit_display_name_title)
                .setView(form)
                .setPositiveButton(R.string.cash_save, (d, w) -> {
                    String name = editName.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, R.string.auth_display_name_required, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    authHelper.updateDisplayName(this, name, () -> {
                        Toast.makeText(this, R.string.auth_display_name_updated, Toast.LENGTH_SHORT).show();
                        updateAuthUI();
                    }, new FirebaseAuthHelper.AuthCallback() {
                        @Override
                        public void onSuccess(@NonNull FirebaseUser u) {}

                        @Override
                        public void onError(@NonNull String message) {
                            Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton(R.string.action_cancel, (d, w) -> d.dismiss())
                .show();
    }

    private void showLoginDialog() {
        View form = buildAuthForm();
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
                            Toast.makeText(SettingsActivity.this,
                                    R.string.auth_login_success, Toast.LENGTH_SHORT).show();
                            updateAuthUI();
                            loadProfileFromFirebaseAndApply();
                            confirmOverwrite(SettingsActivity.this::pullDataFromFirebase);
                            dialog.dismiss();
                        }

                        @Override
                        public void onError(@NonNull String message) {
                            Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    });
                }));

        dialog.show();
    }

    private void showRegisterDialog() {
        View form = buildRegisterForm();
        EditText editEmail    = form.findViewById(1001);
        EditText editPassword = form.findViewById(1002);
        EditText editConfirm  = form.findViewById(1003);
        EditText editDisplayName = form.findViewById(1004);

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

                    authHelper.register(this, email, password, new FirebaseAuthHelper.AuthCallback() {
                        @Override
                        public void onSuccess(@NonNull FirebaseUser user) {
                            authHelper.updateDisplayName(SettingsActivity.this, displayName, () -> {
                                Toast.makeText(SettingsActivity.this,
                                        R.string.auth_register_success, Toast.LENGTH_SHORT).show();
                                updateAuthUI();
                                syncProfileToFirebase();
                                dialog.dismiss();
                            }, new FirebaseAuthHelper.AuthCallback() {
                                @Override
                                public void onSuccess(@NonNull FirebaseUser u) {}

                                @Override
                                public void onError(@NonNull String message) {
                                    Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                                    updateAuthUI();
                                    syncProfileToFirebase();
                                    dialog.dismiss();
                                }
                            });
                        }

                        @Override
                        public void onError(@NonNull String message) {
                            Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    });
                }));

        dialog.show();
    }

    /** Оборачивает поле пароля контейнером с кнопкой-глазком для показа/скрытия текста. */
    private View wrapPasswordField(EditText editText) {
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        container.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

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

    private View buildAuthForm() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad / 2, pad, 0);

        EditText editEmail = new EditText(this);
        editEmail.setId(1001);
        editEmail.setHint(R.string.auth_email);
        editEmail.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        layout.addView(editEmail);

        EditText editPassword = new EditText(this);
        editPassword.setId(1002);
        editPassword.setHint(R.string.auth_password);
        editPassword.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        View wrappedPassword = wrapPasswordField(editPassword);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = pad / 2;
        wrappedPassword.setLayoutParams(p);
        layout.addView(wrappedPassword);

        return layout;
    }

    private View buildRegisterForm() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad / 2, pad, 0);

        EditText editEmail = new EditText(this);
        editEmail.setId(1001);
        editEmail.setHint(R.string.auth_email);
        editEmail.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        layout.addView(editEmail);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = pad / 2;

        EditText editPassword = new EditText(this);
        editPassword.setId(1002);
        editPassword.setHint(R.string.auth_password_hint);
        editPassword.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        View wrappedPassword = wrapPasswordField(editPassword);
        wrappedPassword.setLayoutParams(lp);
        layout.addView(wrappedPassword);

        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp2.topMargin = pad / 2;

        EditText editConfirm = new EditText(this);
        editConfirm.setId(1003);
        editConfirm.setHint(R.string.auth_confirm_password);
        editConfirm.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        View wrappedConfirm = wrapPasswordField(editConfirm);
        wrappedConfirm.setLayoutParams(lp2);
        layout.addView(wrappedConfirm);

        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp3.topMargin = pad / 2;

        EditText editDisplayName = new EditText(this);
        editDisplayName.setId(1004);
        editDisplayName.setHint(R.string.auth_display_name_hint);
        editDisplayName.setLayoutParams(lp3);
        layout.addView(editDisplayName);

        return layout;
    }

    private void signOut() {
        boolean wasCloudEmployee = OrgStore.isCloudEmployee(getSharedPreferences(PREFS, MODE_PRIVATE));
        authHelper.signOut();
        OrgStore.clear(getSharedPreferences(PREFS, MODE_PRIVATE));
        if (wasCloudEmployee) {
            AccessManager.reset();
        }
        updateAuthUI();
        setupOrganizationCard();
        Toast.makeText(this, R.string.auth_logout, Toast.LENGTH_SHORT).show();
    }

    private void showChangePasswordDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad / 2, pad, 0);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = pad / 2;

        EditText editNew = new EditText(this);
        editNew.setHint(R.string.auth_new_password);
        editNew.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        layout.addView(wrapPasswordField(editNew));

        EditText editConfirm = new EditText(this);
        editConfirm.setHint(R.string.auth_confirm_new_password);
        editConfirm.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        View wrappedConfirm = wrapPasswordField(editConfirm);
        wrappedConfirm.setLayoutParams(lp);
        layout.addView(wrappedConfirm);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.auth_change_password)
                .setView(layout)
                .setPositiveButton(R.string.auth_change_button, null)
                .setNegativeButton(R.string.auth_cancel, (d, w) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String newPass = editNew.getText().toString();
                    String confirm = editConfirm.getText().toString();

                    if (!FirebaseAuthHelper.isValidPassword(newPass)) {
                        Toast.makeText(this, R.string.auth_password_too_short, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!newPass.equals(confirm)) {
                        Toast.makeText(this, R.string.auth_passwords_mismatch, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    FirebaseUser user = authHelper.getCurrentUser();
                    if (user == null) { dialog.dismiss(); return; }

                    user.updatePassword(newPass)
                            .addOnSuccessListener(unused -> {
                                Toast.makeText(this,
                                        R.string.auth_password_changed, Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                            })
                            .addOnFailureListener(e -> Toast.makeText(this,
                                    getString(R.string.auth_error, e.getMessage()),
                                    Toast.LENGTH_LONG).show());
                }));

        dialog.show();
    }

    private void applySavedTheme() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        int themeMode = prefs.getInt("theme_mode", 2);
        int nightMode;
        if (themeMode == 0) nightMode = AppCompatDelegate.MODE_NIGHT_NO;
        else if (themeMode == 1) nightMode = AppCompatDelegate.MODE_NIGHT_YES;
        else nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;

        if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
            AppCompatDelegate.setDefaultNightMode(nightMode);
        }
    }

    /**
     * Применяет сохранённый язык через LocaleHelper. В обычном холодном старте это
     * избыточно (AppCompat уже восстановил язык сам благодаря autoStoreLocale), но
     * остаётся как подстраховка — например, после ручного импорта JSON-бэкапа,
     * который мог поменять пункт "language" в настройках напрямую, в обход этого экрана.
     */
    private void applySavedLocale() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        com.fixlist.utils.LocaleHelper.applyLanguage(prefs.getInt("language", 0));
    }

    private void setupSpinners() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        setupBusinessSpinner(prefs);
        setupThemeSpinner(prefs);
        setupLanguageSpinner(prefs);
    }

    /**
     * ✅ Фикс бага стандартного AutoCompleteTextView: как только в поле уже стоит
     * текст (например, ранее выбранный пункт), при повторном открытии список сам
     * фильтруется по этому тексту и большинство пунктов пропадает — а раз реальная
     * позиция элемента в отфильтрованном списке смещается, но код читает её как
     * индекс в исходном массиве, выбор "съезжает" на другой пункт (например, тема
     * переключается на противоположную, а язык вообще нельзя сменить, потому что
     * второй пункт просто не показывается). Этот адаптер игнорирует фильтрацию и
     * всегда показывает полный список в исходном порядке.
     */
    private ArrayAdapter<String> nonFilteringAdapter(String[] items) {
        return new ArrayAdapter<String>(this, android.R.layout.simple_dropdown_item_1line, items) {
            @NonNull
            @Override
            public android.widget.Filter getFilter() {
                return new android.widget.Filter() {
                    @Override
                    protected FilterResults performFiltering(CharSequence constraint) {
                        FilterResults results = new FilterResults();
                        results.values = items;
                        results.count = items.length;
                        return results;
                    }

                    @Override
                    protected void publishResults(CharSequence constraint, FilterResults results) {
                        // Намеренно ничего не меняем в списке — список всегда полный.
                        notifyDataSetChanged();
                    }
                };
            }
        };
    }

    private void setupBusinessSpinner(SharedPreferences prefs) {
        ArrayAdapter<String> bizAdapter = nonFilteringAdapter(businessLabels);
        spinnerBusiness.setAdapter(bizAdapter);
        String savedBiz = com.fixlist.profile.BusinessTypes.normalize(
                getStringSafe(prefs, "business_type", "mobile_repair"));
        spinnerBusiness.setText(businessLabels[bizKeyToIndex(savedBiz)], false);
        spinnerBusiness.setOnItemClickListener((parent, view, position, id) -> {
            if (!AccessManager.isOwner()) {
                Toast.makeText(this, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
                return;
            }
            prefs.edit().putString("business_type", businessKeys[position]).apply();
            syncProfileToFirebase();
        });
    }

    private void setupThemeSpinner(SharedPreferences prefs) {
        ArrayAdapter<String> themeAdapter = nonFilteringAdapter(themeLabels);
        spinnerTheme.setAdapter(themeAdapter);
        int savedTheme = prefs.getInt("theme_mode", 2);
        spinnerTheme.setText(themeLabels[savedTheme], false);

        spinnerTheme.setOnItemClickListener((parent, view, position, id) -> {
            prefs.edit().putInt("theme_mode", position).apply();
            spinnerTheme.setText(themeLabels[position], false);
            int nightMode;
            if (position == 0) nightMode = AppCompatDelegate.MODE_NIGHT_NO;
            else if (position == 1) nightMode = AppCompatDelegate.MODE_NIGHT_YES;
            else nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            // ✅ Откладываем через post(): setDefaultNightMode() пересоздаёт Activity,
            // и если сделать это прямо тут же, само выпадающее меню ещё не успевает
            // до конца закрыться (AutoCompleteTextView ещё выполняет свою часть
            // обработки клика) — экран начинает рушиться посреди этого и список
            // рисуется криво/пустым. post() откладывает вызов на сразу после того,
            // как текущий клик полностью обработан.
            spinnerTheme.post(() -> AppCompatDelegate.setDefaultNightMode(nightMode));
        });
    }

    /**
     * Spinner языка — сохраняем и применяем сразу через LocaleHelper (AppCompat
     * per-app locales). Экран мгновенно перерисуется на новом языке; MainActivity
     * позади пересоздастся тихо сам, когда станет видимым — без ручного перезапуска.
     */
    private void setupLanguageSpinner(SharedPreferences prefs) {
        ArrayAdapter<String> langAdapter = nonFilteringAdapter(languageLabels);
        spinnerLanguage.setAdapter(langAdapter);
        int savedLang = prefs.getInt("language", 0);
        spinnerLanguage.setText(languageLabels[savedLang], false);

        spinnerLanguage.setOnItemClickListener((parent, view, position, id) -> {
            prefs.edit().putInt("language", position).apply();
            spinnerLanguage.setText(languageLabels[position], false);
            if (AccessManager.isOwner()) {
                syncProfileToFirebase();
            }
            // ✅ Откладываем через post(), чтобы не запускать обновление экрана прямо
            // посреди закрытия выпадающего списка (тот же приём, что и для темы).
            // Экран сам обрабатывает смену языка через onConfigurationChanged()
            // (см. android:configChanges="locale" в манифесте) — без пересоздания
            // Activity, поэтому вспышки почти нет.
            spinnerLanguage.post(() -> com.fixlist.utils.LocaleHelper.applyLanguage(position));
        });
    }

    private void setupBackup() {
        AutoCompleteTextView spinnerBackupJson = findViewById(R.id.spinner_backup_json);
        AutoCompleteTextView spinnerSync = findViewById(R.id.spinner_sync);
        textLastSync = findViewById(R.id.text_last_sync);
        updateLastSyncLabel();

        String[] backupOptions = {
                getString(R.string.settings_backup_export_json),
                getString(R.string.settings_backup_import_json)
        };
        ArrayAdapter<String> backupAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_dropdown_item_1line, backupOptions);
        spinnerBackupJson.setAdapter(backupAdapter);
        spinnerBackupJson.setOnItemClickListener((parent, view, position, id) -> {
            spinnerBackupJson.setText("", false);
            if (!AccessManager.isOwner()) {
                Toast.makeText(this, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
                return;
            }
            if (position == 0) {
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                intent.putExtra(Intent.EXTRA_TITLE,
                        "fixlist_export_" + System.currentTimeMillis() + ".json");
                exportJsonLauncher.launch(intent);
            } else {
                confirmOverwrite(() -> {
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("application/json");
                    importJsonLauncher.launch(intent);
                });
            }
        });

        String[] syncOptions = {
                getString(R.string.settings_sync_push),
                getString(R.string.settings_sync_pull)
        };
        ArrayAdapter<String> syncAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_dropdown_item_1line, syncOptions);
        spinnerSync.setAdapter(syncAdapter);
        spinnerSync.setOnItemClickListener((parent, view, position, id) -> {
            spinnerSync.setText("", false);
            if (!AccessManager.isOwner()) {
                Toast.makeText(this, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
                return;
            }
            if (authHelper.getCurrentUser() == null) {
                Toast.makeText(this, R.string.settings_sync_need_login, Toast.LENGTH_SHORT).show();
                return;
            }
            if (!com.fixlist.utils.PremiumAccessGate.isPremiumAvailable(this)) {
                Toast.makeText(this, com.fixlist.utils.PremiumAccessGate.getUnavailableMessageRes(), Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                if (position == 0) {
                    new FirebaseDataSync().pushAllData(this);
                    saveLastSyncTime();
                    Toast.makeText(this, R.string.settings_sync_started, Toast.LENGTH_SHORT).show();
                } else {
                    confirmOverwrite(this::pullDataFromFirebase);
                }
            } catch (Exception e) {
                Toast.makeText(this, getString(R.string.settings_sync_unavailable, e.getMessage()), Toast.LENGTH_LONG).show();
            }
        });
    }

    public static final String KEY_OWNER_PERCENT = "payout_owner_percent";
    public static final String KEY_RECEIVER_PERCENT = "payout_receiver_percent";
    public static final String KEY_EXECUTOR_PERCENT = "payout_executor_percent";
    // Режим роли: true = фиксированная сумма (₽), false = процент (по умолчанию)
    public static final String KEY_OWNER_FIXED_MODE = "payout_owner_fixed_mode";
    public static final String KEY_RECEIVER_FIXED_MODE = "payout_receiver_fixed_mode";
    public static final String KEY_EXECUTOR_FIXED_MODE = "payout_executor_fixed_mode";
    public static final String KEY_OWNER_FIXED_AMOUNT = "payout_owner_fixed_amount";
    public static final String KEY_RECEIVER_FIXED_AMOUNT = "payout_receiver_fixed_amount";
    public static final String KEY_EXECUTOR_FIXED_AMOUNT = "payout_executor_fixed_amount";

    private void setupPayoutSettings() {
        View btnPayoutSettings = findViewById(R.id.btn_payout_settings);
        btnPayoutSettings.setOnClickListener(v -> showPayoutRulesDialog());
        updatePayoutStatusLabel();
    }

    /** Обновляет краткую сводку под заголовком "Выплаты" (например "50% • 34% • 66%"). */
    private void updatePayoutStatusLabel() {
        TextView statusView = findViewById(R.id.text_payout_status);
        if (statusView == null) return;
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String owner = roleSummary(prefs, KEY_OWNER_PERCENT, 0, KEY_OWNER_FIXED_MODE, KEY_OWNER_FIXED_AMOUNT, 0);
        String receiver = roleSummary(prefs, KEY_RECEIVER_PERCENT, 0, KEY_RECEIVER_FIXED_MODE, KEY_RECEIVER_FIXED_AMOUNT, 0);
        String executor = roleSummary(prefs, KEY_EXECUTOR_PERCENT, 0, KEY_EXECUTOR_FIXED_MODE, KEY_EXECUTOR_FIXED_AMOUNT, 0);
        statusView.setText(getString(R.string.payout_status_summary, owner, receiver, executor));
    }

    private String roleSummary(SharedPreferences prefs, String percentKey, int percentDefault,
            String modeKey, String amountKey, double amountDefault) {
        boolean fixedMode = prefs.getBoolean(modeKey, false);
        if (fixedMode) {
            return trimAmount(prefs.getFloat(amountKey, (float) amountDefault)) + "₽";
        }
        return prefs.getInt(percentKey, percentDefault) + "%";
    }

    private void showPayoutRulesDialog() {
        if (!AccessManager.isOwner()) {
            Toast.makeText(this, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
            return;
        }
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad, pad / 2, pad, 0);

        TextView hint = new TextView(this);
        hint.setText(R.string.payout_rules_hint);
        hint.setPadding(0, 0, 0, pad);
        form.addView(hint);

        RoleField owner = createPayoutRoleField(form, prefs, R.string.payout_owner_percent,
                KEY_OWNER_PERCENT, 0, KEY_OWNER_FIXED_MODE, KEY_OWNER_FIXED_AMOUNT, 0);
        RoleField receiver = createPayoutRoleField(form, prefs, R.string.payout_receiver_percent,
                KEY_RECEIVER_PERCENT, 0, KEY_RECEIVER_FIXED_MODE, KEY_RECEIVER_FIXED_AMOUNT, 0);
        RoleField executor = createPayoutRoleField(form, prefs, R.string.payout_executor_percent,
                KEY_EXECUTOR_PERCENT, 0, KEY_EXECUTOR_FIXED_MODE, KEY_EXECUTOR_FIXED_AMOUNT, 0);

        TextView exampleLabel = new TextView(this);
        exampleLabel.setText(R.string.payout_example_amount_label);
        exampleLabel.setPadding(0, pad / 2, 0, 0);
        form.addView(exampleLabel);

        EditText editExampleAmount = new EditText(this);
        editExampleAmount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        editExampleAmount.setText("4500");
        form.addView(editExampleAmount);

        TextView explanationToggle = new TextView(this);
        explanationToggle.setText(R.string.payout_example_show);
        explanationToggle.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.orange));
        explanationToggle.setPadding(0, pad / 2, 0, 0);
        explanationToggle.setVisibility(View.VISIBLE);
        form.addView(explanationToggle);

        TextView explanation = new TextView(this);
        explanation.setVisibility(View.GONE);
        explanation.setPadding(0, pad / 4, 0, 0);
        explanation.setTextIsSelectable(true);
        explanation.setText(buildPayoutExplanation(owner, receiver, executor, 4500));
        form.addView(explanation);

        explanationToggle.setOnClickListener(v -> {
            boolean expanded = explanation.getVisibility() == View.VISIBLE;
            explanation.setVisibility(expanded ? View.GONE : View.VISIBLE);
            explanationToggle.setText(expanded ? R.string.payout_example_show : R.string.payout_example_hide);
        });

        com.google.android.material.button.MaterialButton btnSave =
                new com.google.android.material.button.MaterialButton(this);
        btnSave.setText(R.string.cash_save);
        btnSave.setAllCaps(false);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveParams.gravity = android.view.Gravity.END;
        saveParams.topMargin = pad;
        btnSave.setLayoutParams(saveParams);
        form.addView(btnSave);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(scroll)
                .create();
        dialog.setCustomTitle(createDialogTitleWithClose(getString(R.string.settings_payout_rules), dialog));

        btnSave.setOnClickListener(v -> {
            com.fixlist.utils.PayoutCalculator.RoleConfig ownerCfg = owner.parseStrict(this);
            com.fixlist.utils.PayoutCalculator.RoleConfig receiverCfg = receiver.parseStrict(this);
            com.fixlist.utils.PayoutCalculator.RoleConfig executorCfg = executor.parseStrict(this);
            if (ownerCfg == null || receiverCfg == null || executorCfg == null) {
                return;
            }
            com.fixlist.utils.PayoutCalculator.ValidationError err =
                    com.fixlist.utils.PayoutCalculator.validate(ownerCfg, receiverCfg, executorCfg);
            if (err == com.fixlist.utils.PayoutCalculator.ValidationError.WORKER_PERCENT_EXCEEDS_100) {
                Toast.makeText(this, R.string.payout_error_percent_sum, Toast.LENGTH_LONG).show();
                return;
            } else if (err != com.fixlist.utils.PayoutCalculator.ValidationError.OK) {
                Toast.makeText(this, R.string.payout_error_invalid_number, Toast.LENGTH_SHORT).show();
                return;
            }

            owner.saveTo(prefs);
            receiver.saveTo(prefs);
            executor.saveTo(prefs);
            savePayoutLastChangeTime();
            updatePayoutStatusLabel();
            new com.fixlist.utils.FirebaseProfileSync().savePayoutSettings(prefs);

            double sample = 4500;
            try {
                String text = editExampleAmount.getText().toString().trim().replace(',', '.');
                if (!text.isEmpty()) sample = Double.parseDouble(text);
            } catch (NumberFormatException ignored) {
            }
            explanation.setText(buildPayoutExplanation(owner, receiver, executor, sample));
            explanation.setVisibility(View.GONE);
            explanationToggle.setVisibility(View.VISIBLE);
            explanationToggle.setText(R.string.payout_example_show);
            Toast.makeText(this, R.string.payout_saved, Toast.LENGTH_SHORT).show();
        });

        dialog.show();
    }

    /**
     * Генерирует человекопонятное пояснение того, как поделятся деньги при текущих настройках,
     * на условном примере заказа за указанную сумму (введённую пользователем в этом же диалоге).
     */
    private String buildPayoutExplanation(RoleField owner, RoleField receiver, RoleField executor, double sample) {
        com.fixlist.utils.PayoutCalculator calculator = new com.fixlist.utils.PayoutCalculator(
                owner.currentConfig(), receiver.currentConfig(), executor.currentConfig());

        double ownerShare = calculator.ownerShare(sample);
        double pool = calculator.workerPool(sample);

        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.payout_example_header, (int) sample)).append("\n");
        sb.append(getString(R.string.payout_example_owner, (int) ownerShare)).append("\n");
        sb.append(getString(R.string.payout_example_pool, (int) pool)).append("\n\n");

        // Сценарий 1: принял и выполнил — разные сотрудники
        double[] amounts = calculator.splitPool(pool);
        double receiverAmount = amounts[0];
        double executorAmount = amounts[1];
        double remainder = pool - receiverAmount - executorAmount;
        sb.append(getString(R.string.payout_example_case_different)).append("\n");
        sb.append(getString(R.string.payout_example_receiver_gets, (int) receiverAmount)).append("\n");
        sb.append(getString(R.string.payout_example_executor_gets, (int) executorAmount)).append("\n");
        if (Math.abs(remainder) >= 1) {
            if (remainder > 0) {
                sb.append(getString(R.string.payout_example_remainder_surplus, (int) remainder)).append("\n");
            } else {
                sb.append(getString(R.string.payout_example_remainder_deficit, (int) -remainder)).append("\n");
            }
        }
        sb.append("\n");

        // Сценарий 2: один и тот же человек принял и выполнил
        sb.append(getString(R.string.payout_example_case_same)).append("\n");
        sb.append(getString(R.string.payout_example_same_gets, (int) pool)).append("\n\n");

        // Сценарий 3: указана только роль принявшего (например, "принял, но не сделал")
        double receiverOnly = receiver.currentConfig().mode == com.fixlist.utils.PayoutCalculator.Mode.FIXED
                ? receiver.currentConfig().fixedAmount : pool;
        sb.append(getString(R.string.payout_example_case_receiver_only)).append("\n");
        sb.append(getString(R.string.payout_example_receiver_only_gets, (int) receiverOnly)).append("\n\n");

        // Сценарий 4: указана только роль исполнителя
        double executorOnly = executor.currentConfig().mode == com.fixlist.utils.PayoutCalculator.Mode.FIXED
                ? executor.currentConfig().fixedAmount : pool;
        sb.append(getString(R.string.payout_example_case_executor_only)).append("\n");
        sb.append(getString(R.string.payout_example_executor_only_gets, (int) executorOnly));

        return sb.toString();
    }

    /** Строка настройки одной роли выплат: подпись + поле значения + переключатель %/₽. */
    private RoleField createPayoutRoleField(LinearLayout parent, SharedPreferences prefs, int labelRes,
            String percentKey, int percentDefault, String modeKey, String amountKey, double amountDefault) {
        boolean fixedMode = prefs.getBoolean(modeKey, false);
        int percentValue = prefs.getInt(percentKey, percentDefault);
        double amountValue = prefs.getFloat(amountKey, (float) amountDefault);

        TextView label = new TextView(this);
        label.setText(labelRes);
        parent.addView(label);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, 0, paddingBottomPx());

        EditText edit = new EditText(this);
        edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        edit.setText(fixedMode ? trimAmount(amountValue) : String.valueOf(percentValue));
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(edit, editParams);

        Switch modeSwitch = new Switch(this);
        modeSwitch.setTextOn(getString(R.string.payout_mode_fixed));
        modeSwitch.setTextOff(getString(R.string.payout_mode_percent));
        modeSwitch.setShowText(true);
        modeSwitch.setChecked(fixedMode);
        applyPayoutSwitchColors(modeSwitch);
        row.addView(modeSwitch);

        parent.addView(row);

        RoleField field = new RoleField(getString(labelRes), edit, modeSwitch, percentKey, percentDefault,
                modeKey, amountKey, amountDefault);

        // При переключении режима подставляем значение соответствующего режима из сохранённых настроек,
        // не теряя то, что уже сохранено (несохранённый ввод в текущем режиме будет отброшен).
        modeSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
            if (isChecked) {
                edit.setText(trimAmount(prefs.getFloat(amountKey, (float) amountDefault)));
            } else {
                edit.setText(String.valueOf(prefs.getInt(percentKey, percentDefault)));
            }
        });

        return field;
    }

    private void applyPayoutSwitchColors(Switch sw) {
        int orange = androidx.core.content.ContextCompat.getColor(this, R.color.orange);
        int fixedColor = androidx.core.content.ContextCompat.getColor(this, R.color.status_ready);
        int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{-android.R.attr.state_checked}
        };
        android.content.res.ColorStateList thumbColors = new android.content.res.ColorStateList(
                states, new int[]{fixedColor, orange});
        android.content.res.ColorStateList trackColors = new android.content.res.ColorStateList(
                states, new int[]{fixedColor, orange});
        sw.setThumbTintList(thumbColors);
        sw.setTrackTintList(trackColors);
    }

    /** Заголовок диалога: текст слева + крестик закрытия справа (вместо кнопки "Отмена"). */
    private View createDialogTitleWithClose(String titleText, AlertDialog dialogRef) {
        return createDialogTitleWithClose(titleText, dialogRef, null);
    }

    /** То же самое, но с дополнительным действием после закрытия (например, вернуться к списку). */
    private View createDialogTitleWithClose(String titleText, AlertDialog dialogRef, Runnable afterClose) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(pad, pad, pad, pad / 2);

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        title.setLayoutParams(titleParams);
        row.addView(title);

        ImageButton close = new ImageButton(this);
        close.setImageResource(R.drawable.ic_close);
        close.setBackground(null);
        close.setOnClickListener(v -> {
            dialogRef.dismiss();
            if (afterClose != null) afterClose.run();
        });
        row.addView(close);

        return row;
    }

    private int paddingBottomPx() {
        return (int) (12 * getResources().getDisplayMetrics().density);
    }

    private String trimAmount(double amount) {
        return amount == Math.floor(amount) ? String.valueOf((long) amount) : String.valueOf(amount);
    }

    /** Хранит ссылки на поля одной строки настроек выплат для сохранения по клику "Сохранить". */
    private static class RoleField {
        final String label;
        final EditText edit;
        final Switch modeSwitch;
        final String percentKey;
        final int percentDefault;
        final String modeKey;
        final String amountKey;
        final double amountDefault;

        RoleField(String label, EditText edit, Switch modeSwitch, String percentKey, int percentDefault,
                String modeKey, String amountKey, double amountDefault) {
            this.label = label;
            this.edit = edit;
            this.modeSwitch = modeSwitch;
            this.percentKey = percentKey;
            this.percentDefault = percentDefault;
            this.modeKey = modeKey;
            this.amountKey = amountKey;
            this.amountDefault = amountDefault;
        }

        /** Строгий разбор значения перед сохранением: при ошибке ставит подсказку под полем и возвращает null. */
        @Nullable
        com.fixlist.utils.PayoutCalculator.RoleConfig parseStrict(android.content.Context ctx) {
            edit.setError(null);
            boolean fixedMode = modeSwitch.isChecked();
            String text = edit.getText().toString().trim().replace(',', '.');
            if (fixedMode) {
                if (text.isEmpty()) return com.fixlist.utils.PayoutCalculator.RoleConfig.fixed(0);
                try {
                    double amount = Double.parseDouble(text);
                    if (Double.isNaN(amount) || Double.isInfinite(amount) || amount < 0) {
                        edit.setError(ctx.getString(R.string.payout_error_negative_amount));
                        return null;
                    }
                    return com.fixlist.utils.PayoutCalculator.RoleConfig.fixed(amount);
                } catch (NumberFormatException e) {
                    edit.setError(ctx.getString(R.string.payout_error_invalid_number));
                    return null;
                }
            } else {
                if (text.isEmpty()) return com.fixlist.utils.PayoutCalculator.RoleConfig.percent(0);
                try {
                    int percent = Integer.parseInt(text);
                    if (percent < 0 || percent > 100) {
                        edit.setError(ctx.getString(R.string.payout_error_percent_range));
                        return null;
                    }
                    return com.fixlist.utils.PayoutCalculator.RoleConfig.percent(percent);
                } catch (NumberFormatException e) {
                    edit.setError(ctx.getString(R.string.payout_error_percent_range));
                    return null;
                }
            }
        }

        /** Текущее (ещё не обязательно сохранённое) состояние поля в виде конфигурации роли. */
        com.fixlist.utils.PayoutCalculator.RoleConfig currentConfig() {
            boolean fixedMode = modeSwitch.isChecked();
            String text = edit.getText().toString().trim().replace(',', '.');
            if (fixedMode) {
                double amount = amountDefault;
                try {
                    if (!text.isEmpty()) amount = Double.parseDouble(text);
                } catch (NumberFormatException ignored) {
                }
                return new com.fixlist.utils.PayoutCalculator.RoleConfig(
                        com.fixlist.utils.PayoutCalculator.Mode.FIXED, 0, amount);
            } else {
                int percent = percentDefault;
                try {
                    if (!text.isEmpty()) percent = Integer.parseInt(text);
                } catch (NumberFormatException ignored) {
                }
                return com.fixlist.utils.PayoutCalculator.RoleConfig.percent(percent);
            }
        }

        void saveTo(SharedPreferences prefs) {
            com.fixlist.utils.PayoutCalculator.RoleConfig config = currentConfig();
            SharedPreferences.Editor editor = prefs.edit().putBoolean(modeKey,
                    config.mode == com.fixlist.utils.PayoutCalculator.Mode.FIXED);
            if (config.mode == com.fixlist.utils.PayoutCalculator.Mode.FIXED) {
                editor.putFloat(amountKey, (float) config.fixedAmount);
            } else {
                editor.putInt(percentKey, config.percent);
            }
            editor.apply();
        }
    }

    /**
     * Собирает конфигурацию роли для PayoutCalculator из сохранённых настроек.
     * Используется при расчёте выплат (например, в отчёте по смене).
     */
    public static com.fixlist.utils.PayoutCalculator.RoleConfig readRoleConfig(SharedPreferences prefs,
            String percentKey, int percentDefault, String modeKey, String amountKey, double amountDefault) {
        boolean fixedMode = prefs.getBoolean(modeKey, false);
        if (fixedMode) {
            return new com.fixlist.utils.PayoutCalculator.RoleConfig(
                    com.fixlist.utils.PayoutCalculator.Mode.FIXED, 0, prefs.getFloat(amountKey, (float) amountDefault));
        }
        return com.fixlist.utils.PayoutCalculator.RoleConfig.percent(prefs.getInt(percentKey, percentDefault));
    }

    /**
     * Подписка на список сотрудников — храним как поле, чтобы подписаться ОДИН РАЗ
     * за всё время жизни экрана. Без этого при повторном вызове bindScreen() (после
     * смены языка, без пересоздания Activity) подписки накапливались бы на каждую
     * смену языка, и колбэк начал бы срабатывать по несколько раз подряд.
     */
    /** Подпись на карточке «PIN владельца»: задан или нет. */
    private void updateOwnerPinStatus() {
        TextView status = findViewById(R.id.text_owner_pin_status);
        if (status != null) status.setText(com.fixlist.ui.access.AccessUi.ownerPinStatus(this));
    }

    private LiveData<List<Employee>> employeesLiveData;
    private LiveData<List<com.fixlist.data.database.entity.OrderTemplate>> orderTemplatesLiveData;

    private void setupEmployees() {
        View btnEmployees = findViewById(R.id.btn_employees);
        btnEmployees.setOnClickListener(v -> showEmployeesDialog());
        textPayoutLastChange = findViewById(R.id.text_payout_last_change);
        updatePayoutLastChangeLabel();

        // Пункт 1/4: шаблоны заказов — счётчик обновляется живьём через LiveData,
        // с той же защитой от повторной подписки при пересборке экрана (bindScreen()),
        // что и у employeesLiveData чуть ниже. Раньше счётчик читался одноразовым
        // Thread-запросом, который к тому же гонялся с сохранением нового шаблона
        // (могла прочитаться версия ДО вставки) — отсюда и "Шаблонов: 0" сразу после
        // добавления, пока не перезайдёшь в Настройки.
        View btnOrderTemplates = findViewById(R.id.btn_order_templates);
        btnOrderTemplates.setOnClickListener(v -> showOrderTemplatesDialog());

        // PIN владельца: вход при запуске и смена пользователя
        findViewById(R.id.btn_owner_pin).setOnClickListener(v ->
                com.fixlist.ui.access.AccessUi.showOwnerPinSettings(this, this::updateOwnerPinStatus));
        updateOwnerPinStatus();

        // Редактор полей карточки заказа (скрыть, переименовать, добавить свои поля)
        findViewById(R.id.btn_profile_editor).setOnClickListener(v -> {
            if (!AccessManager.isOwner()) {
                Toast.makeText(this, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
                return;
            }
            startActivity(new android.content.Intent(this, com.fixlist.ui.settings.ProfileEditorActivity.class));
        });
        if (orderTemplatesLiveData == null) {
            orderTemplatesLiveData = AppDatabase.getInstance(this).orderTemplateDao().getAll();
            orderTemplatesLiveData.observe(this, this::updateOrderTemplatesStatusLabel);
        } else {
            updateOrderTemplatesStatusLabel(orderTemplatesLiveData.getValue());
        }

        if (employeesLiveData == null) {
            employeesLiveData = AppDatabase.getInstance(this).employeeDao().getAll();
            employeesLiveData.observe(this, this::updateEmployeesStatusLabel);
        } else {
            // Экран пересобран заново (сменился язык) — сразу подставляем уже
            // известные данные в свежую версию View, не дожидаясь следующего
            // реального изменения в базе.
            updateEmployeesStatusLabel(employeesLiveData.getValue());
        }
    }

    /** Обновляет краткую сводку под заголовком "Сотрудники" (список имён или "Не добавлены"). */
    private void updateEmployeesStatusLabel(List<Employee> employees) {
        TextView statusView = findViewById(R.id.text_employees_status);
        if (statusView == null) return;
        if (employees == null || employees.isEmpty()) {
            statusView.setText(R.string.employees_status_empty);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Employee e : employees) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getName());
            if (e.isManager()) sb.append(getString(R.string.employees_role_manager_short));
        }
        statusView.setText(sb.toString());
    }

    private void showEmployeesDialog() {
        if (!AccessManager.isOwner()) {
            Toast.makeText(this, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
            return;
        }
        LiveData<List<Employee>> liveData = AppDatabase.getInstance(this).employeeDao().getAll();
        liveData.observe(this, new Observer<List<Employee>>() {
            @Override
            public void onChanged(List<Employee> employees) {
                liveData.removeObserver(this);
                renderEmployeesDialog(employees);
            }
        });
    }

    private void renderEmployeesDialog(List<Employee> employees) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);

        LinearLayout employeesList = new LinearLayout(this);
        employeesList.setOrientation(LinearLayout.VERTICAL);
        root.addView(employeesList);

        TextView empty = new TextView(this);
        empty.setText(R.string.employees_empty);
        empty.setVisibility(employees == null || employees.isEmpty() ? View.VISIBLE : View.GONE);
        root.addView(empty);

        final AlertDialog[] dialogHolder = new AlertDialog[1];

        if (employees != null) {
            for (Employee employee : employees) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(0, pad / 4, 0, pad / 4);

                LinearLayout nameColumn = new LinearLayout(this);
                nameColumn.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                nameColumn.setLayoutParams(lp);

                TextView nameView = new TextView(this);
                nameView.setText(employee.getName());
                nameColumn.addView(nameView);

                TextView roleView = new TextView(this);
                String roleText = getString(employee.isManager()
                        ? R.string.employees_role_manager : R.string.employees_role_employee);
                if (employee.isAppAccess()) roleText += " · " + getString(R.string.employees_access_badge);
                roleView.setText(roleText);
                roleView.setTextSize(12);
                roleView.setTextColor(androidx.core.content.ContextCompat.getColor(this, android.R.color.darker_gray));
                nameColumn.addView(roleView);

                row.addView(nameColumn);

                // Доступ в приложение, права и PIN сотрудника (только у владельца)
                TextView btnAccess = new TextView(this);
                btnAccess.setText(R.string.employee_access_button);
                btnAccess.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.orange));
                btnAccess.setPadding(pad / 2, pad / 2, pad / 2, pad / 2);
                btnAccess.setOnClickListener(v -> com.fixlist.ui.access.EmployeeAccessDialog.show(
                        this, employee.getId(), () -> {
                            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                            showEmployeesDialog();   // список открывается заново, чтобы обновить пометки доступа
                        }));
                row.addView(btnAccess);

                android.widget.ImageView btnDelete = new android.widget.ImageView(this);
                btnDelete.setImageResource(android.R.drawable.ic_menu_delete);
                btnDelete.setOnClickListener(v -> {
                    // Удаляем сразу из списка и из БД — без ожидания закрытия диалога
                    employeesList.removeView(row);
                    empty.setVisibility(employeesList.getChildCount() == 0 ? View.VISIBLE : View.GONE);
                    final android.content.Context appCtx = getApplicationContext();
                    new Thread(() -> {
                        AppDatabase db = AppDatabase.getInstance(appCtx);
                        db.runInTransaction(() -> {
                            if (employee.getUuid() != null && !employee.getUuid().isEmpty()) {
                                db.syncTombstoneDao().insert(new com.fixlist.data.database.entity.SyncTombstone(
                                        com.fixlist.data.database.entity.SyncTombstone.TYPE_EMPLOYEE,
                                        employee.getUuid(), System.currentTimeMillis()));
                            }
                            db.employeeDao().delete(employee);
                        });
                    }).start();
                    savePayoutLastChangeTime();
                    Toast.makeText(this, R.string.employee_deleted, Toast.LENGTH_SHORT).show();
                });
                row.addView(btnDelete);

                employeesList.addView(row);
            }
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(scroll)
                .setPositiveButton(R.string.employees_add, (d, which) -> showAddEmployeeDialog())
                .create();
        dialogHolder[0] = dialog;
        dialog.setCustomTitle(createDialogTitleWithClose(getString(R.string.settings_employees), dialog));
        dialog.show();
    }

    private void showAddEmployeeDialog() {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad, pad / 2, pad, 0);

        EditText editName = new EditText(this);
        editName.setHint(R.string.employees_name_hint);
        form.addView(editName);

        android.widget.RadioGroup roleGroup = new android.widget.RadioGroup(this);
        roleGroup.setOrientation(android.widget.RadioGroup.HORIZONTAL);
        roleGroup.setPadding(0, pad / 2, 0, 0);

        android.widget.RadioButton radioEmployee = new android.widget.RadioButton(this);
        radioEmployee.setId(View.generateViewId());
        radioEmployee.setText(R.string.employees_role_employee);
        radioEmployee.setChecked(true);
        roleGroup.addView(radioEmployee);

        android.widget.RadioButton radioManager = new android.widget.RadioButton(this);
        radioManager.setId(View.generateViewId());
        radioManager.setText(R.string.employees_role_manager);
        android.widget.RadioGroup.LayoutParams managerParams = new android.widget.RadioGroup.LayoutParams(
                android.widget.RadioGroup.LayoutParams.WRAP_CONTENT,
                android.widget.RadioGroup.LayoutParams.WRAP_CONTENT);
        managerParams.leftMargin = (int) (24 * getResources().getDisplayMetrics().density);
        roleGroup.addView(radioManager, managerParams);

        form.addView(roleGroup);

        com.google.android.material.button.MaterialButton btnSave =
                new com.google.android.material.button.MaterialButton(this);
        btnSave.setText(R.string.cash_save);
        btnSave.setAllCaps(false);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveParams.gravity = android.view.Gravity.END;
        saveParams.topMargin = pad;
        btnSave.setLayoutParams(saveParams);
        form.addView(btnSave);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(form)
                .create();
        dialog.setCustomTitle(createDialogTitleWithClose(getString(R.string.employees_add), dialog,
                this::showEmployeesDialog));

        btnSave.setOnClickListener(v -> {
            String name = editName.getText().toString().trim();
            if (name.isEmpty()) return;
            String role = radioManager.isChecked() ? Employee.ROLE_MANAGER : Employee.ROLE_EMPLOYEE;
            new Thread(() -> AppDatabase.getInstance(this).employeeDao()
                    .insert(new Employee(name, role))).start();
            savePayoutLastChangeTime();
            Toast.makeText(this, R.string.employees_added, Toast.LENGTH_SHORT).show();
            dialog.dismiss();
            showEmployeesDialog();
        });

        dialog.show();
    }

    // ============================================================
    // Пункт 1: шаблоны заказов (частые услуги)
    // ============================================================

    /** Живое обновление счётчика шаблонов на карточке настроек через LiveData. */
    private void updateOrderTemplatesStatusLabel(List<com.fixlist.data.database.entity.OrderTemplate> templates) {
        TextView textStatus = findViewById(R.id.text_order_templates_status);
        if (textStatus == null) return;
        int count = templates != null ? templates.size() : 0;
        textStatus.setText(getString(R.string.order_templates_count, count));
    }

    private void showOrderTemplatesDialog() {
        if (!AccessManager.isOwner()) {
            Toast.makeText(this, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
            return;
        }
        LiveData<List<com.fixlist.data.database.entity.OrderTemplate>> liveData =
                AppDatabase.getInstance(this).orderTemplateDao().getAll();
        liveData.observe(this, new Observer<List<com.fixlist.data.database.entity.OrderTemplate>>() {
            @Override
            public void onChanged(List<com.fixlist.data.database.entity.OrderTemplate> templates) {
                liveData.removeObserver(this);
                renderOrderTemplatesDialog(templates);
            }
        });
    }

    private void renderOrderTemplatesDialog(List<com.fixlist.data.database.entity.OrderTemplate> templates) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);

        LinearLayout templatesList = new LinearLayout(this);
        templatesList.setOrientation(LinearLayout.VERTICAL);
        root.addView(templatesList);

        TextView empty = new TextView(this);
        empty.setText(R.string.order_templates_empty);
        empty.setVisibility(templates == null || templates.isEmpty() ? View.VISIBLE : View.GONE);
        root.addView(empty);

        if (templates != null) {
            for (com.fixlist.data.database.entity.OrderTemplate template : templates) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(0, pad / 4, 0, pad / 4);
                row.setClickable(true);
                row.setFocusable(true);
                row.setForeground(getDrawableFromAttr(android.R.attr.selectableItemBackground));

                LinearLayout nameColumn = new LinearLayout(this);
                nameColumn.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                nameColumn.setLayoutParams(lp);

                TextView nameView = new TextView(this);
                nameView.setText(template.getName());
                nameColumn.addView(nameView);

                TextView detailsView = new TextView(this);
                String details = (template.getDeviceType() != null && !template.getDeviceType().trim().isEmpty()
                        ? template.getDeviceType().trim() + " · " : "")
                        + String.format(Locale.getDefault(), "%.0f ₽", template.getWorkPrice());
                detailsView.setText(details);
                detailsView.setTextSize(12);
                detailsView.setTextColor(androidx.core.content.ContextCompat.getColor(this, android.R.color.darker_gray));
                nameColumn.addView(detailsView);

                row.addView(nameColumn);

                // Тап по строке — редактирование шаблона
                row.setOnClickListener(v -> showAddOrderTemplateDialog(template));

                android.widget.ImageView btnDelete = new android.widget.ImageView(this);
                btnDelete.setImageResource(android.R.drawable.ic_menu_delete);
                btnDelete.setOnClickListener(v -> {
                    templatesList.removeView(row);
                    empty.setVisibility(templatesList.getChildCount() == 0 ? View.VISIBLE : View.GONE);
                    final android.content.Context appCtx = getApplicationContext();
                    new Thread(() -> {
                        AppDatabase db = AppDatabase.getInstance(appCtx);
                        db.runInTransaction(() -> {
                            if (template.getUuid() != null && !template.getUuid().isEmpty()) {
                                db.syncTombstoneDao().insert(new com.fixlist.data.database.entity.SyncTombstone(
                                        com.fixlist.data.database.entity.SyncTombstone.TYPE_TEMPLATE,
                                        template.getUuid(), System.currentTimeMillis()));
                            }
                            db.orderTemplateDao().delete(template);
                        });
                    }).start();
                    // Счётчик на карточке настроек обновится сам через orderTemplatesLiveData.
                    Toast.makeText(this, R.string.order_template_deleted, Toast.LENGTH_SHORT).show();
                });
                row.addView(btnDelete);

                templatesList.addView(row);
            }
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(scroll)
                .setPositiveButton(R.string.order_templates_add, (d, which) -> showAddOrderTemplateDialog(null))
                .create();
        dialog.setCustomTitle(createDialogTitleWithClose(getString(R.string.settings_order_templates), dialog));
        dialog.show();
    }

    private android.graphics.drawable.Drawable getDrawableFromAttr(int attr) {
        android.util.TypedValue outValue = new android.util.TypedValue();
        getTheme().resolveAttribute(attr, outValue, true);
        return androidx.core.content.ContextCompat.getDrawable(this, outValue.resourceId);
    }

    private void showAddOrderTemplateDialog(@Nullable com.fixlist.data.database.entity.OrderTemplate existing) {
        boolean isEdit = existing != null;
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad, pad / 2, pad, 0);

        EditText editName = new EditText(this);
        editName.setHint(R.string.order_template_name_hint);
        if (isEdit) editName.setText(existing.getName());
        form.addView(editName);

        EditText editDevice = new EditText(this);
        editDevice.setHint(R.string.order_template_device_hint);
        if (isEdit) editDevice.setText(existing.getDeviceType());
        form.addView(editDevice);

        EditText editDescription = new EditText(this);
        editDescription.setHint(R.string.order_template_description_hint);
        if (isEdit) editDescription.setText(existing.getDescription());
        form.addView(editDescription);

        EditText editPrice = new EditText(this);
        editPrice.setHint(R.string.order_template_price_hint);
        editPrice.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (isEdit && existing.getWorkPrice() > 0) {
            editPrice.setText(formatAmountForInput(existing.getWorkPrice()));
        }
        form.addView(editPrice);

        com.google.android.material.button.MaterialButton btnSave =
                new com.google.android.material.button.MaterialButton(this);
        btnSave.setText(R.string.cash_save);
        btnSave.setAllCaps(false);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveParams.gravity = android.view.Gravity.END;
        saveParams.topMargin = pad;
        btnSave.setLayoutParams(saveParams);
        form.addView(btnSave);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(form)
                .create();
        dialog.setCustomTitle(createDialogTitleWithClose(
                getString(isEdit ? R.string.action_edit : R.string.order_templates_add), dialog,
                this::showOrderTemplatesDialog));

        btnSave.setOnClickListener(v -> {
            String name = editName.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(this, R.string.order_template_error_required, Toast.LENGTH_SHORT).show();
                return;
            }
            String device = editDevice.getText().toString().trim();
            String description = editDescription.getText().toString().trim();
            double price = 0;
            String priceText = editPrice.getText().toString().trim();
            if (!priceText.isEmpty()) {
                try { price = Double.parseDouble(priceText.replace(",", ".")); } catch (NumberFormatException ignored) {}
            }
            double finalPrice = price;

            // Баг (гонка состояний): раньше запись в БД запускалась в отдельном потоке
            // "и забывалась", а диалог сразу переоткрывался — из-за этого можно было
            // увидеть старые данные (например, "Шаблонов: 0" сразу после добавления).
            // Теперь переоткрываем список только ПОСЛЕ подтверждённого завершения записи.
            new Thread(() -> {
                if (isEdit) {
                    existing.setName(name);
                    existing.setDeviceType(device);
                    existing.setDescription(description);
                    existing.setWorkPrice(finalPrice);
                    existing.setUpdatedAt(System.currentTimeMillis());
                    AppDatabase.getInstance(this).orderTemplateDao().update(existing);
                } else {
                    AppDatabase.getInstance(this).orderTemplateDao()
                            .insert(new com.fixlist.data.database.entity.OrderTemplate(name, device, description, finalPrice));
                }
                runOnUiThread(() -> {
                    dialog.dismiss();
                    showOrderTemplatesDialog();
                });
            }).start();
        });

        dialog.show();
    }

    /** Форматирует сумму для предзаполнения поля ввода: без ".0" для целых чисел. */
    private static String formatAmountForInput(double amount) {
        if (amount == Math.rint(amount)) {
            return String.valueOf((long) amount);
        }
        return String.valueOf(amount);
    }

    private void setupAbout() {
        View layoutGithub = findViewById(R.id.layout_github);
        layoutGithub.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/Sergey-Log"));
            startActivity(intent);
        });

        MaterialButton btnAbout = findViewById(R.id.btn_about);
        btnAbout.setOnClickListener(v -> {
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            android.widget.TextView tv = new android.widget.TextView(this);

            tv.setText(getString(R.string.about_app_description));

            tv.setTextSize(13);
            tv.setPadding(48, 32, 48, 32);
            tv.setLineSpacing(4, 1);
            sv.addView(tv);

            new AlertDialog.Builder(this)
                    .setTitle(R.string.about_app_title)
                    .setView(sv)
                    .setPositiveButton(R.string.about_app_close, null)
                    .show();
        });

        // Пункт 5: политика конфиденциальности — та же кнопка, что "О приложении"
        MaterialButton btnPrivacyPolicy = findViewById(R.id.btn_privacy_policy);
        btnPrivacyPolicy.setOnClickListener(v -> {
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            android.widget.TextView tv = new android.widget.TextView(this);

            tv.setText(getString(R.string.privacy_policy_text));

            tv.setTextSize(13);
            tv.setPadding(48, 32, 48, 32);
            tv.setLineSpacing(4, 1);
            sv.addView(tv);

            new AlertDialog.Builder(this)
                    .setTitle(R.string.privacy_policy_title)
                    .setView(sv)
                    .setPositiveButton(R.string.about_app_close, null)
                    .setNeutralButton(R.string.privacy_policy_full_link, (d, w) -> openFullPrivacyPolicy())
                    .show();
        });
    }

    /**
     * Требование Google Play — публичная страница политики конфиденциальности
     * в интернете (не текст внутри приложения). Открывается в браузере.
     *
     * TODO(Sergey): замени URL на реальный адрес после публикации
     * privacy-policy.html (например, через GitHub Pages репозитория FixList —
     * тогда ссылка будет вида https://sergey-log.github.io/FixList/privacy-policy.html).
     */
    private static final String PRIVACY_POLICY_URL = "https://sergey-log.github.io/FixList/privacy-policy.html";

    private void openFullPrivacyPolicy() {
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(PRIVACY_POLICY_URL)));
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, R.string.no_browser_found, Toast.LENGTH_SHORT).show();
        }
    }

    private void registerLaunchers() {
        exportJsonLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        new Thread(() -> {
                            boolean ok = JsonExportHelper.exportToJson(this, uri);
                            runOnUiThread(() -> Toast.makeText(this,
                                    ok ? R.string.settings_backup_success : R.string.settings_backup_error,
                                    Toast.LENGTH_SHORT).show());
                        }).start();
                    }
                });
        importJsonLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        new Thread(() -> {
                            boolean ok = JsonImportHelper.importFromJson(this, uri);
                            runOnUiThread(() -> Toast.makeText(this,
                                    ok ? R.string.settings_import_json_success : R.string.settings_import_error,
                                    ok ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show());
                        }).start();
                    }
                });
    }

    private int bizKeyToIndex(String key) {
        for (int i = 0; i < businessKeys.length; i++) {
            if (businessKeys[i].equals(key)) return i;
        }
        return 0;
    }

    private String getStringSafe(SharedPreferences prefs, String key, String def) {
        try {
            return prefs.getString(key, def);
        } catch (ClassCastException e) {
            prefs.edit().remove(key).apply();
            return def;
        }
    }

    private void confirmOverwrite(Runnable onConfirm) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_overwrite_title)
                .setMessage(R.string.settings_overwrite_message)
                .setPositiveButton(R.string.settings_overwrite_continue, (d, which) -> onConfirm.run())
                .setNegativeButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .show();
    }

    private static final String KEY_LAST_SYNC = "last_sync_time";
    private static final String KEY_PAYOUT_LAST_CHANGE = "payout_last_change_time";
    private TextView textPayoutLastChange;

    private void updatePayoutLastChangeLabel() {
        if (textPayoutLastChange == null) return;
        long time = getSharedPreferences(PREFS, MODE_PRIVATE).getLong(KEY_PAYOUT_LAST_CHANGE, 0);
        if (time == 0) {
            textPayoutLastChange.setText(R.string.payout_last_change_never);
        } else {
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat(
                    "dd.MM.yyyy HH:mm", java.util.Locale.getDefault());
            textPayoutLastChange.setText(getString(R.string.payout_last_change, df.format(time)));
        }
    }

    private void savePayoutLastChangeTime() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putLong(KEY_PAYOUT_LAST_CHANGE, System.currentTimeMillis())
                .apply();
        updatePayoutLastChangeLabel();
    }

    private void updateLastSyncLabel() {
        long time = getSharedPreferences(PREFS, MODE_PRIVATE).getLong(KEY_LAST_SYNC, 0);
        if (time == 0) {
            textLastSync.setText(R.string.settings_last_sync_never);
        } else {
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat(
                    "dd.MM.yyyy HH:mm", java.util.Locale.getDefault());
            textLastSync.setText(getString(R.string.settings_last_sync, df.format(time)));
        }
    }

    private void saveLastSyncTime() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putLong(KEY_LAST_SYNC, System.currentTimeMillis())
                .apply();
        updateLastSyncLabel();
    }

    private void pullDataFromFirebase() {
        try {
            new FirebaseDataSync().pullAllData(this, new FirebaseDataSync.SyncCallback() {
                @Override
                public void onComplete() {
                    saveLastSyncTime();
                    Toast.makeText(SettingsActivity.this, R.string.settings_pull_success, Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onError(String msg) {
                    Toast.makeText(SettingsActivity.this,
                            getString(R.string.settings_pull_error, msg), Toast.LENGTH_LONG).show();
                }
            });
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.settings_sync_unavailable, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void syncProfileToFirebase() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String biz = com.fixlist.profile.BusinessTypes.normalize(
                getStringSafe(prefs, "business_type", "mobile_repair"));
        int theme = prefs.getInt("theme_mode", 2);
        int lang = prefs.getInt("language", 0);
        profileSync.saveProfile(biz, theme, lang);
        profileSync.savePayoutSettings(prefs);
        profileSync.saveBusinessProfiles(prefs);
    }

    private void loadProfileFromFirebaseAndApply() {
        profileSync.loadProfile(new FirebaseProfileSync.ProfileCallback() {
            @Override
            public void onLoaded(@Nullable String businessType, int themeMode, int language) {
                if (businessType == null) {
                    syncProfileToFirebase();
                    return;
                }
                SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
                prefs.edit()
                        .putString("business_type", com.fixlist.profile.BusinessTypes.normalize(businessType))
                        .putInt("theme_mode", themeMode)
                        .putInt("language", language)
                        .apply();
                profileSync.loadBusinessProfiles(prefs,
                        () -> profileSync.loadPayoutSettings(prefs, () -> recreate()));
            }

            @Override
            public void onError(@NonNull String message) {
                // Тихо игнорируем
            }
        });
    }
}