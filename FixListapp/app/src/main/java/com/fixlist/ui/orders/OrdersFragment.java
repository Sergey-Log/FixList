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
import com.fixlist.data.database.entity.CashOperation;
import com.fixlist.data.database.entity.Client;
import com.fixlist.data.database.entity.Employee;
import com.fixlist.data.database.entity.Order;
import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.data.database.model.OrderWithItems;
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
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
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
    // Временное хранилище выбранного фото, пока диалог открыт (между launcher и сохранением заказа)
    private String pendingPhotoPath;
    private android.widget.ImageView currentPhotoImageView;
    private MaterialButton currentBtnRemovePhoto;

    private RecyclerView recyclerView;
    private OrderAdapter adapter;
    private ExtendedFloatingActionButton fabAddOrder;
    private TextView emptyStateText;
    private SearchView searchView;

    // Поля статистики
    private TextView statTotalOrders;
    private TextView statTotalAmount;
    private TextView statReady;
    private TextView statProfit;
    private TextView statCash;
    private double currentPaidTotal = 0;
    private double currentWithdrawn = 0;

    private List<OrderWithItems> allOrders = new ArrayList<>();
    /** null = сортировка по умолчанию (как из БД: выданные и оплаченные — вниз, остальные по дате). */
    private String currentSortMode = null;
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
                new androidx.activity.result.contract.ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri == null) return;
                    String localPath = com.fixlist.utils.PhotoStorageHelper
                            .copyToLocalStorage(requireContext(), uri);
                    if (localPath == null) {
                        Toast.makeText(requireContext(), "Не удалось сохранить фото", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    pendingPhotoPath = localPath;
                    if (currentPhotoImageView != null) {
                        currentPhotoImageView.setImageURI(android.net.Uri.fromFile(new java.io.File(localPath)));
                        currentPhotoImageView.setVisibility(View.VISIBLE);
                    }
                    if (currentBtnRemovePhoto != null) {
                        currentBtnRemovePhoto.setVisibility(View.VISIBLE);
                    }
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
                                Toast.makeText(requireContext(), "Отчёт сохранён", Toast.LENGTH_SHORT).show();
                            }
                        } catch (IOException e) {
                            Toast.makeText(requireContext(), "Ошибка сохранения: " + e.getMessage(), Toast.LENGTH_LONG).show();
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
        View layoutStats = view.findViewById(R.id.layout_stats);
        layoutStats.setOnClickListener(v -> showCashDialog());

        setupRecyclerView();
        setupViewModel();
        setupFab();
        setupSearch();
        setupShiftReportButton(view);
    }

    public void generateShiftReport() {
        if (!com.fixlist.utils.PremiumAccessGate.isPremiumAvailable(requireContext())) {
            Toast.makeText(requireContext(), com.fixlist.utils.PremiumAccessGate.getUnavailableMessageRes(), Toast.LENGTH_SHORT).show();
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
            if (!com.fixlist.utils.PremiumAccessGate.isPremiumAvailable(requireContext())) {
                Toast.makeText(requireContext(), com.fixlist.utils.PremiumAccessGate.getUnavailableMessageRes(), Toast.LENGTH_SHORT).show();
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
            String problem = order.order.getProblem();
            if (problem != null && !problem.trim().isEmpty()) {
                sb.append(getString(R.string.shift_report_order_problem, problem.trim())).append("\n");
            }
        }

        // Раздел «Выплаты» строится асинхронно — нужны сотрудники из БД
        new Thread(() -> {
            java.util.List<com.fixlist.data.database.entity.Employee> employees =
                    com.fixlist.data.database.AppDatabase.getInstance(requireContext())
                            .employeeDao().getAllSync();
            java.util.Map<Integer, String> idToName = new java.util.HashMap<>();
            for (com.fixlist.data.database.entity.Employee e : employees) {
                idToName.put(e.getId(), e.getName());
            }

            android.content.SharedPreferences prefs = requireContext()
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

            StringBuilder payoutSb = new StringBuilder();
            payoutSb.append("\n").append(getString(R.string.shift_report_payouts_title)).append("\n");
            if (result.employeeTotals.isEmpty()) {
                payoutSb.append(getString(R.string.shift_report_no_payouts)).append("\n");
            } else {
                for (java.util.Map.Entry<Integer, Double> entry : result.employeeTotals.entrySet()) {
                    String name = idToName.get(entry.getKey());
                    if (name == null) name = getString(R.string.employee_none);
                    payoutSb.append("• ").append(name).append(": ")
                            .append(String.format("%.0f ₽", entry.getValue())).append("\n");
                }
            }
            payoutSb.append(getString(R.string.shift_report_owner_share,
                    String.format("%.0f ₽", result.ownerTotal))).append("\n");

            java.util.List<com.fixlist.data.database.entity.CashOperation> allCashOps =
                    com.fixlist.data.database.AppDatabase.getInstance(requireContext())
                            .cashOperationDao().getAllSync();
            java.util.List<com.fixlist.data.database.entity.CashOperation> periodCashOps = new java.util.ArrayList<>();
            double totalWithdrawn = 0;
            for (com.fixlist.data.database.entity.CashOperation op : allCashOps) {
                if (op.getTimestamp() >= startTime && op.getTimestamp() <= endTime) {
                    periodCashOps.add(op);
                    totalWithdrawn += op.getAmount();
                }
            }
            payoutSb.append("\n").append(getString(R.string.shift_report_withdrawals_title)).append("\n");
            if (periodCashOps.isEmpty()) {
                payoutSb.append(getString(R.string.shift_report_no_withdrawals)).append("\n");
            } else {
                for (com.fixlist.data.database.entity.CashOperation op : periodCashOps) {
                    payoutSb.append(getString(R.string.shift_report_withdrawal_line,
                            String.format("%.0f ₽", op.getAmount()), op.getDescription())).append("\n");
                }
                payoutSb.append(getString(R.string.shift_report_withdrawals_total,
                        String.format("%.0f ₽", totalWithdrawn))).append("\n");
            }

            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                final String report = sb.toString() + payoutSb;
                showShiftReportDialog(report);
            });
        }).start();
    }

    private void showShiftReportDialog(String report) {
        new AlertDialog.Builder(requireContext())
                .setMessage(report)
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

        final double[] balanceHolder = {currentPaidTotal - currentWithdrawn};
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

        if (operations != null) {
            for (CashOperation op : operations) {
                LinearLayout row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(0, pad / 4, 0, pad / 4);

                TextView opText = new TextView(requireContext());
                opText.setText(getString(R.string.cash_operation_line,
                        op.getDescription(), op.getAmount(), df.format(op.getTimestamp())));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
                opText.setLayoutParams(lp);
                row.addView(opText);

                android.widget.ImageView btnDelete = new android.widget.ImageView(requireContext());
                btnDelete.setImageResource(android.R.drawable.ic_menu_delete);
                btnDelete.setOnClickListener(v -> {
                    // Удаляем сразу и из БД, и из открытого списка — без ожидания переоткрытия диалога
                    operationsList.removeView(row);
                    balanceHolder[0] += op.getAmount();
                    balanceView.setText(getString(R.string.cash_balance, balanceHolder[0]));
                    empty.setVisibility(operationsList.getChildCount() == 0 ? View.VISIBLE : View.GONE);
                    deleteCashOperation(op);
                });
                row.addView(btnDelete);

                operationsList.addView(row);
            }
        }

        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(root);

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setView(scroll)
                .setPositiveButton(R.string.cash_add_operation, (d, which) -> showAddCashOperationDialog())
                .setNeutralButton(R.string.cash_history, (d, which) -> showCashHistoryDialog())
                .create();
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
                        sb.append(df.format(log.getTimestamp())).append(" — ").append(line).append("\n");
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
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);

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
            CashOperation op = new CashOperation(amount, description);
            new Thread(() -> com.fixlist.data.database.AppDatabase
                    .getInstance(requireContext()).cashOperationDao().insert(op)).start();
            com.fixlist.utils.HistoryLogger.logCashAdded(requireContext(),
                    description + " — " + String.format("%.0f ₽", amount));
            dialog.dismiss();
        }));

        dialog.show();
    }

    private void deleteCashOperation(CashOperation op) {
        new Thread(() -> com.fixlist.data.database.AppDatabase
                .getInstance(requireContext()).cashOperationDao().delete(op)).start();
        com.fixlist.utils.HistoryLogger.logCashDeleted(requireContext(),
                op.getDescription() + " — " + String.format("%.0f ₽", op.getAmount()));
        Toast.makeText(requireContext(), R.string.cash_operation_deleted, Toast.LENGTH_SHORT).show();
    }

    private void updateCashDisplay() {
        if (statCash == null) return;
        double balance = currentPaidTotal - currentWithdrawn;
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
        String lowerQuery = query.toLowerCase().trim();

        List<OrderWithItems> filtered = new ArrayList<>();
        for (OrderWithItems order : allOrders) {
            if (order == null || order.order == null) continue;

            String clientName = order.order.getClientName() != null ?
                    order.order.getClientName().toLowerCase() : "";
            String device = order.order.getDeviceInfo() != null ?
                    order.order.getDeviceInfo().toLowerCase() : "";
            String orderId = String.valueOf(order.order.getId());

            if (clientName.contains(lowerQuery) ||
                    device.contains(lowerQuery) ||
                    orderId.contains(lowerQuery)) {
                filtered.add(order);
            }
        }

        applySort(filtered);
        adapter.submitList(filtered);
        emptyStateText.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);

        updateStats(filtered);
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
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        recyclerView.setAdapter(adapter);
    }

    private void setupViewModel() {
        viewModel = new ViewModelProvider(this, new OrderViewModelFactory(requireContext()))
                .get(OrderViewModel.class);

        viewModel.getAllOrdersWithItems().observe(getViewLifecycleOwner(), ordersWithItems -> {
            if (ordersWithItems != null) {
                allOrders = ordersWithItems;
                applySort(ordersWithItems);
                adapter.submitList(ordersWithItems);
                emptyStateText.setVisibility(ordersWithItems.isEmpty() ? View.VISIBLE : View.GONE);

                updateStats(ordersWithItems);
            }
        });

        com.fixlist.data.database.AppDatabase.getInstance(requireContext())
                .cashOperationDao().getTotalWithdrawn()
                .observe(getViewLifecycleOwner(), withdrawn -> {
                    currentWithdrawn = withdrawn != null ? withdrawn : 0;
                    updateCashDisplay();
                });
    }

    private void setupFab() {
        fabAddOrder.setOnClickListener(v -> showCreateOrderDialog());
    }

    private void showCreateOrderDialog() {
        showOrderDialog(null, null);
    }

    private void showEditOrderDialog(Order order, List<OrderItem> orderItems) {
        showOrderDialog(order, orderItems);
    }

    // ============================================================
    // ✅ НОВЫЕ МЕТОДЫ ДЛЯ ДИНАМИЧЕСКИХ ПОЛЕЙ ПОД ТИП БИЗНЕСА
    // ============================================================

    /**
     * Получает тип бизнеса из настроек.
     */
    private String getBusinessType() {
        SharedPreferences prefs = requireContext().getSharedPreferences("fixlist_settings", Context.MODE_PRIVATE);
        return prefs.getString("business_type", "mobile_repair");
    }

    /**
     * Загружает layout для выбранного типа бизнеса в контейнер.
     */
    private void setupBusinessFields(ViewGroup container, @Nullable Order order) {
        String businessType = getBusinessType();
        container.removeAllViews();

        int layoutResId;
        switch (businessType) {
            case "auto_service":
                layoutResId = R.layout.layout_order_auto_service;
                break;
            case "laundry":
                layoutResId = R.layout.layout_order_laundry;
                break;
            case "tailoring":
                layoutResId = R.layout.layout_order_tailoring;
                break;
            default:
                layoutResId = R.layout.layout_order_mobile_repair;
                break;
        }

        LayoutInflater.from(requireContext()).inflate(layoutResId, container, true);

        if (order != null) {
            fillBusinessFields(businessType, container, order);
        }
    }

    /**
     * Заполняет динамические поля при редактировании.
     */
    private void fillBusinessFields(String businessType, ViewGroup container, Order order) {
        String device = order.getDeviceInfo() != null ? order.getDeviceInfo() : "";
        String problem = order.getProblem() != null ? order.getProblem() : "";

        switch (businessType) {
            case "auto_service":
                EditText editModel = container.findViewById(R.id.edit_auto_model);
                EditText editVin = container.findViewById(R.id.edit_auto_vin);
                EditText editPlate = container.findViewById(R.id.edit_auto_plate);
                EditText editMileage = container.findViewById(R.id.edit_auto_mileage);
                EditText editWorkType = container.findViewById(R.id.edit_auto_work_type);

                if (editModel != null) editModel.setText(extractValue(device, "Марка:"));
                if (editVin != null) editVin.setText(extractValue(device, "VIN:"));
                if (editPlate != null) editPlate.setText(extractValue(device, "Гос.номер:"));
                if (editMileage != null) editMileage.setText(extractValue(device, "Пробег:"));
                if (editWorkType != null) editWorkType.setText(problem);
                break;

            case "laundry":
                EditText editItem = container.findViewById(R.id.edit_laundry_item);
                EditText editQuantity = container.findViewById(R.id.edit_laundry_quantity);
                EditText editFabric = container.findViewById(R.id.edit_laundry_fabric);
                EditText editStain = container.findViewById(R.id.edit_laundry_stain);
                EditText editUrgency = container.findViewById(R.id.edit_laundry_urgency);

                if (editItem != null) editItem.setText(extractValue(device, "Тип:"));
                if (editQuantity != null) editQuantity.setText(extractValue(device, "Кол-во:"));
                if (editFabric != null) editFabric.setText(extractValue(device, "Ткань:"));
                if (editStain != null) editStain.setText(extractValue(problem, "Загрязнение:"));
                if (editUrgency != null) editUrgency.setText(extractValue(problem, "Срочность:"));
                break;

            case "tailoring":
                EditText editTailorItem = container.findViewById(R.id.edit_tailor_item);
                EditText editSize = container.findViewById(R.id.edit_tailor_size);
                EditText editService = container.findViewById(R.id.edit_tailor_service);
                EditText editMaterial = container.findViewById(R.id.edit_tailor_material);
                EditText editDescription = container.findViewById(R.id.edit_tailor_description);

                if (editTailorItem != null) editTailorItem.setText(extractValue(device, "Тип:"));
                if (editSize != null) editSize.setText(extractValue(device, "Размер:"));
                if (editService != null) editService.setText(extractValue(problem, "Услуга:"));
                if (editMaterial != null) editMaterial.setText(extractValue(device, "Материал:"));
                if (editDescription != null) editDescription.setText(extractValue(problem, "Описание:"));
                break;

            default:
                EditText editDevice = container.findViewById(R.id.edit_text_device);
                EditText editProblem = container.findViewById(R.id.edit_text_problem);
                if (editDevice != null) editDevice.setText(device);
                if (editProblem != null) editProblem.setText(problem);
                break;
        }
    }

    /**
     * Извлекает значение из строки формата "Ключ: значение".
     */
    private String extractValue(String text, String key) {
        if (text == null || !text.contains(key)) return "";
        int start = text.indexOf(key) + key.length();
        int end = text.indexOf(",", start);
        if (end == -1) end = text.length();
        return text.substring(start, end).trim();
    }

    /**
     * Сохраняет данные из динамических полей в Order.
     */
    private void saveBusinessFields(String businessType, ViewGroup container, Order order) {
        switch (businessType) {
            case "auto_service":
                EditText editModel = container.findViewById(R.id.edit_auto_model);
                EditText editVin = container.findViewById(R.id.edit_auto_vin);
                EditText editPlate = container.findViewById(R.id.edit_auto_plate);
                EditText editMileage = container.findViewById(R.id.edit_auto_mileage);
                EditText editWorkType = container.findViewById(R.id.edit_auto_work_type);

                String device = "Марка: " + getTrimmedText(editModel) +
                        ", VIN: " + getTrimmedText(editVin) +
                        ", Гос.номер: " + getTrimmedText(editPlate) +
                        ", Пробег: " + getTrimmedText(editMileage);
                order.setDeviceInfo(device);
                order.setProblem(getTrimmedText(editWorkType));
                break;

            case "laundry":
                EditText editItem = container.findViewById(R.id.edit_laundry_item);
                EditText editQuantity = container.findViewById(R.id.edit_laundry_quantity);
                EditText editFabric = container.findViewById(R.id.edit_laundry_fabric);
                EditText editStain = container.findViewById(R.id.edit_laundry_stain);
                EditText editUrgency = container.findViewById(R.id.edit_laundry_urgency);

                device = "Тип: " + getTrimmedText(editItem) +
                        ", Кол-во: " + getTrimmedText(editQuantity) +
                        ", Ткань: " + getTrimmedText(editFabric);
                String problem = "Загрязнение: " + getTrimmedText(editStain) +
                        ", Срочность: " + getTrimmedText(editUrgency);
                order.setDeviceInfo(device);
                order.setProblem(problem);
                break;

            case "tailoring":
                EditText editTailorItem = container.findViewById(R.id.edit_tailor_item);
                EditText editSize = container.findViewById(R.id.edit_tailor_size);
                EditText editService = container.findViewById(R.id.edit_tailor_service);
                EditText editMaterial = container.findViewById(R.id.edit_tailor_material);
                EditText editDescription = container.findViewById(R.id.edit_tailor_description);

                device = "Тип: " + getTrimmedText(editTailorItem) +
                        ", Размер: " + getTrimmedText(editSize) +
                        ", Материал: " + getTrimmedText(editMaterial);
                problem = "Услуга: " + getTrimmedText(editService) +
                        ", Описание: " + getTrimmedText(editDescription);
                order.setDeviceInfo(device);
                order.setProblem(problem);
                break;

            default:
                EditText editDevice = container.findViewById(R.id.edit_text_device);
                EditText editProblem = container.findViewById(R.id.edit_text_problem);
                order.setDeviceInfo(getTrimmedText(editDevice));
                order.setProblem(getTrimmedText(editProblem));
                break;
        }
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
        new Thread(() -> {
            List<Employee> employees = com.fixlist.data.database.AppDatabase
                    .getInstance(requireContext()).employeeDao().getAllSync();
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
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

    private void setupClientPhoneAutocomplete(AutoCompleteTextView editClientPhone, EditText editClientName) {
        new Thread(() -> {
            List<Client> clients = com.fixlist.data.database.AppDatabase
                    .getInstance(requireContext()).clientDao().getAllClientsSync();
            List<String> phones = new ArrayList<>();
            Map<String, String> phoneToName = new HashMap<>();
            for (Client c : clients) {
                if (c.getPhone() != null && !c.getPhone().isEmpty()) {
                    phones.add(c.getPhone());
                    phoneToName.put(c.getPhone(), c.getName());
                }
            }
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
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
                });
            });
        }).start();
    }

    private void showOrderDialog(@Nullable Order originalOrder, @Nullable List<OrderItem> orderItems) {
        // Работаем с независимой копией, чтобы не мутировать объект,
        // на который ссылается адаптер списка (иначе DiffUtil не увидит изменений)
        final Order order = (originalOrder != null) ? new Order(originalOrder) : null;

        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_create_order, null);

        EditText editClientName = form.findViewById(R.id.edit_text_client_name);
        AutoCompleteTextView editClientPhone = form.findViewById(R.id.edit_text_client_phone);
        PhoneNumberFormatter.attach(editClientPhone);
        setupClientPhoneAutocomplete(editClientPhone, editClientName);
        Spinner spinnerStatus = form.findViewById(R.id.spinner_order_status);
        Spinner spinnerPaymentStatus = form.findViewById(R.id.spinner_payment_status);
        Spinner spinnerReceivedBy = form.findViewById(R.id.spinner_received_by);
        Spinner spinnerCompletedBy = form.findViewById(R.id.spinner_completed_by);
        EditText editWorkPrice = form.findViewById(R.id.edit_text_work_price);
        android.widget.ImageView imagePhoto = form.findViewById(R.id.image_order_photo);
        MaterialButton btnAttachPhoto = form.findViewById(R.id.btn_attach_photo);

        // ✅ Контейнер для динамических полей
        ViewGroup containerBusinessFields = form.findViewById(R.id.container_business_fields);

        currentPhotoImageView = imagePhoto;
        pendingPhotoPath = null;

        MaterialButton btnRemovePhoto = form.findViewById(R.id.btn_remove_photo);
        currentBtnRemovePhoto = btnRemovePhoto;

        btnAttachPhoto.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));

        if (btnRemovePhoto != null) {
            btnRemovePhoto.setOnClickListener(v -> {
                pendingPhotoPath = null;
                imagePhoto.setImageURI(null);
                imagePhoto.setVisibility(View.GONE);
                btnRemovePhoto.setVisibility(View.GONE);
                Toast.makeText(requireContext(), getString(R.string.order_photo_deleted), Toast.LENGTH_SHORT).show();
            });
        }

        ArrayAdapter<CharSequence> statusAdapter = ArrayAdapter.createFromResource(
                requireContext(),
                R.array.order_status_labels,
                android.R.layout.simple_spinner_dropdown_item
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

        boolean isEdit = (order != null);
        if (isEdit) {
            editClientName.setText(order.getClientName());
            editClientPhone.setText(order.getClientPhone());
            spinnerStatus.setSelection(order.getStatus());
            spinnerPaymentStatus.setSelection(order.getPaymentStatus());
            if (order.getWorkPrice() > 0) editWorkPrice.setText(String.valueOf((int) order.getWorkPrice()));
            if (order.getPhotoPath() != null) {
                pendingPhotoPath = order.getPhotoPath();
                imagePhoto.setImageURI(android.net.Uri.fromFile(new java.io.File(order.getPhotoPath())));
                imagePhoto.setVisibility(View.VISIBLE);
                if (currentBtnRemovePhoto != null) {
                    currentBtnRemovePhoto.setVisibility(View.VISIBLE);
                }
            }
        } else {
            spinnerStatus.setSelection(0);
            spinnerPaymentStatus.setSelection(0);
        }

        View partsSection = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_order_parts_header, null);
        ViewGroup rootLayout = (ViewGroup) ((android.widget.ScrollView) form).getChildAt(0);
        rootLayout.addView(partsSection);

        android.widget.Button btnSelectParts = partsSection.findViewById(R.id.btn_select_parts);
        TextView textSelectedParts = partsSection.findViewById(R.id.text_selected_parts);

        List<OrderItem> selectedParts = new ArrayList<>();

        if (isEdit && orderItems != null) {
            selectedParts.addAll(orderItems);
            updateSelectedPartsText(selectedParts, textSelectedParts);
        }

        btnSelectParts.setOnClickListener(v -> showPartsPickerDialog(selectedParts, textSelectedParts));

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(isEdit ? "Редактирование" : getString(R.string.order_create_title))
                .setView(form)
                .setPositiveButton(R.string.order_save, null)
                .setNegativeButton(R.string.order_cancel, (d, which) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if ("mobile_repair".equals(getBusinessType())) {
                EditText editDevice = containerBusinessFields.findViewById(R.id.edit_text_device);
                if (editDevice != null && getTrimmedText(editDevice).isEmpty()) {
                    editDevice.setError(getString(R.string.order_device_required));
                    return;
                }
            }
            String clientName = getTrimmedText(editClientName);
            if (clientName.isEmpty()) {
                clientName = getString(R.string.order_default_client_name);
            }
            String clientPhone = PhoneNumberFormatter.stripSpaces(getTrimmedText(editClientPhone));
            int status = spinnerStatus.getSelectedItemPosition();
            int paymentStatus = spinnerPaymentStatus.getSelectedItemPosition();
            Integer receivedById = employeeIdFromSpinner(spinnerReceivedBy, employeesHolder[0]);
            Integer completedById = employeeIdFromSpinner(spinnerCompletedBy, employeesHolder[0]);

            Runnable onSuccess = () -> {
                dialog.dismiss();
                Toast.makeText(requireContext(), R.string.order_saved_success, Toast.LENGTH_SHORT).show();
            };
            Runnable onError = () -> Toast.makeText(requireContext(), R.string.order_save_error, Toast.LENGTH_SHORT).show();

            if (isEdit) {
                order.setClientName(clientName);
                order.setClientPhone(clientPhone);
                order.setStatus(status);
                order.setPaymentStatus(paymentStatus);
                order.setReceivedByEmployeeId(receivedById);
                order.setCompletedByEmployeeId(completedById);
                String wpStr2 = getTrimmedText(editWorkPrice);
                order.setWorkPrice(wpStr2.isEmpty() ? 0 : Double.parseDouble(wpStr2.replace(",", ".")));
                order.setPhotoPath(pendingPhotoPath);

                // ✅ Сохраняем динамические поля
                saveBusinessFields(getBusinessType(), containerBusinessFields, order);

                viewModel.updateOrder(order,
                        () -> {
                            if (!selectedParts.isEmpty()) {
                                viewModel.addPartsToOrder(order.getId(), selectedParts, onSuccess, onError);
                            } else {
                                onSuccess.run();
                            }
                        },
                        onError
                );
            } else {
                Order newOrder = new Order(clientName, clientPhone, "", "");
                newOrder.setStatus(status);
                newOrder.setPaymentStatus(paymentStatus);
                newOrder.setReceivedByEmployeeId(receivedById);
                newOrder.setCompletedByEmployeeId(completedById);
                String wpStr = getTrimmedText(editWorkPrice);
                if (!wpStr.isEmpty()) {
                    try {
                        newOrder.setWorkPrice(Double.parseDouble(wpStr.replace(",", ".")));
                    } catch (NumberFormatException ignored) {}
                }
                newOrder.setPhotoPath(pendingPhotoPath);

                // ✅ Сохраняем динамические поля
                saveBusinessFields(getBusinessType(), containerBusinessFields, newOrder);

                viewModel.insertOrder(newOrder, selectedParts, onSuccess, onError);
            }
        }));

        dialog.setOnDismissListener(d -> {
            currentPhotoImageView = null;
            currentBtnRemovePhoto = null;
        });

        dialog.show();
    }

    private void showPartsPickerDialog(List<OrderItem> selectedParts, TextView textSelectedParts) {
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
                            selectedParts.clear();
                            selectedParts.addAll(pickerAdapter.buildOrderItems());
                            updateSelectedPartsText(selectedParts, textSelectedParts);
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

        StringBuilder body = new StringBuilder();
        body.append(getString(R.string.order_detail_device, order.getDeviceInfo())).append("\n\n");
        body.append(getString(R.string.order_detail_problem, order.getProblem())).append("\n\n");
        body.append(getString(R.string.order_detail_status, Order.getStatusText(requireContext(), order.getStatus()))).append("\n");
        body.append(getString(R.string.order_payment_label, Order.getPaymentStatusText(requireContext(), order.getPaymentStatus()))).append("\n");

        double totalAmount = 0;

        if (order.getWorkPrice() > 0) {
            body.append(getString(R.string.order_detail_work_price, order.getWorkPrice())).append("\n");
            totalAmount += order.getWorkPrice();
        }
        body.append("\n");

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
        } else {
            body.append(getString(R.string.order_detail_no_parts)).append("\n\n");
        }

        body.append(getString(R.string.order_detail_total, totalAmount));

        View dialogView = buildOrderDetailsView(order, header.toString(), order.getClientPhone(), body.toString());

        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.order_detail_title))
                .setView(dialogView)
                .setPositiveButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .setNeutralButton(R.string.order_action_edit, (d, which) -> showEditOrderDialog(order, items))
                .setNegativeButton(R.string.action_delete, (d, which) -> showDeleteConfirmDialog(order))
                .show();
    }

    /**
     * Строит содержимое диалога деталей заказа: обычный текст сверху и снизу,
     * а строку телефона — отдельным TextView, доступным для копирования
     * долгим нажатием (как и в списке клиентов).
     */
    private View buildOrderDetailsView(Order order, String headerText, String phone, String bodyText) {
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

        TextView bodyView = new TextView(requireContext());
        bodyView.setText(bodyText);
        bodyView.setTextIsSelectable(true);
        root.addView(bodyView);

        // Кнопка напоминания клиенту — только для готовых заказов (статус 3)
        if (order.getStatus() == 3) {
            MaterialButton btnRemind = new MaterialButton(requireContext(),
                    null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            btnRemind.setText(R.string.order_remind_client);
            btnRemind.setAllCaps(false);
            LinearLayout.LayoutParams remindParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            remindParams.topMargin = pad;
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
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_confirm_delete_order)
                .setMessage("Вы уверены что хотите удалить заказ #" + order.getId() + "?")
                .setPositiveButton(R.string.action_delete, (d, which) -> {
                    viewModel.deleteOrder(order,
                            () -> Toast.makeText(requireContext(), "Заказ удалён", Toast.LENGTH_SHORT).show(),
                            () -> Toast.makeText(requireContext(), R.string.order_save_error, Toast.LENGTH_SHORT).show()
                    );
                })
                .setNegativeButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .show();
    }

    private void showChangeStatusDialog(Order order) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.order_status_label)
                .setSingleChoiceItems(R.array.order_status_labels, order.getStatus(), (dialog, which) -> {
                    order.setStatus(which);
                    viewModel.updateOrder(order,
                            () -> {
                                dialog.dismiss();
                                adapter.notifyDataSetChanged();
                                Toast.makeText(requireContext(), R.string.order_saved_success, Toast.LENGTH_SHORT).show();
                            },
                            () -> Toast.makeText(requireContext(), R.string.order_save_error, Toast.LENGTH_SHORT).show()
                    );
                })
                .setNegativeButton(R.string.order_cancel, (d, which) -> d.dismiss())
                .show();
    }

    @NonNull
    private static String getTrimmedText(@NonNull EditText editText) {
        CharSequence s = editText.getText();
        return s != null ? s.toString().trim() : "";
    }
}