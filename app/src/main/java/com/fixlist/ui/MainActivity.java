package com.fixlist.ui;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.MenuItem;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.widget.ViewPager2;
import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.access.AccessPolicy;
import com.fixlist.access.AccessUser;
import com.fixlist.access.Permission;
import com.fixlist.profile.BusinessProfile;
import com.fixlist.profile.ProfileStore;
import com.fixlist.profile.Terms;
import com.fixlist.ui.clients.ClientsFragment;
import com.fixlist.ui.orders.OrderFormBuilder;
import com.fixlist.ui.orders.OrdersFragment;
import com.fixlist.ui.parts.PartsFragment;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;

public class MainActivity extends AppCompatActivity {

    private static final float ENTRANCE_SHIFT_DP = 20f;
    private static final long ENTRANCE_STAGGER_MS = 80L;
    private static final long ENTRANCE_DURATION_MS = 380L;

    private View topBar;
    private View actionBar;
    private TextView tvHeaderTitle;
    private BottomNavigationView bottomNavigation;
    private ViewPager2 viewPager;
    private ImageButton btnSettings;
    private MaterialButton btnShiftReport;
    private MaterialButton btnHistory;
    private androidx.appcompat.app.AlertDialog noSectionsDialog;
    private boolean pendingEntranceAnimation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Применяем тему и язык ДО super.onCreate()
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

        pendingEntranceAnimation = (savedInstanceState == null);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        // Обработка Edge-to-Edge (системные бары)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Инициализация Views
        topBar = findViewById(R.id.top_bar);
        actionBar = findViewById(R.id.action_bar);
        tvHeaderTitle = findViewById(R.id.tv_header_title);
        bottomNavigation = findViewById(R.id.bottom_navigation);
        viewPager = findViewById(R.id.view_pager);
        btnSettings = findViewById(R.id.btn_settings);
        btnShiftReport = findViewById(R.id.btn_shift_report);
        btnHistory = findViewById(R.id.btn_history);

