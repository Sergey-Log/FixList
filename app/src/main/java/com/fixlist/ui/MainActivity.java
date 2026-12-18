package com.fixlist.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.view.MenuItem;
import android.os.Bundle;
import android.view.View;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.widget.ViewPager2;
import com.fixlist.R;
import com.fixlist.profile.BusinessProfile;
import com.fixlist.profile.ProfileStore;
import com.fixlist.profile.Terms;
import com.fixlist.ui.orders.OrderFormBuilder;
import com.fixlist.ui.orders.OrdersFragment;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

public class MainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNavigation;
    private ViewPager2 viewPager;
    private FloatingActionButton btnSettings;
    private MaterialButton btnShiftReport;
    private MaterialButton btnHistory;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // ✅ Применяем тему ДО super.onCreate()
        applySavedTheme();
        applySavedLocale();
        super.onCreate(savedInstanceState);

        // Если онбординг ещё не пройден — отправляем туда
        SharedPreferences prefs = getSharedPreferences("fixlist_settings", MODE_PRIVATE);
        if (!prefs.getBoolean("onboarding_completed", false)) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        // Обработка Edge-to-Edge (системные бары)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Инициализация Views
        bottomNavigation = findViewById(R.id.bottom_navigation);
        viewPager = findViewById(R.id.view_pager);
        btnSettings = findViewById(R.id.btn_settings);
        btnShiftReport = findViewById(R.id.btn_shift_report);
        btnHistory = findViewById(R.id.btn_history);

        // Регистрация launcher для экспорта/импорта БД


        // Кнопка настроек → открывает SettingsActivity
        btnSettings.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        // Кнопка отчёта (только на вкладке Заказы)
        btnShiftReport.setOnClickListener(v -> {
            Fragment current = getSupportFragmentManager()
                    .findFragmentByTag("f" + viewPager.getCurrentItem());
            if (current instanceof OrdersFragment) {
                ((OrdersFragment) current).generateShiftReport();
            }
        });

        // Кнопка истории изменений (Склад / Клиенты)
        btnHistory.setOnClickListener(v -> {
            Fragment current = getSupportFragmentManager()
                    .findFragmentByTag("f" + viewPager.getCurrentItem());
            if (current instanceof HistoryLogHost) {
                ((HistoryLogHost) current).showHistoryDialog();
            }
        });

        // Настройка ViewPager2
        setupViewPager();

        // Синхронизация BottomNavigation с ViewPager2
        setupBottomNavigation();
        setupViewPagerSync();
        applyTerms();
        setupAccess();

        // Устанавливаем начальную вкладку
        if (savedInstanceState == null) {
            bottomNavigation.setSelectedItemId(R.id.nav_orders);
        }

        maybeShowWelcomeTip(prefs);

        // Тихо обновляем кэш статуса блокировки аккаунта (для премиум-функций)
        com.fixlist.utils.PremiumAccessGate.refreshBlockedStatus(this);

        // Проверяем, не вышла ли новая версия (не чаще раза в сутки — троттлинг внутри)
        com.fixlist.utils.UpdateChecker.checkForUpdate(this, false, this::showUpdateDialog);
    }

    /** Показывает диалог о доступном обновлении со ссылкой, которая открывается в браузере. */
    private void showUpdateDialog(String versionName, String updateUrl, String changelog) {
        // Firebase отвечает асинхронно — к этому моменту экран мог уже закрыться/пересоздаться.
        if (isFinishing() || isDestroyed()) return;
        String message = (versionName != null && !versionName.isEmpty())
                ? getString(R.string.update_dialog_message_versioned, versionName)
                : getString(R.string.update_dialog_message_plain);
        if (changelog != null && !changelog.trim().isEmpty()) {
            message += "\n\n" + changelog.trim();
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.update_dialog_title)
                .setMessage(message)
                .setPositiveButton(R.string.update_dialog_button, (d, which) -> {
                    Intent browserIntent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(updateUrl));
                    startActivity(browserIntent);
                })
                .setNegativeButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .show();
    }

    /** Показывает приветственную подсказку один раз — сразу после завершения онбординга. */
    private void maybeShowWelcomeTip(SharedPreferences prefs) {
        if (prefs.getBoolean("welcome_tip_shown", false)) return;
        prefs.edit().putBoolean("welcome_tip_shown", true).apply();
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.onboarding_popup_title)
                .setMessage(R.string.onboarding_popup_message)
                .setPositiveButton(R.string.onboarding_popup_btn, null)
                .setCancelable(false)
                .show();
    }

    /**
     * Настройка ViewPager2 с адаптером для трёх вкладок.
     */
    private void setupViewPager() {
        MainPagerAdapter adapter = new MainPagerAdapter(this);
        viewPager.setAdapter(adapter);

        // Включаем свайп (по умолчанию true)
        viewPager.setUserInputEnabled(true);
    }

    /**
     * Связывает BottomNavigation с ViewPager2.
     * Нажатие на иконку → переключает страницу.
     */
    /**
     * Вход при запуске: если включён PIN владельца или есть сотрудники с доступом, до входа содержимое
     * скрыто и показан выбор пользователя с PIN. Иначе приложение открывается как раньше, от имени владельца.
     */
    private void setupAccess() {
        final View root = findViewById(R.id.main);
        final View switchUser = findViewById(R.id.btn_switch_user);
        switchUser.setOnClickListener(v -> com.fixlist.ui.access.AccessUi.switchUser(this, this::recreate));
        if (!com.fixlist.access.AccessManager.isLoggedIn()) root.setVisibility(View.INVISIBLE);
        com.fixlist.ui.access.AccessUi.requireLogin(this, () -> {
            root.setVisibility(View.VISIBLE);
            com.fixlist.ui.access.AccessUi.refreshSwitchButton(this, switchUser);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Владелец мог переименовать вкладки в редакторе профиля (Настройки → Поля карточки заказа).
        applyTerms();
        // ...и включить или выключить вход по PIN в настройках.
        if (com.fixlist.access.AccessManager.isLoggedIn()) {
            com.fixlist.ui.access.AccessUi.refreshSwitchButton(this, findViewById(R.id.btn_switch_user));
        }
    }

    /** Подставляет названия вкладок «Заказы» и «Клиенты» из профиля бизнеса. */
    private void applyTerms() {
        if (bottomNavigation == null) return;   // onCreate мог завершиться раньше (например, переход на онбординг)
        BusinessProfile profile = ProfileStore.load(getSharedPreferences(ProfileStore.PREFS_NAME, MODE_PRIVATE));
        String lang = OrderFormBuilder.detectLang(this);
        MenuItem orders = bottomNavigation.getMenu().findItem(R.id.nav_orders);
        if (orders != null) orders.setTitle(Terms.resolve(this, profile, Terms.ORDERS, lang));
        MenuItem clients = bottomNavigation.getMenu().findItem(R.id.nav_clients);
        if (clients != null) clients.setTitle(Terms.resolve(this, profile, Terms.CLIENTS, lang));
    }

    private void setupBottomNavigation() {
        bottomNavigation.setOnItemSelectedListener(item -> {
            int position;
            int id = item.getItemId();
            if (id == R.id.nav_warehouse) {
                position = 0;
                btnShiftReport.setVisibility(View.GONE);
                btnHistory.setVisibility(View.VISIBLE);
            } else if (id == R.id.nav_orders) {
                position = 1;
                btnShiftReport.setVisibility(View.VISIBLE);
                btnHistory.setVisibility(View.GONE);
            } else if (id == R.id.nav_clients) {
                position = 2;
                btnShiftReport.setVisibility(View.GONE);
                btnHistory.setVisibility(View.VISIBLE);
            } else {
                return false;
            }

            // Переключаем страницу с анимацией
            viewPager.setCurrentItem(position, true);
            return true;
        });
    }

    /**
     * Синхронизирует BottomNavigation со свайпом ViewPager2.
     * При свайпе страницы → подсвечивается нужная иконка.
     */
    private void setupViewPagerSync() {
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                int id;
                switch (position) {
                    case 0:
                        id = R.id.nav_warehouse;
                        btnShiftReport.setVisibility(View.GONE);
                        btnHistory.setVisibility(View.VISIBLE);
                        break;
                    case 1:
                        id = R.id.nav_orders;
                        btnShiftReport.setVisibility(View.VISIBLE);
                        btnHistory.setVisibility(View.GONE);
                        break;
                    case 2:
                        id = R.id.nav_clients;
                        btnShiftReport.setVisibility(View.GONE);
                        btnHistory.setVisibility(View.VISIBLE);
                        break;
                    default:
                        id = R.id.nav_warehouse;
                }
                // Обновляем выделение в BottomNavigation
                bottomNavigation.setSelectedItemId(id);
            }
        });
    }

    /**
     * Применяет сохранённую тему при запуске.
     */
    private void applySavedTheme() {
        SharedPreferences prefs = getSharedPreferences("fixlist_settings", MODE_PRIVATE);
        int mode = prefs.getInt("theme_mode", 2);
        int nightMode;
        if (mode == 0) {
            nightMode = AppCompatDelegate.MODE_NIGHT_NO;
        } else if (mode == 1) {
            nightMode = AppCompatDelegate.MODE_NIGHT_YES;
        } else {
            nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
        AppCompatDelegate.setDefaultNightMode(nightMode);
    }

    private void applySavedLocale() {
        SharedPreferences prefs = getSharedPreferences("fixlist_settings", MODE_PRIVATE);
        com.fixlist.utils.LocaleHelper.applyLanguage(prefs.getInt("language", 0));
    }

}