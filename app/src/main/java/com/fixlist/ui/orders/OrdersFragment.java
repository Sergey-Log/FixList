package com.fixlist.ui.orders;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SearchView;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.access.Permission;
import com.fixlist.data.database.entity.CashOperation;
import com.fixlist.data.database.entity.Client;
import com.fixlist.data.database.entity.Employee;
import com.fixlist.data.database.entity.Order;
import com.fixlist.profile.BusinessProfile;
import com.fixlist.profile.FieldDef;
import com.fixlist.profile.OrderFieldCodec;
import com.fixlist.profile.OrderStatuses;
import com.fixlist.profile.ProfileStore;
import com.fixlist.profile.StatusDef;
import com.fixlist.profile.Terms;
import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.data.database.model.OrderWithItems;
import com.fixlist.utils.HistoryLogger;
import com.fixlist.utils.PhoneNumberFormatter;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import android.content.Intent;
import android.net.Uri;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Экран списка заказов.
 */
public class OrdersFragment extends Fragment {

    private OrderViewModel viewModel;

    // Лаунчер выбора фото из галереи — должен регистрироваться в начале жизненного цикла фрагмента
    private androidx.activity.result.ActivityResultLauncher<String> photoPickerLauncher;
    // Пункт (упрощение фото): единый список фото заказа — без деления на
    // "основное"/"дополнительные" в UI. Первый элемент при сохранении уходит
    // в Order.photoPath, остальные — в Order.extraPhotoPaths.
    private final List<String> pendingPhotos = new ArrayList<>();
    private List<String> originalPhotosAtDialogOpen = new ArrayList<>();
    private Runnable onPhotosChanged;

    private RecyclerView recyclerView;
    private OrderAdapter adapter;
    private ExtendedFloatingActionButton fabAddOrder;
    private TextView emptyStateText;
    private SearchView searchView;

    // Поля статистики
    private View layoutStats;
    private View dividerStatCash;
    private TextView statTotalOrders;
    private TextView statTotalAmount;
    private TextView statReady;
    private TextView statProfit;
    private TextView statCash;
    private double currentPaidTotal = 0;
    private double currentCashOpsNet = 0; // пополнения минус изъятия