        // Кнопка настроек → открывает SettingsActivity
        btnSettings.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        // Кнопка отчёта (только на вкладке Заказы при наличии права REPORTS)
        btnShiftReport.setOnClickListener(v -> {
            if (!AccessManager.can(Permission.REPORTS)) {
                android.widget.Toast.makeText(this, R.string.access_no_permission, android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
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

        // Включаем свайп (по умолчанию true; далее ограничивается в applyAccessPermissions)
        viewPager.setUserInputEnabled(true);
    }

    /**
     * Вход при запуске: если включён PIN владельца или есть сотрудники с доступом, до входа содержимое
     * скрыто и показан выбор пользователя с PIN. Иначе приложение открывается как раньше, от имени владельца.
     */
    private void setupAccess() {
        final View root = findViewById(R.id.main);
        final View switchUser = findViewById(R.id.btn_switch_user);
        switchUser.setOnClickListener(v -> com.fixlist.ui.access.AccessUi.switchUser(this, this::recreate));
        if (!AccessManager.isLoggedIn()) root.setVisibility(View.INVISIBLE);
        com.fixlist.ui.access.AccessUi.requireLogin(this, () -> {
            root.setVisibility(View.VISIBLE);
            com.fixlist.ui.access.AccessUi.refreshSwitchButton(this, switchUser);
            applyAccessPermissions();
            runEntranceAnimationIfNeeded();
        });
    }

    /**
     * Плавное поочерёдное появление шапки, контента и нижней навигации при холодном запуске.
     * Уважает системные настройки анимаций (ANIMATOR_DURATION_SCALE / areAnimatorsEnabled).
     */
    private void runEntranceAnimationIfNeeded() {
        if (!pendingEntranceAnimation) return;
        pendingEntranceAnimation = false;
        if (!areSystemAnimationsEnabled()) return;

        float shiftPx = ENTRANCE_SHIFT_DP * getResources().getDisplayMetrics().density;
        DecelerateInterpolator interpolator = new DecelerateInterpolator();
        View[] targets = new View[] { topBar, viewPager, bottomNavigation };
        int step = 0;
        for (View target : targets) {
            if (target == null || target.getVisibility() != View.VISIBLE) continue;
            target.animate().cancel();
            target.setAlpha(0f);
            target.setTranslationY(shiftPx);
            target.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(step * ENTRANCE_STAGGER_MS)
                    .setDuration(ENTRANCE_DURATION_MS)
                    .setInterpolator(interpolator)
                    .withEndAction(() -> {
                        target.setAlpha(1f);
                        target.setTranslationY(0f);
                    })
                    .start();
            step++;
        }
    }

    /** Проверяет, включены ли системные анимации устройства. */
    private boolean areSystemAnimationsEnabled() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            return false;
        }
        float scale = Settings.Global.getFloat(
                getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        return scale > 0f;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Владелец мог переименовать вкладки, сменить профиль бизнеса или выключить склад в настройках.
        applyTerms();
        // ...и включить или выключить вход по PIN в настройках.
        if (AccessManager.isLoggedIn()) {
            com.fixlist.ui.access.AccessUi.refreshSwitchButton(this, findViewById(R.id.btn_switch_user));
            applyAccessPermissions();
        }
    }

    /** Читает активный профиль бизнеса из SharedPreferences. */
    private BusinessProfile loadActiveProfile() {
        return ProfileStore.load(getSharedPreferences(ProfileStore.PREFS_NAME, MODE_PRIVATE));
    }

    /** Включён ли модуль «Склад» в активном профиле бизнеса. */
    private boolean isStockEnabled() {
        return loadActiveProfile().useStock;
    }

    /** Применяет права текущего пользователя и флаг useStock ко вкладкам, свайпу, кнопкам и фрагментам. */
    private void applyAccessPermissions() {
        if (bottomNavigation == null || viewPager == null) return;
        AccessUser user = AccessManager.current();
        boolean useStock = isStockEnabled();

        MenuItem warehouseItem = bottomNavigation.getMenu().findItem(R.id.nav_warehouse);
        if (warehouseItem != null) {
            warehouseItem.setVisible(AccessPolicy.isTabAllowed(user, AccessPolicy.TAB_WAREHOUSE, useStock));
        }
        MenuItem ordersItem = bottomNavigation.getMenu().findItem(R.id.nav_orders);
        if (ordersItem != null) {
            ordersItem.setVisible(AccessPolicy.isTabAllowed(user, AccessPolicy.TAB_ORDERS, useStock));
        }
        MenuItem clientsItem = bottomNavigation.getMenu().findItem(R.id.nav_clients);
        if (clientsItem != null) {
            clientsItem.setVisible(AccessPolicy.isTabAllowed(user, AccessPolicy.TAB_CLIENTS, useStock));
        }

        int firstAllowed = AccessPolicy.firstAllowedTab(user, useStock);
        if (firstAllowed < 0) {
            viewPager.setVisibility(View.GONE);
            bottomNavigation.setVisibility(View.GONE);
            if (actionBar != null) actionBar.setVisibility(View.GONE);
            btnShiftReport.setVisibility(View.GONE);
            btnHistory.setVisibility(View.GONE);
            showNoSectionsDialog();
            return;
        }

        if (noSectionsDialog != null && noSectionsDialog.isShowing()) {
            noSectionsDialog.dismiss();
        }
        viewPager.setVisibility(View.VISIBLE);
        bottomNavigation.setVisibility(View.VISIBLE);
        // Свайп оставляем только если открыты все три раздела, чтобы свайпом нельзя было попасть на скрытую вкладку.
        viewPager.setUserInputEnabled(AccessPolicy.allTabsAllowed(user, useStock));

        int currentPos = viewPager.getCurrentItem();
        if (!AccessPolicy.isTabAllowed(user, currentPos, useStock)) {
            currentPos = firstAllowed;
            viewPager.setCurrentItem(currentPos, false);
            bottomNavigation.setSelectedItemId(menuIdForPosition(currentPos));
        }
        updateTopBarButtons(currentPos);
        refreshFragmentPermissions();
    }

    private void showNoSectionsDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (noSectionsDialog != null && noSectionsDialog.isShowing()) return;
        noSectionsDialog = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.access_no_sections_title)
                .setMessage(R.string.access_no_sections_message)
                .setCancelable(false)
                .setPositiveButton(R.string.access_switch_user, (d, which) ->
                        com.fixlist.ui.access.AccessUi.switchUser(this, this::recreate))
                .create();
        noSectionsDialog.show();
    }

    private void refreshFragmentPermissions() {
        for (int i = 0; i < 3; i++) {
            Fragment f = getSupportFragmentManager().findFragmentByTag("f" + i);
            if (f instanceof PartsFragment) ((PartsFragment) f).applyPermissions();
            else if (f instanceof OrdersFragment) ((OrdersFragment) f).applyPermissions();
            else if (f instanceof ClientsFragment) ((ClientsFragment) f).applyPermissions();
        }
    }

    private void updateTopBarButtons(int position) {
        if (position == AccessPolicy.TAB_ORDERS) {
            boolean showReport = AccessManager.can(Permission.REPORTS);
            btnShiftReport.setVisibility(showReport ? View.VISIBLE : View.GONE);
            btnHistory.setVisibility(View.GONE);
            if (actionBar != null) actionBar.setVisibility(showReport ? View.VISIBLE : View.GONE);
        } else {
            btnShiftReport.setVisibility(View.GONE);
            btnHistory.setVisibility(View.VISIBLE);
            if (actionBar != null) actionBar.setVisibility(View.VISIBLE);
        }
    }

    private static int menuIdForPosition(int position) {
        switch (position) {
            case AccessPolicy.TAB_WAREHOUSE: return R.id.nav_warehouse;
            case AccessPolicy.TAB_ORDERS:    return R.id.nav_orders;
            case AccessPolicy.TAB_CLIENTS:   return R.id.nav_clients;
            default:                         return R.id.nav_warehouse;
        }
    }

    /** Подставляет названия вкладок «Склад», «Заказы», «Клиенты» и заголовок шапки из профиля бизнеса. */
    private void applyTerms() {
        if (bottomNavigation == null) return;   // onCreate мог завершиться раньше (например, переход на онбординг)
        BusinessProfile profile = loadActiveProfile();
        String lang = OrderFormBuilder.detectLang(this);

        MenuItem warehouse = bottomNavigation.getMenu().findItem(R.id.nav_warehouse);
        if (warehouse != null) warehouse.setTitle(Terms.resolve(this, profile, Terms.STOCK, lang));
        MenuItem orders = bottomNavigation.getMenu().findItem(R.id.nav_orders);
        if (orders != null) orders.setTitle(Terms.resolve(this, profile, Terms.ORDERS, lang));
        MenuItem clients = bottomNavigation.getMenu().findItem(R.id.nav_clients);
        if (clients != null) clients.setTitle(Terms.resolve(this, profile, Terms.CLIENTS, lang));

        if (tvHeaderTitle != null) {
            String name = profile.displayName(lang);
            String emoji = profile.emoji != null ? profile.emoji.trim() : "";
            String title;
            if (!name.isEmpty()) {
                title = !emoji.isEmpty() ? (emoji + " " + name) : name;
            } else {
                title = getString(R.string.app_name);
            }
            tvHeaderTitle.setText(title);
        }
    }

    /**
     * Связывает BottomNavigation с ViewPager2.
     * Нажатие на вкладку → переключает страницу (если вкладка разрешена).
     */
    private void setupBottomNavigation() {
        bottomNavigation.setOnItemSelectedListener(item -> {
            int position;
            int id = item.getItemId();
            if (id == R.id.nav_warehouse) {
                position = AccessPolicy.TAB_WAREHOUSE;
            } else if (id == R.id.nav_orders) {
                position = AccessPolicy.TAB_ORDERS;
            } else if (id == R.id.nav_clients) {
                position = AccessPolicy.TAB_CLIENTS;
            } else {
                return false;
            }
            boolean useStock = isStockEnabled();
            if (position == AccessPolicy.TAB_WAREHOUSE && !useStock) {
                return false;
            }
            if (AccessManager.isLoggedIn()
                    && !AccessPolicy.isTabAllowed(AccessManager.current(), position, useStock)) {
                return false;
            }
            updateTopBarButtons(position);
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
                boolean useStock = isStockEnabled();
                if (AccessManager.isLoggedIn()
                        && !AccessPolicy.isTabAllowed(AccessManager.current(), position, useStock)) {
                    int fallback = AccessPolicy.firstAllowedTab(AccessManager.current(), useStock);
                    if (fallback >= 0) viewPager.setCurrentItem(fallback, false);
                    return;
                }
                updateTopBarButtons(position);
                // Обновляем выделение в BottomNavigation
                bottomNavigation.setSelectedItemId(menuIdForPosition(position));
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