    private List<OrderWithItems> allOrders = new ArrayList<>();
    /** null = сортировка по умолчанию (как из БД: выданные и оплаченные — вниз, остальные по дате). */
    private String currentSortMode = null;
    /** Активный фильтр чипами: all, active, ready, overdue, unpaid. */
    private String currentFilterMode = "all";
    private String pendingExportReport = null;
    private ActivityResultLauncher<Intent> exportReportLauncher;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_orders, container, false);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        photoPickerLauncher = registerForActivityResult(
                new androidx.activity.result.contract.ActivityResultContracts.GetMultipleContents(),
                uris -> {
                    if (uris == null || uris.isEmpty()) return;
                    // Пункт 1: выбор сразу нескольких фото за одно действие — раньше
                    // GetContent() позволял выбрать только один файл за раз, и добавить
                    // несколько фото можно было только повторными нажатиями кнопки.
                    for (android.net.Uri uri : uris) {
                        String localPath = com.fixlist.utils.PhotoStorageHelper
                                .copyToLocalStorage(requireContext(), uri);
                        if (localPath == null) {
                            Toast.makeText(requireContext(), R.string.error_photo_save_failed, Toast.LENGTH_SHORT).show();
                            continue;
                        }
                        pendingPhotos.add(localPath);
                    }
                    if (onPhotosChanged != null) onPhotosChanged.run();
                }
        );
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        exportReportLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == android.app.Activity.RESULT_OK
                            && result.getData() != null
                            && pendingExportReport != null) {
                        Uri uri = result.getData().getData();
                        try (OutputStream os = requireContext().getContentResolver().openOutputStream(uri)) {
                            if (os != null) {
                                os.write(pendingExportReport.getBytes("UTF-8"));
                                os.flush();
                                Toast.makeText(requireContext(), R.string.order_report_saved, Toast.LENGTH_SHORT).show();
                            }
                        } catch (IOException e) {
                            Toast.makeText(requireContext(), getString(R.string.order_save_error_detailed, e.getMessage()), Toast.LENGTH_LONG).show();
                        } finally {
                            pendingExportReport = null;
                        }
                    }
                }
        );

        recyclerView = view.findViewById(R.id.recycler_orders);
        fabAddOrder = view.findViewById(R.id.fab_add_order);
        emptyStateText = view.findViewById(R.id.text_orders_empty);
        searchView = view.findViewById(R.id.search_view_orders);
        ImageButton btnSortOrders = view.findViewById(R.id.btn_sort_orders);
        btnSortOrders.setOnClickListener(this::showSortMenu);

        statTotalOrders = view.findViewById(R.id.stat_total_orders);
        statTotalAmount = view.findViewById(R.id.stat_total_amount);
        statReady = view.findViewById(R.id.stat_ready);
        statProfit = view.findViewById(R.id.stat_profit);
        statCash = view.findViewById(R.id.stat_cash);
        dividerStatCash = view.findViewById(R.id.divider_stat_cash);
        layoutStats = view.findViewById(R.id.layout_stats);

        setupRecyclerView();
        setupViewModel();
        setupFab();
        setupSearch();
        setupOrderFilters(view);
        setupShiftReportButton(view);
        applyPermissions();
    }

    private void setupOrderFilters(View view) {
        com.google.android.material.chip.ChipGroup group = view.findViewById(R.id.chip_group_order_filter);
        if (group == null) return;
        group.setOnCheckedStateChangeListener((g, checkedIds) -> {
            int id = checkedIds.isEmpty() ? R.id.chip_orders_all : checkedIds.get(0);
            if (id == R.id.chip_orders_active) currentFilterMode = "active";
            else if (id == R.id.chip_orders_ready) currentFilterMode = "ready";
            else if (id == R.id.chip_orders_overdue) currentFilterMode = "overdue";
            else if (id == R.id.chip_orders_unpaid) currentFilterMode = "unpaid";
            else currentFilterMode = "all";
            refreshOrdersList();
        });
    }

    private void refreshOrdersList() {
        String query = searchView != null && searchView.getQuery() != null
                ? searchView.getQuery().toString() : "";
        filterOrders(query);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (adapter != null) {
            adapter.setBusinessProfile(loadActiveProfile());
        }
        applyPermissions();
    }

    /** Применяет права текущего пользователя к кнопке создания заказа и блоку кассы. */
    public void applyPermissions() {
        if (fabAddOrder != null) {
            fabAddOrder.setVisibility(AccessManager.can(Permission.ORDERS_CREATE) ? View.VISIBLE : View.GONE);
        }
        boolean canViewCash = AccessManager.can(Permission.CASH_VIEW);
        if (statCash != null) statCash.setVisibility(canViewCash ? View.VISIBLE : View.GONE);
        if (dividerStatCash != null) dividerStatCash.setVisibility(canViewCash ? View.VISIBLE : View.GONE);
        if (layoutStats != null) {
            if (canViewCash) {
                layoutStats.setClickable(true);
                layoutStats.setOnClickListener(v -> showCashDialog());
            } else {
                layoutStats.setOnClickListener(null);
                layoutStats.setClickable(false);
            }
        }
    }

    public void generateShiftReport() {
        if (!AccessManager.can(Permission.REPORTS)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            new ShiftPeriodDialog(requireContext(), (startTime, endTime) -> {
                generateShiftReport(startTime, endTime);
            }).show();
        } catch (Exception e) {
            Toast.makeText(requireContext(), getString(R.string.error_generic, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void setupShiftReportButton(View view) {
        MaterialButton btnShiftReport = view.findViewById(R.id.btn_shift_report);
        if (btnShiftReport == null) {
            return;
        }
        btnShiftReport.setOnClickListener(v -> {
            if (!AccessManager.can(Permission.REPORTS)) {
                Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                new ShiftPeriodDialog(requireContext(), (startTime, endTime) -> {
                    generateShiftReport(startTime, endTime);
                }).show();
            } catch (Exception e) {
                Toast.makeText(requireContext(), getString(R.string.error_generic, e.getMessage()), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void generateShiftReport(long startTime, long endTime) {
        List<OrderWithItems> filteredOrders = new ArrayList<>();
        for (OrderWithItems order : allOrders) {
            if (order != null && order.order != null) {
                long orderTime = order.order.getCreatedAt();
                if (orderTime >= startTime && orderTime <= endTime) {
                    filteredOrders.add(order);
                }
            }
        }

        double totalRevenue = 0;
        for (OrderWithItems order : filteredOrders) {
            totalRevenue += order.getTotalPrice();
        }

        // Пункт: данные для диаграммы «Выручка по дням» — группируем по дате приёмки.
        java.util.TreeMap<String, Float> revenueByDaySorted = new java.util.TreeMap<>();
        SimpleDateFormat dayKeyFormat = new SimpleDateFormat("yyyyMMdd", Locale.getDefault());
        SimpleDateFormat dayLabelFormat = new SimpleDateFormat("dd.MM", Locale.getDefault());
        java.util.Map<String, String> dayKeyToLabel = new java.util.HashMap<>();
        for (OrderWithItems order : filteredOrders) {
            Date created = new Date(order.order.getCreatedAt());
            String key = dayKeyFormat.format(created);
            dayKeyToLabel.put(key, dayLabelFormat.format(created));
            float current = revenueByDaySorted.containsKey(key) ? revenueByDaySorted.get(key) : 0f;
            revenueByDaySorted.put(key, current + (float) order.getTotalPrice());
        }
        java.util.List<String> revenueDayLabels = new java.util.ArrayList<>();
        java.util.List<Float> revenueDayValues = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, Float> entry : revenueByDaySorted.entrySet()) {
            revenueDayLabels.add(dayKeyToLabel.get(entry.getKey()));
            revenueDayValues.add(entry.getValue());
        }

        // Пункт: данные для диаграммы «Заказы по статусам».
        BusinessProfile statusProfile = loadActiveProfile();
        String statusLang = OrderFormBuilder.detectLang(requireContext());
        int[] statusCounts = new int[5];
        for (OrderWithItems order : filteredOrders) {
            int status = order.order.getStatus();
            if (status >= 0 && status < statusCounts.length) statusCounts[status]++;
        }
        java.util.List<String> statusLabels = new java.util.ArrayList<>();
        java.util.List<Float> statusValues = new java.util.ArrayList<>();
        java.util.List<Integer> statusColors = new java.util.ArrayList<>();
        for (int status = 0; status < statusCounts.length; status++) {
            if (statusCounts[status] <= 0) continue;
            statusLabels.add(OrderStatuses.resolveLabel(requireContext(), statusProfile, status, statusLang));
            statusValues.add((float) statusCounts[status]);
            statusColors.add(OrderStatuses.resolveColor(requireContext(), statusProfile, status));
        }

        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.shift_report_header)).append("\n\n");
        sb.append(getString(R.string.shift_report_period, formatTime(startTime), formatTime(endTime))).append("\n\n");
        sb.append(getString(R.string.shift_report_stats_title)).append("\n");
        sb.append(getString(R.string.shift_report_total_orders, filteredOrders.size())).append("\n");
        sb.append(getString(R.string.shift_report_revenue, String.format("%.0f ₽", totalRevenue))).append("\n\n");

        sb.append(getString(R.string.shift_report_orders_title)).append("\n");
        for (OrderWithItems order : filteredOrders) {
            sb.append(getString(R.string.shift_report_order_line,
                    order.order.getId(),
                    order.order.getClientName(),
                    String.format("%.0f ₽", order.getTotalPrice()))).append("\n");
            // Пункт 3: дата приёмки (создания) заказа
            sb.append(getString(R.string.shift_report_order_created, formatTime(order.order.getCreatedAt()))).append("\n");
            // Пункт 10: дата последней смены статуса заказа
            sb.append(getString(R.string.shift_report_order_status_changed,
                    OrderStatuses.resolveLabel(requireContext(), statusProfile, order.order.getStatus(), statusLang),
                    formatTime(order.order.getStatusChangedAt()))).append("\n");
            String problem = order.order.getProblem();
            if (problem != null && !problem.trim().isEmpty()) {
                sb.append(getString(R.string.shift_report_order_problem, problem.trim())).append("\n");
            }
        }

        // Раздел «Выплаты» строится асинхронно — нужны сотрудники из БД (только при наличии права PAYOUTS_VIEW)
        final boolean canViewPayouts = AccessManager.can(Permission.PAYOUTS_VIEW);
        final Context appCtx = requireContext().getApplicationContext();
        new Thread(() -> {
            StringBuilder payoutSb = new StringBuilder();
            java.util.List<String> payoutLabels = new java.util.ArrayList<>();
            java.util.List<Float> payoutValues = new java.util.ArrayList<>();

            if (canViewPayouts) {
                java.util.List<com.fixlist.data.database.entity.Employee> employees =
                        com.fixlist.data.database.AppDatabase.getInstance(appCtx)
                                .employeeDao().getAllSync();
                java.util.Map<Integer, String> idToName = new java.util.HashMap<>();
                for (com.fixlist.data.database.entity.Employee e : employees) {
                    idToName.put(e.getId(), e.getName());
                }

                android.content.SharedPreferences prefs = appCtx
                        .getSharedPreferences("fixlist_settings", android.content.Context.MODE_PRIVATE);
                com.fixlist.utils.PayoutCalculator.RoleConfig ownerConfig = com.fixlist.ui.SettingsActivity.readRoleConfig(
                        prefs, com.fixlist.ui.SettingsActivity.KEY_OWNER_PERCENT, 0,
                        com.fixlist.ui.SettingsActivity.KEY_OWNER_FIXED_MODE,
                        com.fixlist.ui.SettingsActivity.KEY_OWNER_FIXED_AMOUNT, 0);
                com.fixlist.utils.PayoutCalculator.RoleConfig receiverConfig = com.fixlist.ui.SettingsActivity.readRoleConfig(
                        prefs, com.fixlist.ui.SettingsActivity.KEY_RECEIVER_PERCENT, 0,
                        com.fixlist.ui.SettingsActivity.KEY_RECEIVER_FIXED_MODE,
                        com.fixlist.ui.SettingsActivity.KEY_RECEIVER_FIXED_AMOUNT, 0);
                com.fixlist.utils.PayoutCalculator.RoleConfig executorConfig = com.fixlist.ui.SettingsActivity.readRoleConfig(
                        prefs, com.fixlist.ui.SettingsActivity.KEY_EXECUTOR_PERCENT, 0,
                        com.fixlist.ui.SettingsActivity.KEY_EXECUTOR_FIXED_MODE,
                        com.fixlist.ui.SettingsActivity.KEY_EXECUTOR_FIXED_AMOUNT, 0);

                com.fixlist.utils.PayoutCalculator calculator =
                        new com.fixlist.utils.PayoutCalculator(ownerConfig, receiverConfig, executorConfig);
                com.fixlist.utils.PayoutCalculator.Result result = calculator.calculate(filteredOrders);

                payoutSb.append("\n").append(appCtx.getString(R.string.shift_report_payouts_title)).append("\n");
                if (result.employeeTotals.isEmpty()) {
                    payoutSb.append(appCtx.getString(R.string.shift_report_no_payouts)).append("\n");
                } else {
                    for (java.util.Map.Entry<Integer, Double> entry : result.employeeTotals.entrySet()) {
                        String name = idToName.get(entry.getKey());
                        if (name == null) name = appCtx.getString(R.string.employee_none);
                        payoutSb.append("• ").append(name).append(": ")
                                .append(String.format("%.0f ₽", entry.getValue())).append("\n");
                    }
                }
                payoutSb.append(appCtx.getString(R.string.shift_report_owner_share,
                        String.format("%.0f ₽", result.ownerTotal))).append("\n");

                // Пункт: данные для диаграммы «Выплаты по сотрудникам» (+ доля владельца).
                for (java.util.Map.Entry<Integer, Double> entry : result.employeeTotals.entrySet()) {
                    String name = idToName.get(entry.getKey());
                    if (name == null) name = appCtx.getString(R.string.employee_none);
                    payoutLabels.add(name);
                    payoutValues.add(entry.getValue().floatValue());
                }
                if (result.ownerTotal > 0) {
                    payoutLabels.add(appCtx.getString(R.string.chart_owner_label));
                    payoutValues.add((float) result.ownerTotal);
                }
            }

            java.util.List<com.fixlist.data.database.entity.CashOperation> allCashOps =
                    com.fixlist.data.database.AppDatabase.getInstance(appCtx)
                            .cashOperationDao().getAllSync();
            java.util.List<com.fixlist.data.database.entity.CashOperation> periodWithdrawals = new java.util.ArrayList<>();
            java.util.List<com.fixlist.data.database.entity.CashOperation> periodDeposits = new java.util.ArrayList<>();
            double totalWithdrawn = 0;
            double totalDeposited = 0;
            for (com.fixlist.data.database.entity.CashOperation op : allCashOps) {
                if (op.getTimestamp() >= startTime && op.getTimestamp() <= endTime) {
                    if (op.isDeposit()) {
                        periodDeposits.add(op);
                        totalDeposited += op.getAmount();
                    } else {
                        periodWithdrawals.add(op);
                        totalWithdrawn += op.getAmount();
                    }
                }
            }
            // Пункт 4: изъятия
            payoutSb.append("\n").append(appCtx.getString(R.string.shift_report_withdrawals_title)).append("\n");
            if (periodWithdrawals.isEmpty()) {
                payoutSb.append(appCtx.getString(R.string.shift_report_no_withdrawals)).append("\n");
            } else {
                for (com.fixlist.data.database.entity.CashOperation op : periodWithdrawals) {
                    payoutSb.append(appCtx.getString(R.string.shift_report_withdrawal_line,
                            formatTime(op.getTimestamp()),
                            String.format("%.0f ₽", op.getAmount()), op.getDescription())).append("\n");
                }
                payoutSb.append(appCtx.getString(R.string.shift_report_withdrawals_total,
                        String.format("%.0f ₽", totalWithdrawn))).append("\n");
            }
            // Пункт 4: внесения (пополнения кассы)
            payoutSb.append("\n").append(appCtx.getString(R.string.shift_report_deposits_title)).append("\n");
            if (periodDeposits.isEmpty()) {
                payoutSb.append(appCtx.getString(R.string.shift_report_no_deposits)).append("\n");
            } else {
                for (com.fixlist.data.database.entity.CashOperation op : periodDeposits) {
                    payoutSb.append(appCtx.getString(R.string.shift_report_withdrawal_line,
                            formatTime(op.getTimestamp()),
                            String.format("%.0f ₽", op.getAmount()), op.getDescription())).append("\n");
                }
                payoutSb.append(appCtx.getString(R.string.shift_report_deposits_total,
                        String.format("%.0f ₽", totalDeposited))).append("\n");
            }

            // Пункты 5 и 12: журнал событий за период (склад, клиенты, касса, статусы заказов)
            // с точным временем каждого изменения.
            java.util.List<com.fixlist.data.database.entity.HistoryLog> events =
                    com.fixlist.data.database.AppDatabase.getInstance(appCtx)
                            .historyLogDao().getInRangeSync(startTime, endTime);
            payoutSb.append("\n").append(appCtx.getString(R.string.shift_report_events_title)).append("\n");
            if (events.isEmpty()) {
                payoutSb.append(appCtx.getString(R.string.shift_report_no_events)).append("\n");
            } else {
                for (com.fixlist.data.database.entity.HistoryLog event : events) {
                    payoutSb.append(appCtx.getString(R.string.shift_report_event_line,
                            formatTime(event.getTimestamp()),
                            describeHistoryEvent(appCtx, event))).append("\n");
                }
            }

            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                final String report = sb.toString() + payoutSb;
                showShiftReportDialog(report, revenueDayLabels, revenueDayValues,
                        statusLabels, statusValues, statusColors,
                        payoutLabels, payoutValues);
            });
        }).start();
    }

    /** Человекочитаемое описание события истории для отчёта (пункты 5 и 12). */
    private String describeHistoryEvent(Context ctx, com.fixlist.data.database.entity.HistoryLog event) {
        String categoryLabel;
        switch (event.getCategory()) {
            case com.fixlist.data.database.entity.HistoryLog.CATEGORY_PART:
                categoryLabel = ctx.getString(R.string.shift_report_event_category_part);
                break;
            case com.fixlist.data.database.entity.HistoryLog.CATEGORY_CLIENT:
                categoryLabel = ctx.getString(R.string.shift_report_event_category_client);
                break;
            case com.fixlist.data.database.entity.HistoryLog.CATEGORY_CASH:
                categoryLabel = ctx.getString(R.string.shift_report_event_category_cash);
                break;
            case com.fixlist.data.database.entity.HistoryLog.CATEGORY_ORDER:
                categoryLabel = ctx.getString(R.string.shift_report_event_category_order);
                break;
            default:
                categoryLabel = event.getCategory();
        }

        String actionLabel;
        switch (event.getAction()) {
            case com.fixlist.data.database.entity.HistoryLog.ACTION_ADD:
                actionLabel = ctx.getString(R.string.shift_report_event_action_add);
                break;
            case com.fixlist.data.database.entity.HistoryLog.ACTION_EDIT:
                actionLabel = ctx.getString(R.string.shift_report_event_action_edit);
                break;
            case com.fixlist.data.database.entity.HistoryLog.ACTION_DELETE:
                actionLabel = ctx.getString(R.string.shift_report_event_action_delete);
                break;
            case com.fixlist.data.database.entity.HistoryLog.ACTION_STATUS_CHANGE:
                actionLabel = ctx.getString(R.string.shift_report_event_action_status_change);
                break;
            default:
                actionLabel = event.getAction();
        }

        return categoryLabel + " — " + actionLabel + ": " + event.getDescription()
                + com.fixlist.access.HistoryAuthor.suffix(event);
    }

    private void showShiftReportDialog(String report,
                                        java.util.List<String> revenueDayLabels, java.util.List<Float> revenueDayValues,
                                        java.util.List<String> statusLabels, java.util.List<Float> statusValues,
                                        java.util.List<Integer> statusColors,
                                        java.util.List<String> payoutLabels, java.util.List<Float> payoutValues) {
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_shift_report, null);

        String noDataMessage = getString(R.string.shift_report_chart_no_data);
        int orangeColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.orange);
        int chartTextColor = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.stat_text_primary);

        com.fixlist.ui.charts.BarChartView chartRevenue = view.findViewById(R.id.chart_revenue_by_day);
        chartRevenue.setTextColor(chartTextColor);
        chartRevenue.setEmptyMessage(noDataMessage);
        chartRevenue.setData(revenueDayLabels, revenueDayValues, orangeColor);

        com.fixlist.ui.charts.PieChartView chartStatus = view.findViewById(R.id.chart_orders_by_status);
        chartStatus.setTextColor(chartTextColor);
        chartStatus.setEmptyMessage(noDataMessage);
        chartStatus.setData(statusLabels, statusValues, statusColors);

        View tvPayoutsTitle = view.findViewById(R.id.tv_chart_payouts_title);
        com.fixlist.ui.charts.BarChartView chartPayouts = view.findViewById(R.id.chart_payouts_by_employee);
        if (AccessManager.can(Permission.PAYOUTS_VIEW)) {
            chartPayouts.setTextColor(chartTextColor);
            chartPayouts.setEmptyMessage(noDataMessage);
            chartPayouts.setData(payoutLabels, payoutValues, orangeColor);
        } else {
            tvPayoutsTitle.setVisibility(View.GONE);
            chartPayouts.setVisibility(View.GONE);
        }

        TextView tvReportText = view.findViewById(R.id.tv_shift_report_text);
        tvReportText.setText(report);

        new AlertDialog.Builder(requireContext())
                .setView(view)
                .setPositiveButton(R.string.action_cancel, null)
                .setNeutralButton(R.string.action_export, (dialog, which) -> {
                    exportReport(report);
                })
                .show();
    }

    private String formatTime(long timestamp) {
        SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
        return sdf.format(new Date(timestamp));
    }

    private void exportReport(String report) {
        pendingExportReport = report;
        String fileName = "fixlist_report_" + new SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(new Date()) + ".txt";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        exportReportLauncher.launch(intent);
    }

    private void showCashDialog() {
        if (!AccessManager.can(Permission.CASH_VIEW)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        LiveData<List<CashOperation>> liveData = com.fixlist.data.database.AppDatabase
                .getInstance(requireContext()).cashOperationDao().getAll();
        liveData.observe(getViewLifecycleOwner(), new Observer<List<CashOperation>>() {
            @Override
            public void onChanged(List<CashOperation> operations) {
                liveData.removeObserver(this);
                renderCashDialog(operations);
            }
        });
    }

    /** Заголовок диалога: текст слева + крестик закрытия справа (вместо кнопки "Отмена"). */
    private View createDialogTitleWithClose(String titleText, AlertDialog dialogRef) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(pad, pad, pad, pad / 2);

        TextView title = new TextView(requireContext());
        title.setText(titleText);
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        title.setLayoutParams(titleParams);
        row.addView(title);

        android.widget.ImageButton close = new android.widget.ImageButton(requireContext());
        close.setImageResource(R.drawable.ic_close);
        close.setBackground(null);
        close.setOnClickListener(v -> dialogRef.dismiss());
        row.addView(close);

        return row;
    }

    private void renderCashDialog(List<CashOperation> operations) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);

        final double[] balanceHolder = {currentPaidTotal + currentCashOpsNet};
        TextView balanceView = new TextView(requireContext());
        balanceView.setText(getString(R.string.cash_balance, balanceHolder[0]));
        balanceView.setTextSize(18);
        balanceView.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(balanceView);

        TextView hint = new TextView(requireContext());
        hint.setText(getString(R.string.cash_paid_total, currentPaidTotal));
        hint.setPadding(0, pad / 4, 0, pad);
        root.addView(hint);

        SimpleDateFormat df = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());

        LinearLayout operationsList = new LinearLayout(requireContext());
        operationsList.setOrientation(LinearLayout.VERTICAL);
        root.addView(operationsList);

        TextView empty = new TextView(requireContext());
        empty.setText(R.string.cash_no_operations);
        empty.setVisibility(operations == null || operations.isEmpty() ? View.VISIBLE : View.GONE);
        root.addView(empty);

        boolean canEditCash = AccessManager.can(Permission.CASH_EDIT);
        if (operations != null) {
            for (CashOperation op : operations) {
                LinearLayout row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(0, pad / 4, 0, pad / 4);

                TextView opText = new TextView(requireContext());
                String sign = op.isDeposit() ? "+" : "\u2212";
                opText.setText(getString(R.string.cash_operation_line,
                        op.getDescription(), sign + String.format("%.0f ₽", op.getAmount()), df.format(op.getTimestamp())));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                opText.setLayoutParams(lp);
                row.addView(opText);

                if (canEditCash) {
                    android.widget.ImageView btnDelete = new android.widget.ImageView(requireContext());
                    btnDelete.setImageResource(android.R.drawable.ic_menu_delete);
                    btnDelete.setOnClickListener(v -> {
                        // Удаляем сразу и из БД, и из открытого списка — без ожидания переоткрытия диалога.
                        // Отменяем эффект операции: для изъятия прибавляем к балансу, для внесения — вычитаем.
                        operationsList.removeView(row);
                        balanceHolder[0] -= op.getSignedAmount();
                        balanceView.setText(getString(R.string.cash_balance, balanceHolder[0]));
                        empty.setVisibility(operationsList.getChildCount() == 0 ? View.VISIBLE : View.GONE);
                        deleteCashOperation(op);
                    });
                    row.addView(btnDelete);
                }

                operationsList.addView(row);
            }
        }

        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(root);

        AlertDialog.Builder cashBuilder = new AlertDialog.Builder(requireContext())
                .setView(scroll)
                .setNeutralButton(R.string.cash_history, (d, which) -> showCashHistoryDialog());
        if (canEditCash) {
            cashBuilder.setPositiveButton(R.string.cash_add_operation, (d, which) -> showAddCashOperationDialog());
        }
        AlertDialog dialog = cashBuilder.create();
        dialog.setCustomTitle(createDialogTitleWithClose(getString(R.string.cash_dialog_title), dialog));
        dialog.show();
    }

    /** Показывает историю пополнений/изъятий кассы (добавление, удаление). */
    private void showCashHistoryDialog() {
        androidx.lifecycle.LiveData<List<com.fixlist.data.database.entity.HistoryLog>> liveData =
                com.fixlist.data.database.AppDatabase.getInstance(requireContext())
                        .historyLogDao().getByCategory(com.fixlist.data.database.entity.HistoryLog.CATEGORY_CASH);
        liveData.observe(getViewLifecycleOwner(), new androidx.lifecycle.Observer<List<com.fixlist.data.database.entity.HistoryLog>>() {
            @Override
            public void onChanged(List<com.fixlist.data.database.entity.HistoryLog> logs) {
                liveData.removeObserver(this);

                android.widget.TextView tv = new android.widget.TextView(requireContext());
                int pad = (int) (16 * getResources().getDisplayMetrics().density);
                tv.setPadding(pad, pad / 2, pad, 0);

                if (logs == null || logs.isEmpty()) {
                    tv.setText(R.string.history_empty);
                } else {
                    java.text.SimpleDateFormat df = new java.text.SimpleDateFormat(
                            "dd.MM.yyyy HH:mm", java.util.Locale.getDefault());
                    StringBuilder sb = new StringBuilder();
                    for (com.fixlist.data.database.entity.HistoryLog log : logs) {
                        String line = com.fixlist.data.database.entity.HistoryLog.ACTION_DELETE.equals(log.getAction())
                                ? getString(R.string.history_action_deleted, log.getDescription())
                                : getString(R.string.history_action_added, log.getDescription());
                        sb.append(df.format(log.getTimestamp())).append(" — ").append(line)
                                .append(com.fixlist.access.HistoryAuthor.suffix(log)).append("\n");
                    }
                    tv.setText(sb.toString().trim());
                }

                android.widget.ScrollView sv = new android.widget.ScrollView(requireContext());
                sv.addView(tv);

                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.cash_history)
                        .setView(sv)
                        .setPositiveButton(R.string.about_app_close, null)
                        .show();
            }
        });
    }

    private void showAddCashOperationDialog() {
        if (!AccessManager.can(Permission.CASH_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);

        // Пункт 4: выбор типа операции — изъятие или внесение (пополнение) кассы
        android.widget.RadioGroup radioGroup = new android.widget.RadioGroup(requireContext());
        radioGroup.setOrientation(android.widget.RadioGroup.HORIZONTAL);
        android.widget.RadioButton radioWithdrawal = new android.widget.RadioButton(requireContext());
        radioWithdrawal.setId(View.generateViewId());
        radioWithdrawal.setText(R.string.cash_type_withdrawal);
        radioWithdrawal.setChecked(true);
        android.widget.RadioButton radioDeposit = new android.widget.RadioButton(requireContext());
        radioDeposit.setId(View.generateViewId());
        radioDeposit.setText(R.string.cash_type_deposit);
        radioGroup.addView(radioWithdrawal);
        radioGroup.addView(radioDeposit);
        form.addView(radioGroup);

        EditText editAmount = new EditText(requireContext());
        editAmount.setHint(R.string.cash_amount_hint);
        editAmount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(editAmount);

        EditText editDescription = new EditText(requireContext());
        editDescription.setHint(R.string.cash_description_hint);
        form.addView(editDescription);

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.cash_add_operation)
                .setView(form)
                .setPositiveButton(R.string.cash_save, null)
                .setNegativeButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String amountText = editAmount.getText().toString().trim();
            if (amountText.isEmpty()) return;
            double amount;
            try {
                amount = Double.parseDouble(amountText.replace(',', '.'));
            } catch (NumberFormatException e) {
                return;
            }
            String description = editDescription.getText().toString().trim();
            if (description.isEmpty()) {
                editDescription.setError(getString(R.string.cash_description_required));
                return;
            }
            int type = radioDeposit.isChecked() ? CashOperation.TYPE_DEPOSIT : CashOperation.TYPE_WITHDRAWAL;
            CashOperation op = new CashOperation(amount, description, type);
            final Context appCtx = requireContext().getApplicationContext();
            new Thread(() -> com.fixlist.data.database.AppDatabase
                    .getInstance(appCtx).cashOperationDao().insert(op)).start();
            com.fixlist.utils.HistoryLogger.logCashAdded(appCtx,
                    (op.isDeposit() ? "+" : "\u2212") + String.format("%.0f ₽", amount) + " — " + description);
            dialog.dismiss();
        }));

        dialog.show();
    }

    private void deleteCashOperation(CashOperation op) {
        if (!AccessManager.can(Permission.CASH_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        final Context appCtx = requireContext().getApplicationContext();
        new Thread(() -> {
            com.fixlist.data.database.AppDatabase db = com.fixlist.data.database.AppDatabase.getInstance(appCtx);
            db.runInTransaction(() -> {
                if (op.getUuid() != null && !op.getUuid().isEmpty()) {
                    db.syncTombstoneDao().insert(new com.fixlist.data.database.entity.SyncTombstone(
                            com.fixlist.data.database.entity.SyncTombstone.TYPE_CASH, op.getUuid(), System.currentTimeMillis()));
                }
                db.cashOperationDao().delete(op);
            });
        }).start();
        com.fixlist.utils.HistoryLogger.logCashDeleted(appCtx,
                (op.isDeposit() ? "+" : "\u2212") + String.format("%.0f ₽", op.getAmount()) + " — " + op.getDescription());
        Toast.makeText(requireContext(), R.string.cash_operation_deleted, Toast.LENGTH_SHORT).show();
    }

    private void updateCashDisplay() {
        if (statCash == null) return;
        double balance = currentPaidTotal + currentCashOpsNet;
        statCash.setText(getString(R.string.stat_cash, balance));
    }

    private void updateStats(List<OrderWithItems> orders) {
        if (orders == null) return;

        int totalOrders = orders.size();
        double totalAmount = 0;
        double totalProfit = 0;
        int ready = 0;
        double paidTotal = 0;

        for (OrderWithItems order : orders) {
            if (order == null || order.order == null) continue;
            totalAmount += order.getTotalPrice();
            totalProfit += order.getProfit();
            int status = order.order.getStatus();
            if (status == 3) ready++;
            if (order.order.getPaymentStatus() == com.fixlist.data.database.entity.Order.PAYMENT_PAID) {
                paidTotal += order.getTotalPrice();
            }
        }
        currentPaidTotal = paidTotal;
        updateCashDisplay();

        statTotalOrders.setText(getString(R.string.stat_total_orders, totalOrders));
        statTotalAmount.setText(getString(R.string.stat_total_amount, totalAmount));
        statReady.setText(getString(R.string.stat_ready, ready));
        if (statProfit != null)
            statProfit.setText(getString(R.string.stat_profit, totalProfit));
    }

    private void setupSearch() {
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                filterOrders(query);
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                filterOrders(newText);
                return true;
            }
        });
    }

    private void filterOrders(String query) {
        String lowerQuery = query != null ? query.toLowerCase().trim() : "";

        List<OrderWithItems> filtered = new ArrayList<>();
        for (OrderWithItems order : allOrders) {
            if (order == null || order.order == null) continue;
            if (!matchesOrderFilter(order.order)) continue;

            String clientName = order.order.getClientName() != null ?
                    order.order.getClientName().toLowerCase() : "";
            String device = order.order.getDeviceInfo() != null ?
                    order.order.getDeviceInfo().toLowerCase() : "";
            String phone = order.order.getClientPhone() != null ?
                    order.order.getClientPhone().toLowerCase() : "";
            String orderId = String.valueOf(order.order.getId());

            if (lowerQuery.isEmpty()
                    || clientName.contains(lowerQuery)
                    || device.contains(lowerQuery)
                    || phone.contains(lowerQuery)
                    || orderId.contains(lowerQuery)) {
                filtered.add(order);
            }
        }

        applySort(filtered);
        adapter.submitList(filtered);
        emptyStateText.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);

        updateStats(filtered);
    }

    private boolean matchesOrderFilter(Order order) {
        switch (currentFilterMode) {
            case "active":  return order.getStatus() != 4;
            case "ready":   return order.getStatus() == 3;
            case "overdue": return order.isOverdue();
            case "unpaid":  return order.getPaymentStatus() != 2;
            case "all":
            default:        return true;
        }
    }

    /** Показывает меню выбора сортировки заказов и переприменяет её к текущему списку. */
    private void showSortMenu(View anchor) {
        androidx.appcompat.widget.PopupMenu popup = new androidx.appcompat.widget.PopupMenu(requireContext(), anchor);
        popup.getMenu().add(0, 1, 0, R.string.order_sort_status);
        popup.getMenu().add(0, 2, 1, R.string.order_sort_date_new);
        popup.getMenu().add(0, 3, 2, R.string.order_sort_date_old);
        popup.getMenu().add(0, 4, 3, R.string.order_sort_amount_desc);
        popup.getMenu().add(0, 5, 4, R.string.order_sort_amount_asc);

        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: currentSortMode = "status"; break;
                case 2: currentSortMode = "date_new"; break;
                case 3: currentSortMode = "date_old"; break;
                case 4: currentSortMode = "amount_desc"; break;
                case 5: currentSortMode = "amount_asc"; break;
                default: return false;
            }
            String query = searchView != null && searchView.getQuery() != null
                    ? searchView.getQuery().toString() : "";
            filterOrders(query);
            return true;
        });
        popup.show();
    }

    /** Сортирует список на месте согласно выбранному в меню режиму (null — без изменений, порядок из БД). */
    private void applySort(List<OrderWithItems> list) {
        if (currentSortMode == null || list == null) return;
        java.util.Comparator<OrderWithItems> comparator;
        switch (currentSortMode) {
            case "status":
                comparator = (a, b) -> Integer.compare(a.order.getStatus(), b.order.getStatus());
                break;
            case "date_old":
                comparator = (a, b) -> Long.compare(a.order.getCreatedAt(), b.order.getCreatedAt());
                break;
            case "amount_desc":
                comparator = (a, b) -> Double.compare(b.getTotalPrice(), a.getTotalPrice());
                break;
            case "amount_asc":
                comparator = (a, b) -> Double.compare(a.getTotalPrice(), b.getTotalPrice());
                break;
            case "date_new":
            default:
                comparator = (a, b) -> Long.compare(b.order.getCreatedAt(), a.order.getCreatedAt());
                break;
        }
        Collections.sort(list, comparator);
    }

    private void setupRecyclerView() {
        adapter = new OrderAdapter(this::showOrderDetails);
        adapter.setBusinessProfile(loadActiveProfile());
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        recyclerView.setAdapter(adapter);
    }

    private void setupViewModel() {
        viewModel = new ViewModelProvider(this, new OrderViewModelFactory(requireContext()))
                .get(OrderViewModel.class);

        viewModel.getAllOrdersWithItems().observe(getViewLifecycleOwner(), ordersWithItems -> {
            if (ordersWithItems != null) {
                allOrders = ordersWithItems;
                refreshOrdersList();
            }
        });

        com.fixlist.data.database.AppDatabase.getInstance(requireContext())
                .cashOperationDao().getNetCashOperations()
                .observe(getViewLifecycleOwner(), net -> {
                    currentCashOpsNet = net != null ? net : 0;
                    updateCashDisplay();
                });
    }

    private void setupFab() {
        fabAddOrder.setOnClickListener(v -> showCreateOrderDialog());
    }

    private void showCreateOrderDialog() {
        if (!AccessManager.can(Permission.ORDERS_CREATE)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        showOrderDialog(null, null);
    }

    private void showEditOrderDialog(Order order, List<OrderItem> orderItems) {
        if (!AccessManager.can(Permission.ORDERS_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        showOrderDialog(order, orderItems);
    }

    // ============================================================
    // ✅ НОВЫЕ МЕТОДЫ ДЛЯ ДИНАМИЧЕСКИХ ПОЛЕЙ ПОД ТИП БИЗНЕСА
    // ============================================================

    /** Форма полей карточки заказа в открытом диалоге (строится по профилю бизнеса). */
    private OrderFormBuilder orderForm;

    /** Профиль бизнеса: выбранного сейчас типа, а при presetKey != null указанного пресета. */
    private BusinessProfile loadBusinessProfile(@Nullable String presetKey) {
        SharedPreferences prefs = requireContext().getSharedPreferences(ProfileStore.PREFS_NAME, Context.MODE_PRIVATE);
        return presetKey != null ? ProfileStore.load(prefs, presetKey) : ProfileStore.load(prefs);
    }

    /**
     * Строит поля карточки заказа по профилю бизнеса и, при редактировании,
     * заполняет их значениями заказа (в том числе созданного до появления customFields).
     */
    private void setupBusinessFields(ViewGroup container, @Nullable Order order) {
        // Заказ редактируется по полям того пресета, в котором он создан, даже если владелец
        // потом переключил тип бизнеса. У заказов без отметки пресета берётся текущий профиль.
        BusinessProfile profile = loadBusinessProfile(order != null ? OrderFieldCodec.presetOf(order) : null);
        orderForm = OrderFormBuilder.build(requireContext(), container, profile);
        if (order != null) {
            orderForm.fill(OrderFieldCodec.read(order, profile));
        }
    }

    /** Подписи «Кто принял» и «Кто выполнил» берутся из профиля бизнеса (владелец может их переименовать). */
    private void applyRoleTerms(View root) {
        BusinessProfile profile = loadBusinessProfile(null);
        String lang = OrderFormBuilder.detectLang(requireContext());
        TextView receivedBy = root.findViewById(R.id.label_received_by);
        if (receivedBy != null) receivedBy.setText(Terms.resolve(requireContext(), profile, Terms.RECEIVED_BY, lang));
        TextView completedBy = root.findViewById(R.id.label_completed_by);
        if (completedBy != null) completedBy.setText(Terms.resolve(requireContext(), profile, Terms.COMPLETED_BY, lang));
    }

    /**
     * Пункт 1: применяет шаблон к форме заказа. Шаблон хранит две строки (устройство и описание)
     * в том же виде, что колонки заказа, поэтому разбирается тем же кодеком, что и старые заказы:
     * это работает для любого пресета. Заполняются только поля пресета; поля, добавленные
     * владельцем, и всё уже введённое в них остаются как есть.
     */
    private void applyTemplateToForm(com.fixlist.data.database.entity.OrderTemplate template,
                                      EditText editWorkPrice) {
        if (orderForm != null) {
            Order templateAsOrder = new Order();
            templateAsOrder.setDeviceInfo(template.getDeviceType());
            templateAsOrder.setProblem(template.getDescription());
            BusinessProfile profile = orderForm.getProfile();
            Map<String, String> all = OrderFieldCodec.read(templateAsOrder, profile);
            Map<String, String> presetOnly = new LinkedHashMap<>();
            for (FieldDef f : profile.orderedFields()) {
                if (f.builtin) presetOnly.put(f.key, all.get(f.key));
            }
            orderForm.fill(presetOnly);
        }
        if (template.getWorkPrice() > 0) {
            editWorkPrice.setText(formatAmountForInput(template.getWorkPrice()));
        }
        Toast.makeText(requireContext(), R.string.order_template_applied, Toast.LENGTH_SHORT).show();
    }

    /** Показывает список сохранённых шаблонов для выбора и применяет выбранный к форме. */
    private void showTemplatePickerDialog(EditText editWorkPrice) {
        final Context appCtx = requireContext().getApplicationContext();
        new Thread(() -> {
            List<com.fixlist.data.database.entity.OrderTemplate> templates =
                    com.fixlist.data.database.AppDatabase.getInstance(appCtx)
                            .orderTemplateDao().getAllSync();
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                if (templates.isEmpty()) {
                    Toast.makeText(requireContext(), R.string.order_template_picker_empty, Toast.LENGTH_SHORT).show();
                    return;
                }
                CharSequence[] names = new CharSequence[templates.size()];
                for (int i = 0; i < templates.size(); i++) {
                    names[i] = templates.get(i).getName();
                }
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.order_template_picker_title)
                        .setItems(names, (d, which) ->
                                applyTemplateToForm(templates.get(which), editWorkPrice))
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
            });
        }).start();
    }

    /**
     * Универсальный диалог создания/редактирования заказа.
     */
    /**
     * Подключает автодополнение номера телефона по базе клиентов.
     * Фильтрация игнорирует пробелы (номер в поле отформатирован через
     * {@link PhoneNumberFormatter}, а в базе хранится без пробелов).
     */
    /**
     * Загружает список сотрудников и заполняет спиннеры «Кто принял»/«Кто выполнил».
     * Позиция 0 — «Не указано».
     */
    private void setupEmployeeSpinners(Spinner spinnerReceived, Spinner spinnerCompleted,
                                        @Nullable Order editingOrder, List<Employee>[] employeesHolder) {
        final Context appCtx = requireContext().getApplicationContext();
        new Thread(() -> {
            List<Employee> employees = com.fixlist.data.database.AppDatabase
                    .getInstance(appCtx).employeeDao().getAllSync();
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                employeesHolder[0] = employees;
                List<String> names = new ArrayList<>();
                names.add(getString(R.string.employee_none));
                for (Employee e : employees) names.add(e.getName());

                ArrayAdapter<String> adapter = new ArrayAdapter<>(
                        requireContext(), android.R.layout.simple_spinner_dropdown_item, names);
                spinnerReceived.setAdapter(adapter);
                spinnerCompleted.setAdapter(adapter);

                if (editingOrder != null) {
                    spinnerReceived.setSelection(
                            spinnerPositionForEmployeeId(employees, editingOrder.getReceivedByEmployeeId()));
                    spinnerCompleted.setSelection(
                            spinnerPositionForEmployeeId(employees, editingOrder.getCompletedByEmployeeId()));
                } else {
                    // При создании заказа сотрудником автоматически подставляем его в «Кто принял».
                    com.fixlist.access.AccessUser current = AccessManager.current();
                    if (!current.owner && current.id > 0) {
                        spinnerReceived.setSelection(spinnerPositionForEmployeeId(employees, current.id));
                    }
                }
            });
        }).start();
    }

    private int spinnerPositionForEmployeeId(List<Employee> employees, Integer id) {
        if (id == null) return 0;
        for (int i = 0; i < employees.size(); i++) {
            if (employees.get(i).getId() == id) return i + 1;
        }
        return 0;
    }

    /** Возвращает id выбранного сотрудника в спиннере, либо null если выбрано «Не указано». */
    private Integer employeeIdFromSpinner(Spinner spinner, List<Employee> employees) {
        int pos = spinner.getSelectedItemPosition();
        if (pos <= 0 || employees == null || pos - 1 >= employees.size()) return null;
        return employees.get(pos - 1).getId();
    }

    private void setupClientPhoneAutocomplete(AutoCompleteTextView editClientPhone, EditText editClientName,
                                               LinearLayout containerExtraPhones, android.widget.CheckBox checkboxConsent) {
        final Context appCtx = requireContext().getApplicationContext();
        new Thread(() -> {
            List<Client> clients = com.fixlist.data.database.AppDatabase
                    .getInstance(appCtx).clientDao().getAllClientsSync();
            List<String> phones = new ArrayList<>();
            Map<String, String> phoneToName = new HashMap<>();
            Map<String, Client> phoneToClient = new HashMap<>();
            for (Client c : clients) {
                if (c.getPhone() != null && !c.getPhone().isEmpty()) {
                    phones.add(c.getPhone());
                    phoneToName.put(c.getPhone(), c.getName());
                    phoneToClient.put(c.getPhone(), c);
                }
            }
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                        requireContext(), android.R.layout.simple_dropdown_item_1line, phones) {
                    @Override
                    public android.widget.Filter getFilter() {
                        return new android.widget.Filter() {
                            @Override
                            protected FilterResults performFiltering(CharSequence constraint) {
                                FilterResults results = new FilterResults();
                                if (constraint == null || constraint.length() == 0) {
                                    results.values = new ArrayList<String>();
                                    results.count = 0;
                                    return results;
                                }
                                String query = constraint.toString().replace(" ", "");
                                List<String> matches = new ArrayList<>();
                                for (String phone : phones) {
                                    if (phone.contains(query)) matches.add(phone);
                                }
                                results.values = matches;
                                results.count = matches.size();
                                return results;
                            }

                            @SuppressWarnings("unchecked")
                            @Override
                            protected void publishResults(CharSequence constraint, FilterResults results) {
                                clear();
                                if (results.values != null) {
                                    addAll((List<String>) results.values);
                                }
                                notifyDataSetChanged();
                            }
                        };
                    }
                };
                editClientPhone.setAdapter(adapter);
                editClientPhone.setOnItemClickListener((parent, view, position, id) -> {
                    String selectedPhone = (String) parent.getItemAtPosition(position);
                    String name = phoneToName.get(selectedPhone);
                    if (name != null && getTrimmedText(editClientName).isEmpty()) {
                        editClientName.setText(name);
                    }
                    // Пункт: при выборе существующего клиента из подсказок сразу
                    // подтягиваем его доп. номера и отметку согласия, чтобы не
                    // приходилось отдельно открывать раздел "Клиенты".
                    Client existing = phoneToClient.get(selectedPhone);
                    if (existing != null) {
                        containerExtraPhones.removeAllViews();
                        for (String extra : existing.getExtraPhonesList()) {
                            com.fixlist.utils.ClientFormHelper.addExtraPhoneRow(requireContext(), containerExtraPhones, extra);
                        }
                        checkboxConsent.setChecked(existing.isConsentObtained());
                    }
                });
            });
        }).start();
    }

    /**
     * Пункт: после сохранения заказа переносит доп. номера телефонов и отметку
     * согласия, введённые прямо в форме заказа, на связанную запись Client —
     * ту же самую, которую (при отсутствии) уже создаёт OrderViewModel.insertOrder().
     * Не блокирует UI — выполняется в фоновом потоке уже после того, как заказ
     * успешно сохранён.
     */
    private void syncClientExtras(String phone, List<String> extraPhones, boolean consentObtained) {
        if (phone == null || phone.trim().isEmpty()) return;
        final Context appCtx = requireContext().getApplicationContext();
        new Thread(() -> {
            com.fixlist.data.database.dao.ClientDao clientDao =
                    com.fixlist.data.database.AppDatabase.getInstance(appCtx).clientDao();
            Client client = clientDao.findByPhone(phone.trim());
            if (client == null) return; // клиент должен был уже быть создан при сохранении заказа

            List<String> extraPhonesBefore = client.getExtraPhonesList();
            boolean consentBefore = client.isConsentObtained();

            client.setExtraPhonesList(extraPhones);
            client.setConsentObtained(consentObtained);
            if (consentObtained && !consentBefore) {
                client.setConsentDate(System.currentTimeMillis());
            } else if (!consentObtained) {
                client.setConsentDate(null);
            }
            client.setUpdatedAt(System.currentTimeMillis());
            clientDao.updateClient(client);

            // Пункт 4 (доп. правка): такая же запись в историю изменений, как при
            // редактировании клиента напрямую в разделе "Клиенты" — только если
            // доп. номера или согласие реально поменялись, чтобы не плодить
            // повторяющиеся записи при каждом сохранении заказа без изменений.
            boolean extraPhonesChanged = !new java.util.HashSet<>(extraPhonesBefore).equals(new java.util.HashSet<>(extraPhones));
            boolean consentChanged = consentBefore != consentObtained;
            if (extraPhonesChanged || consentChanged) {
                HistoryLogger.logClientEdited(appCtx, client.getName());
            }
        }).start();
    }

    private void showOrderDialog(@Nullable Order originalOrder, @Nullable List<OrderItem> orderItems) {
        Permission needed = (originalOrder != null) ? Permission.ORDERS_EDIT : Permission.ORDERS_CREATE;
        if (!AccessManager.can(needed)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        // Работаем с независимой копией, чтобы не мутировать объект,
        // на который ссылается адаптер списка (иначе DiffUtil не увидит изменений)
        final Order order = (originalOrder != null) ? new Order(originalOrder) : null;

        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_create_order, null);

        EditText editClientName = form.findViewById(R.id.edit_text_client_name);
        AutoCompleteTextView editClientPhone = form.findViewById(R.id.edit_text_client_phone);
        PhoneNumberFormatter.attach(editClientPhone);

        // Пункт: доп. номер(а) телефона и согласие на обработку данных клиента —
        // прямо в форме заказа (переиспользуем ту же логику, что и в форме клиента).
        LinearLayout containerExtraPhonesOrder = form.findViewById(R.id.container_extra_phones);
        com.google.android.material.button.MaterialButton btnAddExtraPhoneOrder = form.findViewById(R.id.btn_add_extra_phone);
        btnAddExtraPhoneOrder.setOnClickListener(v ->
                com.fixlist.utils.ClientFormHelper.addExtraPhoneRow(requireContext(), containerExtraPhonesOrder, ""));

        android.widget.CheckBox checkboxConsentOrder = form.findViewById(R.id.checkbox_client_consent);
        android.widget.ImageButton btnConsentInfoOrder = form.findViewById(R.id.btn_client_consent_info);
        btnConsentInfoOrder.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                .setTitle(R.string.client_consent_policy_title)
                .setMessage(R.string.client_consent_policy_text)
                .setPositiveButton(android.R.string.ok, null)
                .show());

        setupClientPhoneAutocomplete(editClientPhone, editClientName, containerExtraPhonesOrder, checkboxConsentOrder);
        Spinner spinnerStatus = form.findViewById(R.id.spinner_order_status);
        Spinner spinnerPaymentStatus = form.findViewById(R.id.spinner_payment_status);
        Spinner spinnerReceivedBy = form.findViewById(R.id.spinner_received_by);
        Spinner spinnerCompletedBy = form.findViewById(R.id.spinner_completed_by);
        EditText editWorkPrice = form.findViewById(R.id.edit_text_work_price);
        HorizontalScrollView scrollOrderPhotos = form.findViewById(R.id.scroll_order_photos);
        LinearLayout containerOrderPhotos = form.findViewById(R.id.container_order_photos);
        MaterialButton btnAttachPhoto = form.findViewById(R.id.btn_attach_photo);

        // ✅ Контейнер для динамических полей
        ViewGroup containerBusinessFields = form.findViewById(R.id.container_business_fields);

        pendingPhotos.clear();
        originalPhotosAtDialogOpen = new ArrayList<>();

        onPhotosChanged = () -> {
            renderPhotoThumbnails(containerOrderPhotos, pendingPhotos, path -> {
                // Ещё не сохранённое фото этой же сессии — удаляем с диска сразу;
                // уже сохранённое фото заказа удалится только после успешного Save
                // (см. ниже, сравнение с originalPhotosAtDialogOpen).
                if (!originalPhotosAtDialogOpen.contains(path)) {
                    com.fixlist.utils.PhotoStorageHelper.delete(path);
                }
                pendingPhotos.remove(path);
                onPhotosChanged.run();
            });
            scrollOrderPhotos.setVisibility(pendingPhotos.isEmpty() ? View.GONE : View.VISIBLE);
        };

        btnAttachPhoto.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));

        BusinessProfile statusProfile = loadActiveProfile();
        String statusLang = OrderFormBuilder.detectLang(requireContext());
        final List<StatusDef> statusOptions = OrderStatuses.selectableStatuses(
                statusProfile, order != null ? order.getStatus() : -1);
        List<String> statusLabels = new ArrayList<>(statusOptions.size());
        for (StatusDef s : statusOptions) {
            statusLabels.add(OrderStatuses.resolveLabel(requireContext(), statusProfile, s.code, statusLang));
        }
        ArrayAdapter<String> statusAdapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_dropdown_item,
                statusLabels
        );
        spinnerStatus.setAdapter(statusAdapter);

        ArrayAdapter<CharSequence> paymentAdapter = ArrayAdapter.createFromResource(
                requireContext(),
                R.array.payment_status_labels,
                android.R.layout.simple_spinner_dropdown_item
        );
        spinnerPaymentStatus.setAdapter(paymentAdapter);

        final List<Employee>[] employeesHolder = new List[]{new ArrayList<Employee>()};
        setupEmployeeSpinners(spinnerReceivedBy, spinnerCompletedBy, order, employeesHolder);

        // ✅ Загружаем динамические поля
        setupBusinessFields(containerBusinessFields, order);
        applyRoleTerms(form);

        // Пункт 1: кнопка «Создать из шаблона» — заполняет устройство/тип, описание
        // и стоимость работы из выбранного шаблона; дальше поля можно редактировать.
        com.google.android.material.button.MaterialButton btnUseTemplate = form.findViewById(R.id.btn_use_template);
        btnUseTemplate.setOnClickListener(v ->
                showTemplatePickerDialog(editWorkPrice));

        boolean isEdit = (order != null);
        if (isEdit) {
            editClientName.setText(order.getClientName());
            editClientPhone.setText(order.getClientPhone());
            int selectedStatusPos = 0;
            for (int i = 0; i < statusOptions.size(); i++) {
                if (statusOptions.get(i).code == order.getStatus()) {
                    selectedStatusPos = i;
                    break;
                }
            }
            spinnerStatus.setSelection(selectedStatusPos);
            spinnerPaymentStatus.setSelection(order.getPaymentStatus());
            if (order.getWorkPrice() > 0) editWorkPrice.setText(String.valueOf((int) order.getWorkPrice()));
            pendingPhotos.addAll(order.getPhotoPathsList());
            originalPhotosAtDialogOpen = new ArrayList<>(pendingPhotos);

            // Пункт: подтягиваем доп. номера и отметку согласия уже существующего
            // клиента этого заказа, чтобы их можно было сразу видеть/править здесь.
            String existingPhone = order.getClientPhone();
            if (existingPhone != null && !existingPhone.trim().isEmpty()) {
                final Context appCtx = requireContext().getApplicationContext();
                new Thread(() -> {
                    Client existing = com.fixlist.data.database.AppDatabase
                            .getInstance(appCtx).clientDao().findByPhone(existingPhone.trim());
                    if (existing == null || !isAdded()) return;
                    requireActivity().runOnUiThread(() -> {
                        if (!isAdded()) return;
                        containerExtraPhonesOrder.removeAllViews();
                        for (String extra : existing.getExtraPhonesList()) {
                            com.fixlist.utils.ClientFormHelper.addExtraPhoneRow(requireContext(), containerExtraPhonesOrder, extra);
                        }
                        checkboxConsentOrder.setChecked(existing.isConsentObtained());
                    });
                }).start();
            }
            onPhotosChanged.run();
        } else {
            spinnerStatus.setSelection(0);
            spinnerPaymentStatus.setSelection(0);
        }

        android.widget.Button btnSelectParts = form.findViewById(R.id.btn_select_parts);
        TextView textSelectedParts = form.findViewById(R.id.text_selected_parts);
        EditText editManualTotal = form.findViewById(R.id.edit_text_manual_total);
        MaterialButton btnPayrollOverride = form.findViewById(R.id.btn_payroll_override);

        List<OrderItem> selectedParts = new ArrayList<>();
        final boolean[] partsModified = { false };

        if (isEdit && orderItems != null) {
            selectedParts.addAll(orderItems);
            updateSelectedPartsText(selectedParts, textSelectedParts);
        }

        if (isEdit) {
            if (order.getManualTotal() != null) {
                editManualTotal.setText(formatAmountForInput(order.getManualTotal()));
            }
        }

        // Пункт 3: ожидаемая дата/время выдачи заказа, с возможностью снять дедлайн
        MaterialButton btnDueAt = form.findViewById(R.id.btn_due_at);
        TextView textDueAtValue = form.findViewById(R.id.text_due_at_value);
        final Long[] dueAtHolder = {isEdit ? order.getDueAt() : null};
        SimpleDateFormat dueAtFormat = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
        Runnable refreshDueAtText = () -> textDueAtValue.setText(dueAtHolder[0] != null
                ? getString(R.string.order_due_at_set, dueAtFormat.format(new Date(dueAtHolder[0])))
                : getString(R.string.order_due_at_not_set));
        refreshDueAtText.run();
        btnDueAt.setOnClickListener(v -> {
            if (dueAtHolder[0] != null) {
                // Дедлайн уже задан — сначала спросим, что делать, чтобы не открывать
                // календарь незаметно поверх возможности просто убрать дедлайн.
                new AlertDialog.Builder(requireContext())
                        .setItems(new CharSequence[]{
                                getString(R.string.action_edit),
                                getString(R.string.order_due_at_clear)
                        }, (d, which) -> {
                            if (which == 0) {
                                showDueAtPicker(dueAtHolder, refreshDueAtText);
                            } else {
                                dueAtHolder[0] = null;
                                refreshDueAtText.run();
                            }
                        })
                        .show();
            } else {
                showDueAtPicker(dueAtHolder, refreshDueAtText);
            }
        });

        // Пункт 8: кнопка ручной корректировки начислений — доступна только при редактировании
        // и при наличии права просмотра выплат (PAYOUTS_VIEW).
        if (isEdit && AccessManager.can(Permission.PAYOUTS_VIEW)) {
            btnPayrollOverride.setVisibility(View.VISIBLE);
            btnPayrollOverride.setOnClickListener(v ->
                    showPayrollOverrideDialog(order, selectedParts, employeesHolder[0]));
        } else {
            btnPayrollOverride.setVisibility(View.GONE);
        }

        Runnable markPartsModified = () -> partsModified[0] = true;
        btnSelectParts.setOnClickListener(v -> showPartsPickerDialog(selectedParts, orderItems, textSelectedParts, markPartsModified));

        // Пункт 4: добавить запчасть от руки, без привязки к остатку склада
        android.widget.Button btnAddManualPart = form.findViewById(R.id.btn_add_manual_part);
        btnAddManualPart.setOnClickListener(v -> showAddManualPartDialog(selectedParts, textSelectedParts, markPartsModified));

        // Если в профиле заказа отключён склад (useStock == false), скрываем кнопки выбора запчастей.
        // Список выбранных запчастей скрываем только если он пуст — у старых заказов с запчастями
        // показываем сохранённые позиции, чтобы данные не потерялись при редактировании.
        boolean useStock = isStockEnabledForOrder(order, orderForm != null ? orderForm.getProfile() : null);
        if (!useStock) {
            btnSelectParts.setVisibility(View.GONE);
            btnAddManualPart.setVisibility(View.GONE);
            textSelectedParts.setVisibility(selectedParts.isEmpty() ? View.GONE : View.VISIBLE);
        } else {
            btnSelectParts.setVisibility(View.VISIBLE);
            btnAddManualPart.setVisibility(View.VISIBLE);
            textSelectedParts.setVisibility(View.VISIBLE);
        }

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(isEdit ? getString(R.string.order_edit_title) : getString(R.string.order_create_title))
                .setView(form)
                .setPositiveButton(R.string.order_save, null)
                .setNegativeButton(R.string.order_cancel, (d, which) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            // Обязательность берётся из профиля бизнеса; у пустого обязательного поля показывается ошибка.
            if (orderForm != null && !orderForm.validate()) {
                return;
            }
            String clientName = getTrimmedText(editClientName);
            if (clientName.isEmpty()) {
                clientName = getString(R.string.order_default_client_name);
            }
            String clientPhone = PhoneNumberFormatter.stripSpaces(getTrimmedText(editClientPhone));
            List<String> extraPhonesForClient = com.fixlist.utils.ClientFormHelper.collectExtraPhones(containerExtraPhonesOrder);
            boolean consentObtainedForClient = checkboxConsentOrder.isChecked();
            int selectedStatusIdx = spinnerStatus.getSelectedItemPosition();
            int status = (selectedStatusIdx >= 0 && selectedStatusIdx < statusOptions.size())
                    ? statusOptions.get(selectedStatusIdx).code
                    : OrderStatuses.CODE_NEW;
            int paymentStatus = spinnerPaymentStatus.getSelectedItemPosition();
            Integer receivedById = employeeIdFromSpinner(spinnerReceivedBy, employeesHolder[0]);
            Integer completedById = employeeIdFromSpinner(spinnerCompletedBy, employeesHolder[0]);

            // Пункт 2: ручной ввод общей суммы (пусто = считать автоматически)
            String manualTotalStr = getTrimmedText(editManualTotal);
            Double manualTotal = null;
            if (!manualTotalStr.isEmpty()) {
                try {
                    manualTotal = Double.parseDouble(manualTotalStr.replace(",", "."));
                } catch (NumberFormatException ignored) {}
            }
            // Пункт 4 (правка): чекбокс "Оповещён" убран из формы заказа и живёт
            // только в окне деталей заказа — здесь его больше не трогаем, чтобы
            // не затирать уже сохранённое значение при обычном редактировании.

            Runnable onSuccess = () -> {
                syncClientExtras(clientPhone, extraPhonesForClient, consentObtainedForClient);
                dialog.dismiss();
                Toast.makeText(requireContext(), R.string.order_saved_success, Toast.LENGTH_SHORT).show();
            };
            OrderViewModel.StockErrorCallback onStockError = details -> new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.order_stock_insufficient_title)
                    .setMessage(details)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            Runnable onError = () -> Toast.makeText(requireContext(), R.string.order_save_error, Toast.LENGTH_SHORT).show();

            if (isEdit) {
                order.setClientName(clientName);
                order.setClientPhone(clientPhone);
                order.setStatus(status);
                order.setPaymentStatus(paymentStatus);
                order.setReceivedByEmployeeId(receivedById);
                order.setCompletedByEmployeeId(completedById);
                order.setManualTotal(manualTotal);
                order.setDueAt(dueAtHolder[0]);
                String wpStr2 = getTrimmedText(editWorkPrice);
                order.setWorkPrice(wpStr2.isEmpty() ? 0 : Double.parseDouble(wpStr2.replace(",", ".")));
                // Пункт "утечка файлов": запоминаем старые фото ДО перезаписи, чтобы
                // после успешного сохранения удалить с диска те, что были убраны —
                // иначе старые файлы остаются сиротами навсегда.
                List<String> oldPhotosBeforeSave = new ArrayList<>(originalPhotosAtDialogOpen);
                order.setPhotoPathsList(new ArrayList<>(pendingPhotos));

                // ✅ Сохраняем динамические поля
                OrderFieldCodec.write(order, orderForm.getProfile(), orderForm.collect(), orderForm.getLang());

                Runnable onEditSuccess = () -> {
                    for (String oldPhoto : oldPhotosBeforeSave) {
                        if (!pendingPhotos.contains(oldPhoto)) {
                            com.fixlist.utils.PhotoStorageHelper.delete(oldPhoto);
                        }
                    }
                    onSuccess.run();
                };

                if (partsModified[0]) {
                    viewModel.updateOrderWithItems(order, selectedParts, onEditSuccess, onStockError, onError);
                } else {
                    viewModel.updateOrder(order, onEditSuccess, onError);
                }
            } else {
                Order newOrder = new Order(clientName, clientPhone, "", "");
                newOrder.setStatus(status);
                newOrder.setPaymentStatus(paymentStatus);
                newOrder.setReceivedByEmployeeId(receivedById);
                newOrder.setCompletedByEmployeeId(completedById);
                newOrder.setManualTotal(manualTotal);
                newOrder.setDueAt(dueAtHolder[0]);
                String wpStr = getTrimmedText(editWorkPrice);
                if (!wpStr.isEmpty()) {
                    try {
                        newOrder.setWorkPrice(Double.parseDouble(wpStr.replace(",", ".")));
                    } catch (NumberFormatException ignored) {}
                }
                newOrder.setPhotoPathsList(new ArrayList<>(pendingPhotos));

                // ✅ Сохраняем динамические поля
                OrderFieldCodec.write(newOrder, orderForm.getProfile(), orderForm.collect(), orderForm.getLang());

                viewModel.insertOrder(newOrder, selectedParts, onSuccess, onStockError, onError);
            }
        }));

        dialog.setOnDismissListener(d -> {
            onPhotosChanged = null;
            orderForm = null;
        });

        dialog.show();
        // Пункт 3: тот же стиль скруглённого диалога с оранжевой обводкой
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(R.drawable.bg_dialog_rounded_orange);
        }
    }

    /**
     * Пункт 8: диалог ручной корректировки начислений сотрудникам по заказу.
     * Показывает принявшего и исполнителя (если указаны) с суммой по умолчанию
     * (авторасчёт) и позволяет ввести свою сумму. Пустое поле = авторасчёт.
     */
    private void showPayrollOverrideDialog(Order order, List<OrderItem> selectedParts, List<Employee> employees) {
        if (!AccessManager.can(Permission.PAYOUTS_VIEW)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        Integer receivedById = order.getReceivedByEmployeeId();
        Integer completedById = order.getCompletedByEmployeeId();

        if (receivedById == null && completedById == null) {
            Toast.makeText(requireContext(), R.string.order_payroll_no_employees, Toast.LENGTH_SHORT).show();
            return;
        }

        // Прибыль заказа (для расчёта пула) — итог (с учётом ручной суммы, если задана)
        // минус закупочная стоимость запчастей — как и при агрегированном расчёте (PayoutCalculator.calculate).
        double partsSum = 0;
        double partsCost = 0;
        for (OrderItem item : selectedParts) {
            partsSum += item.getTotal();
            partsCost += item.getBuyCostTotal();
        }
        double autoOrManualTotal = order.getManualTotal() != null
                ? order.getManualTotal()
                : order.getWorkPrice() + partsSum;
        double profit = autoOrManualTotal - partsCost;

        android.content.SharedPreferences prefs = requireContext()
                .getSharedPreferences("fixlist_settings", Context.MODE_PRIVATE);
        com.fixlist.utils.PayoutCalculator.RoleConfig ownerConfig = com.fixlist.ui.SettingsActivity.readRoleConfig(
                prefs, com.fixlist.ui.SettingsActivity.KEY_OWNER_PERCENT, 0,
                com.fixlist.ui.SettingsActivity.KEY_OWNER_FIXED_MODE,
                com.fixlist.ui.SettingsActivity.KEY_OWNER_FIXED_AMOUNT, 0);
        com.fixlist.utils.PayoutCalculator.RoleConfig receiverConfig = com.fixlist.ui.SettingsActivity.readRoleConfig(
                prefs, com.fixlist.ui.SettingsActivity.KEY_RECEIVER_PERCENT, 0,
                com.fixlist.ui.SettingsActivity.KEY_RECEIVER_FIXED_MODE,
                com.fixlist.ui.SettingsActivity.KEY_RECEIVER_FIXED_AMOUNT, 0);
        com.fixlist.utils.PayoutCalculator.RoleConfig executorConfig = com.fixlist.ui.SettingsActivity.readRoleConfig(
                prefs, com.fixlist.ui.SettingsActivity.KEY_EXECUTOR_PERCENT, 0,
                com.fixlist.ui.SettingsActivity.KEY_EXECUTOR_FIXED_MODE,
                com.fixlist.ui.SettingsActivity.KEY_EXECUTOR_FIXED_AMOUNT, 0);
        com.fixlist.utils.PayoutCalculator calculator =
                new com.fixlist.utils.PayoutCalculator(ownerConfig, receiverConfig, executorConfig);

        double[] defaults = calculator.calculateDefaultSplit(receivedById, completedById,
                calculator.workerPool(profit));

        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad, pad / 2, pad, 0);

        EditText editReceived = null;
        EditText editCompleted = null;

        boolean samePerson = receivedById != null && receivedById.equals(completedById);

        if (receivedById != null) {
            String label = getString(R.string.order_payroll_received_label, employeeName(employees, receivedById));
            TextView tv = new TextView(requireContext());
            tv.setText(label);
            form.addView(tv);

            editReceived = new EditText(requireContext());
            editReceived.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
            editReceived.setHint(String.format(Locale.getDefault(), "%.0f ₽", defaults[0]));
            if (order.getReceivedPayoutOverride() != null) {
                editReceived.setText(formatAmountForInput(order.getReceivedPayoutOverride()));
            }
            form.addView(editReceived);
        }

        if (!samePerson && completedById != null) {
            String label = getString(R.string.order_payroll_completed_label, employeeName(employees, completedById));
            TextView tv = new TextView(requireContext());
            tv.setText(label);
            form.addView(tv);

            editCompleted = new EditText(requireContext());
            editCompleted.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
            editCompleted.setHint(String.format(Locale.getDefault(), "%.0f ₽", defaults[1]));
            if (order.getCompletedPayoutOverride() != null) {
                editCompleted.setText(formatAmountForInput(order.getCompletedPayoutOverride()));
            }
            form.addView(editCompleted);
        }

        final EditText finalEditReceived = editReceived;
        final EditText finalEditCompleted = editCompleted;

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.order_payroll_dialog_title)
                .setView(form)
                .setPositiveButton(R.string.order_payroll_save, (d, which) -> {
                    if (finalEditReceived != null) {
                        String text = getTrimmedText(finalEditReceived);
                        order.setReceivedPayoutOverride(text.isEmpty() ? null : parseOrNull(text));
                    }
                    if (finalEditCompleted != null) {
                        String text = getTrimmedText(finalEditCompleted);
                        order.setCompletedPayoutOverride(text.isEmpty() ? null : parseOrNull(text));
                    } else if (samePerson) {
                        order.setCompletedPayoutOverride(null);
                    }
                    Toast.makeText(requireContext(), R.string.order_payroll_saved_hint, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private Double parseOrNull(String text) {
        try {
            return Double.parseDouble(text.replace(",", "."));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String employeeName(List<Employee> employees, Integer id) {
        if (id == null || employees == null) return getString(R.string.employee_none);
        for (Employee e : employees) {
            if (e.getId() == id) return e.getName();
        }
        return getString(R.string.employee_none);
    }

    /**
     * Пункт 4: диалог добавления запчасти вручную — без выбора из списка склада и без
     * какого-либо резервирования/списания остатков. Позиция хранится с partId == 0,
     * что помечает её как «не связанную со складом» для остальной логики (пикер склада,
     * фильтрация при повторном открытии и т.д.).
     */
    /** Открывает фото на весь экран поверх текущего диалога; закрывается тапом. */
    private void showFullscreenPhoto(String path) {
        android.widget.ImageView fullView = new android.widget.ImageView(requireContext());
        fullView.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        fullView.setAdjustViewBounds(true);
        fullView.setImageURI(android.net.Uri.fromFile(new java.io.File(path)));
        AlertDialog fullDialog = new AlertDialog.Builder(requireContext())
                .setView(fullView)
                .create();
        fullView.setOnClickListener(v -> fullDialog.dismiss());
        fullDialog.show();
    }

    /**
     * Единая полоска миниатюр фото (используется и в форме заказа, и в деталях заказа).
     * Тап по миниатюре открывает фото на весь экран — ничего не подменяется и не исчезает
     * (в отличие от прежней механики, где тап по миниатюре подменял собой основное фото).
     * Если {@code onRemove} не null, у каждой миниатюры показывается крестик удаления.
     */
    private void renderPhotoThumbnails(LinearLayout container, List<String> photos,
                                        @Nullable java.util.function.Consumer<String> onRemove) {
        container.removeAllViews();
        int thumbSize = (int) (72 * getResources().getDisplayMetrics().density);
        int thumbMargin = (int) (8 * getResources().getDisplayMetrics().density);
        for (String path : photos) {
            android.widget.FrameLayout cell = new android.widget.FrameLayout(requireContext());
            LinearLayout.LayoutParams cellParams = new LinearLayout.LayoutParams(thumbSize, thumbSize);
            cellParams.setMarginEnd(thumbMargin);
            cell.setLayoutParams(cellParams);

            android.widget.ImageView thumb = new android.widget.ImageView(requireContext());
            thumb.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
            thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            thumb.setImageURI(android.net.Uri.fromFile(new java.io.File(path)));
            thumb.setOnClickListener(v -> showFullscreenPhoto(path));
            cell.addView(thumb);

            if (onRemove != null) {
                android.widget.ImageView remove = new android.widget.ImageView(requireContext());
                int removeSize = (int) (20 * getResources().getDisplayMetrics().density);
                android.widget.FrameLayout.LayoutParams removeParams =
                        new android.widget.FrameLayout.LayoutParams(removeSize, removeSize);
                removeParams.gravity = android.view.Gravity.TOP | android.view.Gravity.END;
                remove.setLayoutParams(removeParams);
                remove.setImageResource(android.R.drawable.ic_menu_close_clear_cancel);
                remove.setOnClickListener(v -> onRemove.accept(path));
                cell.addView(remove);
            }

            container.addView(cell);
        }
    }

    private void showAddManualPartDialog(List<OrderItem> selectedParts, TextView textSelectedParts, Runnable onModified) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad, pad / 2, pad, 0);

        EditText editName = new EditText(requireContext());
        editName.setHint(R.string.order_manual_part_name_hint);
        form.addView(editName);

        EditText editPrice = new EditText(requireContext());
        editPrice.setHint(R.string.order_manual_part_price_hint);
        editPrice.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(editPrice);

        EditText editCost = new EditText(requireContext());
        editCost.setHint(R.string.order_manual_part_cost_hint);
        editCost.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(editCost);

        EditText editQuantity = new EditText(requireContext());
        editQuantity.setHint(R.string.order_manual_part_quantity_hint);
        editQuantity.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        editQuantity.setText("1");
        form.addView(editQuantity);

        TextView note = new TextView(requireContext());
        note.setText(R.string.order_manual_part_note);
        note.setTextSize(12);
        note.setTextColor(androidx.core.content.ContextCompat.getColor(requireContext(), android.R.color.darker_gray));
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = pad / 2;
        note.setLayoutParams(noteParams);
        form.addView(note);

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.order_manual_part_dialog_title)
                .setView(form)
                .setPositiveButton(R.string.action_save, (d, which) -> {
                    String name = getTrimmedText(editName);
                    String priceText = getTrimmedText(editPrice);
                    if (name.isEmpty() || priceText.isEmpty()) {
                        Toast.makeText(requireContext(), R.string.order_manual_part_error_required, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double price;
                    try {
                        price = Double.parseDouble(priceText.replace(",", "."));
                    } catch (NumberFormatException e) {
                        Toast.makeText(requireContext(), R.string.order_manual_part_error_required, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    double cost = 0;
                    String costText = getTrimmedText(editCost);
                    if (!costText.isEmpty()) {
                        try { cost = Double.parseDouble(costText.replace(",", ".")); } catch (NumberFormatException ignored) {}
                    }
                    int quantity = 1;
                    String qtyText = getTrimmedText(editQuantity);
                    if (!qtyText.isEmpty()) {
                        try { quantity = Math.max(1, Integer.parseInt(qtyText)); } catch (NumberFormatException ignored) {}
                    }

                    OrderItem manualItem = new OrderItem(0, 0, name, quantity, price);
                    manualItem.setBuyCost(cost);
                    selectedParts.add(manualItem);
                    updateSelectedPartsText(selectedParts, textSelectedParts);
                    if (onModified != null) onModified.run();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /** Пункт 3: показывает выбор даты, затем времени, и сохраняет результат в holder[0]. */
    private void showDueAtPicker(Long[] dueAtHolder, Runnable onPicked) {
        Calendar initial = Calendar.getInstance();
        if (dueAtHolder[0] != null) initial.setTimeInMillis(dueAtHolder[0]);
        new android.app.DatePickerDialog(requireContext(), (dv, year, month, day) -> {
            new android.app.TimePickerDialog(requireContext(), (tv, hour, minute) -> {
                Calendar picked = Calendar.getInstance();
                picked.set(year, month, day, hour, minute, 0);
                picked.set(Calendar.MILLISECOND, 0);
                dueAtHolder[0] = picked.getTimeInMillis();
                onPicked.run();
            }, initial.get(Calendar.HOUR_OF_DAY), initial.get(Calendar.MINUTE), true).show();
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void showPartsPickerDialog(List<OrderItem> selectedParts, @Nullable List<OrderItem> originalOrderItems,
                                       TextView textSelectedParts, Runnable onModified) {
        androidx.lifecycle.LiveData<java.util.List<com.fixlist.data.database.entity.Part>> liveData =
                viewModel.getAllParts();

        liveData.observe(getViewLifecycleOwner(), new androidx.lifecycle.Observer<java.util.List<com.fixlist.data.database.entity.Part>>() {
            @Override
            public void onChanged(java.util.List<com.fixlist.data.database.entity.Part> parts) {
                liveData.removeObserver(this);

                if (parts == null || parts.isEmpty()) {
                    Toast.makeText(requireContext(), R.string.parts_empty_state, Toast.LENGTH_SHORT).show();
                    return;
                }

                OrderPartPickerAdapter pickerAdapter = new OrderPartPickerAdapter(total -> { });
                pickerAdapter.setParts(parts);
                pickerAdapter.setAlreadyDeducted(originalOrderItems);
                // ✅ Отмечаем уже добавленные в заказ запчасти галочкой и восстанавливаем
                // их количество — иначе при повторном открытии список выглядел так,
                // будто ничего не выбрано, хотя позиции уже есть в заказе.
                // Пункт 4: ручные позиции (partId == 0) в пикер не передаём — они не
                // относятся к складу и не должны отображаться там чекбоксом.
                List<OrderItem> warehouseSelected = new ArrayList<>();
                for (OrderItem item : selectedParts) {
                    if (item.getPartId() != 0) warehouseSelected.add(item);
                }
                pickerAdapter.preselect(warehouseSelected);

                androidx.appcompat.widget.SearchView partsSearchView = new androidx.appcompat.widget.SearchView(requireContext());
                partsSearchView.setQueryHint(getString(R.string.order_parts_search_hint));
                partsSearchView.setIconifiedByDefault(false);
                partsSearchView.setMaxWidth(Integer.MAX_VALUE);

                partsSearchView.setOnQueryTextListener(new androidx.appcompat.widget.SearchView.OnQueryTextListener() {
                    @Override
                    public boolean onQueryTextSubmit(String query) {
                        pickerAdapter.filter(query);
                        return true;
                    }

                    @Override
                    public boolean onQueryTextChange(String newText) {
                        pickerAdapter.filter(newText);
                        return true;
                    }
                });

                RecyclerView partsRecycler = new RecyclerView(requireContext());
                partsRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
                partsRecycler.setAdapter(pickerAdapter);
                partsRecycler.setPadding(16, 0, 16, 0);

                android.widget.LinearLayout container = new android.widget.LinearLayout(requireContext());
                container.setOrientation(android.widget.LinearLayout.VERTICAL);
                container.setPadding(0, 8, 0, 0);

                android.widget.LinearLayout.LayoutParams searchParams = new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                );
                searchParams.setMargins(16, 0, 16, 8);
                container.addView(partsSearchView, searchParams);

                android.widget.LinearLayout.LayoutParams recyclerParams = new android.widget.LinearLayout.LayoutParams(
                        android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                        0,
                        1f
                );
                container.addView(partsRecycler, recyclerParams);

                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.order_parts_dialog_title)
                        .setView(container)
                        .setPositiveButton(R.string.order_add_to_order, (d, which) -> {
                            if (!pickerAdapter.validateQuantities()) {
                                Toast.makeText(requireContext(),
                                        R.string.order_qty_invalid, Toast.LENGTH_SHORT).show();
                                return;
                            }
                            // Пункт 4: позиции, добавленные вручную (без привязки к складу,
                            // partId == 0), не участвуют в пикере склада — сохраняем их
                            // при замене списка складскими позициями, иначе они терялись бы
                            // при повторном открытии «Выбрать из склада».
                            List<OrderItem> manualItems = new ArrayList<>();
                            for (OrderItem item : selectedParts) {
                                if (item.getPartId() == 0) manualItems.add(item);
                            }
                            selectedParts.clear();
                            selectedParts.addAll(pickerAdapter.buildOrderItems());
                            selectedParts.addAll(manualItems);
                            updateSelectedPartsText(selectedParts, textSelectedParts);
                            if (onModified != null) onModified.run();
                        })
                        .setNegativeButton(R.string.action_cancel, (d, which) -> d.dismiss())
                        .create()
                        .show();
            }
        });
    }

    private void updateSelectedPartsText(List<OrderItem> selectedParts, TextView textView) {
        if (selectedParts.isEmpty()) {
            textView.setText(R.string.order_no_parts_selected);
        } else {
            StringBuilder sb = new StringBuilder();
            double total = 0;
            for (OrderItem item : selectedParts) {
                sb.append("• ").append(item.getPartName())
                        .append(" x").append(item.getQuantity())
                        .append(" = ").append(String.format("%.0f ₽", item.getTotal()))
                        .append("\n");
                total += item.getTotal();
            }
            sb.append("\n").append(getString(R.string.order_total_label))
                    .append(String.format("%.0f ₽", total));
            textView.setText(sb.toString());
        }
    }

    private void showOrderDetails(@NonNull Object orderOrOrderWithItems) {
        Order order;
        List<OrderItem> existingItems = null;

        if (orderOrOrderWithItems instanceof com.fixlist.data.database.model.OrderWithItems) {
            com.fixlist.data.database.model.OrderWithItems owi =
                    (com.fixlist.data.database.model.OrderWithItems) orderOrOrderWithItems;
            order = owi.order;
            existingItems = owi.items;
        } else {
            order = (Order) orderOrOrderWithItems;
        }

        if (existingItems != null) {
            showOrderDetailsDialog(order, existingItems);
            return;
        }

        final androidx.lifecycle.LiveData<List<OrderItem>> itemsLiveData =
                viewModel.getOrderItems(order.getId());

        itemsLiveData.observe(getViewLifecycleOwner(), new Observer<List<OrderItem>>() {
            @Override
            public void onChanged(List<OrderItem> items) {
                itemsLiveData.removeObserver(this);
                showOrderDetailsDialog(order, items != null ? items : new ArrayList<>());
            }
        });
    }

    private void showOrderDetailsDialog(Order order, List<OrderItem> items) {
        StringBuilder header = new StringBuilder();
        header.append(getString(R.string.order_detail_client, order.getClientName())).append("\n");

        BusinessProfile statusProfile = loadActiveProfile();
        String statusLang = OrderFormBuilder.detectLang(requireContext());
        String statusLabel = OrderStatuses.resolveLabel(requireContext(), statusProfile, order.getStatus(), statusLang);
        StringBuilder body = new StringBuilder();
        appendOrderFields(body, order, true);
        body.append(getString(R.string.order_detail_status, statusLabel)).append("\n");
        body.append(getString(R.string.order_payment_label, Order.getPaymentStatusText(requireContext(), order.getPaymentStatus()))).append("\n");
        body.append(getString(R.string.order_detail_created_at, formatTime(order.getCreatedAt()))).append("\n");
        body.append(getString(R.string.order_detail_status_changed_at,
                statusLabel,
                formatTime(order.getStatusChangedAt()))).append("\n");
        if (order.getDueAt() != null) {
            String dueLine = getString(R.string.order_detail_due_at, formatTime(order.getDueAt()));
            if (order.isOverdue()) {
                dueLine += " (" + getString(R.string.order_overdue_label) + ")";
            }
            body.append(dueLine).append("\n");
        }

        double totalAmount = 0;

        if (order.getWorkPrice() > 0) {
            body.append(getString(R.string.order_detail_work_price, order.getWorkPrice())).append("\n");
            totalAmount += order.getWorkPrice();
        }
        body.append("\n");

        boolean useStock = isStockEnabledForOrder(order, null);
        if (items != null && !items.isEmpty()) {
            body.append(getString(R.string.order_detail_parts)).append("\n");
            double partsTotal = 0;
            for (OrderItem item : items) {
                body.append("• ").append(item.getPartName())
                        .append(" x").append(item.getQuantity())
                        .append(" = ").append(String.format("%.0f ₽", item.getTotal()))
                        .append("\n");
                partsTotal += item.getTotal();
            }
            totalAmount += partsTotal;
            body.append("\n");
        } else if (useStock) {
            body.append(getString(R.string.order_detail_no_parts)).append("\n\n");
        }

        // Пункт 2: если сумма введена вручную, показываем именно её, а не автосумму
        if (order.getManualTotal() != null) {
            totalAmount = order.getManualTotal();
            body.append(getString(R.string.order_detail_total_manual, totalAmount));
        } else {
            body.append(getString(R.string.order_detail_total, totalAmount));
        }

        final AlertDialog[] detailsDialogHolder = new AlertDialog[1];
        View dialogView = buildOrderDetailsView(order, items, header.toString(), order.getClientPhone(),
                body.toString(), () -> {
                    if (detailsDialogHolder[0] != null) detailsDialogHolder[0].dismiss();
                });

        AlertDialog.Builder detailsBuilder = new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.order_detail_title))
                .setView(dialogView)
                .setPositiveButton(R.string.action_cancel, (d, which) -> d.dismiss());
        if (AccessManager.can(Permission.ORDERS_EDIT)) {
            detailsBuilder.setNeutralButton(R.string.order_action_edit, (d, which) -> showEditOrderDialog(order, items));
            detailsBuilder.setNegativeButton(R.string.action_delete, (d, which) -> showDeleteConfirmDialog(order));
        }
        AlertDialog detailsDialog = detailsBuilder.create();
        detailsDialogHolder[0] = detailsDialog;
        // Пункт 3: скруглённые края + тонкая оранжевая обводка для окна деталей заказа
        detailsDialog.show();
        if (detailsDialog.getWindow() != null) {
            detailsDialog.getWindow().setBackgroundDrawableResource(R.drawable.bg_dialog_rounded_orange);
        }
    }

    /**
     * Строит содержимое диалога деталей заказа: обычный текст сверху и снизу,
     * а строку телефона — отдельным TextView, доступным для копирования
     * долгим нажатием (как и в списке клиентов).
     */
    private View buildOrderDetailsView(Order order, List<OrderItem> items, String headerText, String phone,
                                       String bodyText, Runnable dismissDetails) {
        int pad = (int) (16 * getResources().getDisplayMetrics().density);

        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);

        TextView headerView = new TextView(requireContext());
        headerView.setText(headerText);
        headerView.setTextIsSelectable(true);
        root.addView(headerView);

        LinearLayout phoneRow = new LinearLayout(requireContext());
        phoneRow.setOrientation(LinearLayout.HORIZONTAL);
        phoneRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        phoneRow.setPadding(0, 0, 0, pad / 2);

        TextView phoneView = new TextView(requireContext());
        phoneView.setText(getString(R.string.order_detail_phone, phone));
        phoneView.setOnClickListener(v -> {
            if (phone == null || phone.isEmpty()) return;
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("phone", phone));
            Toast.makeText(requireContext(), R.string.order_phone_copied, Toast.LENGTH_SHORT).show();
        });
        phoneRow.addView(phoneView);

        android.widget.ImageView btnCall = new android.widget.ImageView(requireContext());
        btnCall.setImageResource(R.drawable.ic_call);
        int callSize = (int) (28 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams callParams = new LinearLayout.LayoutParams(callSize, callSize);
        callParams.setMarginStart(pad / 2);
        btnCall.setLayoutParams(callParams);
        btnCall.setPadding(4, 4, 4, 4);
        btnCall.setContentDescription(getString(R.string.action_call));
        android.util.TypedValue outValue = new android.util.TypedValue();
        requireContext().getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, outValue, true);
        btnCall.setBackgroundResource(outValue.resourceId);
        btnCall.setOnClickListener(v -> {
            if (phone == null || phone.isEmpty()) return;
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_DIAL,
                    android.net.Uri.parse("tel:" + phone));
            startActivity(intent);
        });
        phoneRow.addView(btnCall);

        root.addView(phoneRow);

        // Пункт 3 (правка): чекбокс «Оповещён» — сразу под номером телефона,
        // доступен прямо в окне деталей заказа без захода в режим редактирования (при праве ORDERS_EDIT).
        final boolean canEditOrder = AccessManager.can(Permission.ORDERS_EDIT);
        android.widget.CheckBox checkboxNotifiedDetail = new android.widget.CheckBox(requireContext());
        checkboxNotifiedDetail.setText(R.string.order_notified_checkbox);
        checkboxNotifiedDetail.setChecked(order.isNotified());
        checkboxNotifiedDetail.setEnabled(canEditOrder);
        LinearLayout.LayoutParams notifiedParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        notifiedParams.bottomMargin = pad / 2;
        checkboxNotifiedDetail.setLayoutParams(notifiedParams);
        if (canEditOrder) {
            checkboxNotifiedDetail.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked == order.isNotified()) return;
                order.setNotified(isChecked);
                viewModel.updateOrder(order, () -> {}, () -> {
                    // Откатываем чекбокс, если сохранить не удалось
                    order.setNotified(!isChecked);
                    checkboxNotifiedDetail.setChecked(!isChecked);
                    Toast.makeText(requireContext(), R.string.order_save_error, Toast.LENGTH_SHORT).show();
                });
            });
        }
        root.addView(checkboxNotifiedDetail);

        // Фото заказа — единая полоска миниатюр (без "главного" фото, которое раньше
        // подменялось при тапе по миниатюре и создавало ощущение, что первое фото
        // пропало). Тап по любой миниатюре открывает её на весь экран.
        List<String> allPhotos = order.getPhotoPathsList();
        if (!allPhotos.isEmpty()) {
            HorizontalScrollView photosScroll = new HorizontalScrollView(requireContext());
            photosScroll.setScrollBarSize(0);
            LinearLayout photosRow = new LinearLayout(requireContext());
            photosRow.setOrientation(LinearLayout.HORIZONTAL);
            renderPhotoThumbnails(photosRow, allPhotos, null);
            photosScroll.addView(photosRow);
            LinearLayout.LayoutParams photosScrollParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            photosScrollParams.topMargin = pad / 2;
            photosScrollParams.bottomMargin = pad / 2;
            photosScroll.setLayoutParams(photosScrollParams);
            root.addView(photosScroll);
        }

        TextView bodyView = new TextView(requireContext());
        bodyView.setText(bodyText);
        bodyView.setTextIsSelectable(true);
        root.addView(bodyView);


        // Быстрая смена статуса без открытия всей формы редактирования (при наличии ORDERS_EDIT)
        if (canEditOrder) {
            MaterialButton btnStatus = new MaterialButton(requireContext(),
                    null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnStatus.setText(R.string.order_change_status_button);
            btnStatus.setAllCaps(false);
            LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            statusParams.topMargin = pad;
            btnStatus.setLayoutParams(statusParams);
            btnStatus.setOnClickListener(v -> showChangeStatusDialog(order, dismissDetails));
            root.addView(btnStatus);
        }

        // Отправка квитанции/сметы клиенту в любой мессенджер через системный ACTION_SEND
        MaterialButton btnShareReceipt = new MaterialButton(requireContext(),
                null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnShareReceipt.setText(R.string.order_share_receipt_button);
        btnShareReceipt.setAllCaps(false);
        LinearLayout.LayoutParams shareParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        shareParams.topMargin = pad / 2;
        btnShareReceipt.setLayoutParams(shareParams);
        btnShareReceipt.setOnClickListener(v -> shareOrderReceipt(order, items));
        root.addView(btnShareReceipt);

        // Кнопка напоминания клиенту — только для готовых заказов (статус 3)
        if (order.getStatus() == 3) {
            MaterialButton btnRemind = new MaterialButton(requireContext(),
                    null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnRemind.setText(R.string.order_remind_client);
            btnRemind.setAllCaps(false);
            LinearLayout.LayoutParams remindParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            remindParams.topMargin = pad / 2;
            btnRemind.setLayoutParams(remindParams);
            btnRemind.setOnClickListener(v -> {
                String smsText = getString(R.string.order_ready_sms_text,
                        order.getClientName(), order.getDeviceInfo());
                android.content.Intent smsIntent = new android.content.Intent(
                        android.content.Intent.ACTION_SENDTO,
                        android.net.Uri.parse("smsto:" + phone));
                smsIntent.putExtra("sms_body", smsText);
                try {
                    startActivity(smsIntent);
                    // Пункт 7: статус «Оповещён» ставится автоматически при нажатии «Оповестить» (если есть право правки)
                    if (canEditOrder && !order.isNotified()) {
                        order.setNotified(true);
                        checkboxNotifiedDetail.setChecked(true);
                        viewModel.updateOrder(order, () -> {}, () -> {});
                    }
                } catch (Exception e) {
                    Toast.makeText(requireContext(), R.string.order_sms_app_missing, Toast.LENGTH_SHORT).show();
                }
            });
            root.addView(btnRemind);
        }

        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(root);
        return scroll;
    }

    private void showDeleteConfirmDialog(Order order) {
        if (!AccessManager.can(Permission.ORDERS_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_confirm_delete_order)
                .setMessage(getString(R.string.order_delete_confirm_message, order.getId()))
                .setPositiveButton(R.string.action_delete, (d, which) -> {
                    List<String> photosToDelete = order.getPhotoPathsList();
                    viewModel.deleteOrder(order,
                            () -> {
                                // Заказ удалён — удаляем и его фото с диска, иначе файл
                                // останется сиротой навсегда (см. аудит: PhotoStorageHelper.delete()
                                // раньше нигде не вызывался).
                                for (String photo : photosToDelete) {
                                    com.fixlist.utils.PhotoStorageHelper.delete(photo);
                                }
                                Toast.makeText(requireContext(), R.string.order_deleted, Toast.LENGTH_SHORT).show();
                            },
                            () -> Toast.makeText(requireContext(), R.string.order_save_error, Toast.LENGTH_SHORT).show()
                    );
                })
                .setNegativeButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .show();
    }

    private void shareOrderReceipt(Order order, @Nullable List<OrderItem> items) {
        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.order_receipt_header, order.getId())).append("\n");
        sb.append(getString(R.string.order_detail_created_at, formatTime(order.getCreatedAt()))).append("\n");
        if (order.getClientName() != null && !order.getClientName().trim().isEmpty()) {
            sb.append(getString(R.string.order_detail_client, order.getClientName().trim())).append("\n");
        }
        if (order.getClientPhone() != null && !order.getClientPhone().trim().isEmpty()) {
            sb.append(getString(R.string.order_detail_phone, order.getClientPhone().trim())).append("\n");
        }
        appendOrderFields(sb, order, false);
        BusinessProfile statusProfile = loadActiveProfile();
        String statusLang = OrderFormBuilder.detectLang(requireContext());
        sb.append(getString(R.string.order_detail_status,
                OrderStatuses.resolveLabel(requireContext(), statusProfile, order.getStatus(), statusLang))).append("\n");
        sb.append(getString(R.string.order_payment_label, Order.getPaymentStatusText(requireContext(), order.getPaymentStatus()))).append("\n");
        if (order.getDueAt() != null) {
            sb.append(getString(R.string.order_detail_due_at, formatTime(order.getDueAt()))).append("\n");
        }

        double totalAmount = 0;
        if (order.getWorkPrice() > 0) {
            sb.append("\n").append(getString(R.string.order_detail_work_price, order.getWorkPrice())).append("\n");
            totalAmount += order.getWorkPrice();
        }
        if (items != null && !items.isEmpty()) {
            sb.append("\n").append(getString(R.string.order_detail_parts)).append("\n");
            for (OrderItem item : items) {
                sb.append("• ").append(item.getPartName())
                        .append(" x").append(item.getQuantity())
                        .append(" = ").append(String.format(Locale.getDefault(), "%.0f ₽", item.getTotal()))
                        .append("\n");
                totalAmount += item.getTotal();
            }
        }
        sb.append("\n");
        if (order.getManualTotal() != null) {
            sb.append(getString(R.string.order_detail_total, order.getManualTotal()));
        } else {
            sb.append(getString(R.string.order_detail_total, totalAmount));
        }

        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_TEXT, sb.toString());
        startActivity(Intent.createChooser(sendIntent, getString(R.string.order_share_receipt_chooser)));
    }

    private void showChangeStatusDialog(Order order, @Nullable Runnable afterUpdated) {
        if (!AccessManager.can(Permission.ORDERS_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        final BusinessProfile statusProfile = loadActiveProfile();
        final String statusLang = OrderFormBuilder.detectLang(requireContext());
        final List<StatusDef> statusOptions = OrderStatuses.selectableStatuses(statusProfile, order.getStatus());
        CharSequence[] labels = new CharSequence[statusOptions.size()];
        int checkedIndex = 0;
        for (int i = 0; i < statusOptions.size(); i++) {
            StatusDef s = statusOptions.get(i);
            labels[i] = OrderStatuses.resolveLabel(requireContext(), statusProfile, s.code, statusLang);
            if (s.code == order.getStatus()) {
                checkedIndex = i;
            }
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.order_status_label)
                .setSingleChoiceItems(labels, checkedIndex, (dialog, which) -> {
                    if (which < 0 || which >= statusOptions.size()) return;
                    int newCode = statusOptions.get(which).code;
                    String oldStatusText = OrderStatuses.resolveLabel(
                            requireContext(), statusProfile, order.getStatus(), statusLang);
                    order.setStatus(newCode);
                    String newStatusText = OrderStatuses.resolveLabel(
                            requireContext(), statusProfile, newCode, statusLang);
                    viewModel.updateOrder(order,
                            () -> {
                                HistoryLogger.logOrderStatusChanged(requireContext(),
                                        order.getClientName() + " (#" + order.getId() + ")",
                                        oldStatusText, newStatusText);
                                dialog.dismiss();
                                if (afterUpdated != null) afterUpdated.run();
                                Toast.makeText(requireContext(), R.string.order_saved_success, Toast.LENGTH_SHORT).show();
                            },
                            () -> Toast.makeText(requireContext(), R.string.order_save_error, Toast.LENGTH_SHORT).show()
                    );
                })
                .setNegativeButton(R.string.order_cancel, (d, which) -> d.dismiss())
                .show();
    }

    /** Загружает текущий активный профиль бизнеса из SharedPreferences. */
    private BusinessProfile loadActiveProfile() {
        SharedPreferences prefs = requireContext().getSharedPreferences(ProfileStore.PREFS_NAME, Context.MODE_PRIVATE);
        return ProfileStore.load(prefs);
    }

    @NonNull
    private static String getTrimmedText(@NonNull EditText editText) {
        CharSequence s = editText.getText();
        return s != null ? s.toString().trim() : "";
    }

    /** Форматирует сумму для предзаполнения поля ввода: без ".0" для целых чисел. */
    private static String formatAmountForInput(double amount) {
        if (amount == Math.rint(amount)) {
            return String.valueOf((long) amount);
        }
        return String.valueOf(amount);
    }

    /**
     * Проверяет, включён ли склад для указанного заказа.
     * Для заказа из существующего профиля берётся {@code useStock} этого профиля; если заказ новый
     * или его пользовательский профиль был удалён — берётся {@code useStock} текущего активного профиля.
     */
    private boolean isStockEnabledForOrder(@Nullable Order order, @Nullable BusinessProfile formProfile) {
        SharedPreferences prefs = requireContext().getSharedPreferences(ProfileStore.PREFS_NAME, Context.MODE_PRIVATE);
        if (order == null) {
            return formProfile != null ? formProfile.useStock : ProfileStore.load(prefs).useStock;
        }
        String presetKey = OrderFieldCodec.presetOf(order);
        if (presetKey != null && ProfileStore.exists(prefs, presetKey)) {
            if (formProfile != null && presetKey.equals(formProfile.presetKey)) {
                return formProfile.useStock;
            }
            return ProfileStore.load(prefs, presetKey).useStock;
        }
        return ProfileStore.load(prefs).useStock;
    }

    /**
     * Добавляет в текст деталей заказа или квитанции все заполненные поля заказа без дублирования.
     * Для заказов с {@code customFields} (в том числе созданных в удалённых кастомных профилях)
     * использует {@link OrderFieldCodec#readRawDisplayEntries(Order, BusinessProfile, String)}.
     */
    private void appendOrderFields(StringBuilder target, Order order, boolean addTrailingBlankLine) {
        String customFields = order.getCustomFields();
        if (customFields != null && !customFields.trim().isEmpty()) {
            SharedPreferences prefs = requireContext().getSharedPreferences(ProfileStore.PREFS_NAME, Context.MODE_PRIVATE);
            String lang = OrderFormBuilder.detectLang(requireContext());
            String presetKey = OrderFieldCodec.presetOf(order);
            BusinessProfile profile = (presetKey != null && ProfileStore.exists(prefs, presetKey))
                    ? ProfileStore.load(prefs, presetKey)
                    : null;
            Map<String, String> entries = OrderFieldCodec.readRawDisplayEntries(order, profile, lang);
            if (!entries.isEmpty()) {
                for (Map.Entry<String, String> entry : entries.entrySet()) {
                    String key = entry.getKey();
                    String val = entry.getValue();
                    if (val == null || val.trim().isEmpty()) continue;
                    if ("deviceInfo".equals(key)) {
                        target.append(getString(R.string.order_detail_device, val.trim())).append("\n");
                    } else if ("problem".equals(key)) {
                        target.append(getString(R.string.order_detail_problem, val.trim())).append("\n");
                    } else {
                        target.append(key).append(": ").append(val.trim()).append("\n");
                    }
                }
                if (addTrailingBlankLine) target.append("\n");
                return;
            }
        }

        // Запасной путь для старых заказов без customFields (или если записей нет).
        String device = order.getDeviceInfo() != null ? order.getDeviceInfo().trim() : "";
        String problem = order.getProblem() != null ? order.getProblem().trim() : "";
        boolean appended = false;
        if (!device.isEmpty()) {
            target.append(getString(R.string.order_detail_device, device)).append("\n");
            appended = true;
        }
        if (!problem.isEmpty()) {
            target.append(getString(R.string.order_detail_problem, problem)).append("\n");
            appended = true;
        }
        if (addTrailingBlankLine && appended) {
            target.append("\n");
        }
    }
}