package com.fixlist.ui.clients;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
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
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.Client;
import com.fixlist.data.database.entity.HistoryLog;
import com.fixlist.utils.PhoneNumberFormatter;
import com.fixlist.utils.HistoryLogger;
import com.fixlist.utils.ClientFormHelper;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.fixlist.data.database.entity.Order;

/**
 * Экран списка клиентов.
 */
public class ClientsFragment extends Fragment implements com.fixlist.ui.HistoryLogHost {

    private ClientViewModel viewModel;
    private RecyclerView recyclerView;
    private ClientAdapter adapter;
    private ExtendedFloatingActionButton fabAddClient;
    private SearchView searchView;
    private TextView emptyStateText;

    private List<Client> allClients = new ArrayList<>();
    private Map<String, int[]> orderCountsByPhone = new HashMap<>();
    /** null = без сортировки (порядок из БД). */
    private String currentSortMode = null;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_clients, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        recyclerView = view.findViewById(R.id.recycler_clients);
        fabAddClient = view.findViewById(R.id.fab_add_client);
        searchView = view.findViewById(R.id.search_view_clients);
        emptyStateText = view.findViewById(R.id.text_clients_empty);
        ImageButton btnSortClients = view.findViewById(R.id.btn_sort_clients);
        btnSortClients.setOnClickListener(this::showSortMenu);

        setupRecyclerView();
        setupViewModel();
        setupFab();
        setupSearch();
        applyPermissions();
    }

    @Override
    public void onResume() {
        super.onResume();
        applyPermissions();
    }

    /** Применяет права текущего пользователя к кнопкам редактирования клиентов. */
    public void applyPermissions() {
        if (fabAddClient != null) {
            fabAddClient.setVisibility(AccessManager.can(Permission.CLIENTS_EDIT) ? View.VISIBLE : View.GONE);
        }
    }

    private void setupRecyclerView() {
        adapter = new ClientAdapter(this::showClientDetails);
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        recyclerView.setAdapter(adapter);
    }

    private void setupViewModel() {
        viewModel = new ViewModelProvider(this, new ClientViewModelFactory(requireContext()))
                .get(ClientViewModel.class);

        viewModel.getAllClients().observe(getViewLifecycleOwner(), clients -> {
            if (clients != null) {
                allClients = clients;
                refreshList();
            }
        });

        AppDatabase.getInstance(requireContext()).orderDao().getAllOrders()
                .observe(getViewLifecycleOwner(), orders -> {
                    Map<String, int[]> counts = new HashMap<>();
                    if (orders != null) {
                        for (Order order : orders) {
                            String phone = order.getClientPhone();
                            if (phone == null) continue;
                            int[] c = counts.computeIfAbsent(phone, k -> new int[2]);
                            c[0]++; // всего
                            if (order.getStatus() != 4) c[1]++; // активные (не выданы)
                        }
                    }
                    orderCountsByPhone = counts;
                    adapter.setOrderCounts(counts);
                    refreshList();
                });
    }

    private void setupFab() {
        fabAddClient.setOnClickListener(v -> showClientDialog(null));
    }

    private void setupSearch() {
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                filterClients(query);
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                filterClients(newText);
                return true;
            }
        });
    }

    private void refreshList() {
        String query = searchView != null && searchView.getQuery() != null
                ? searchView.getQuery().toString() : "";
        filterClients(query);
    }

    private void filterClients(String query) {
        String lowerQuery = query.toLowerCase().trim();
        List<Client> filtered = new ArrayList<>();

        for (Client client : allClients) {
            if (client == null) continue;
            String name = client.getName() != null ? client.getName().toLowerCase() : "";
            String phone = client.getPhone() != null ? client.getPhone().toLowerCase() : "";
            boolean extraMatch = false;
            for (String extra : client.getExtraPhonesList()) {
                if (extra.toLowerCase().contains(lowerQuery)) {
                    extraMatch = true;
                    break;
                }
            }

            if (name.contains(lowerQuery) || phone.contains(lowerQuery) || extraMatch) {
                filtered.add(client);
            }
        }

        applySort(filtered);
        adapter.submitList(filtered);
        emptyStateText.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** Показывает меню выбора сортировки клиентов и переприменяет её к текущему списку. */
    private void showSortMenu(View anchor) {
        androidx.appcompat.widget.PopupMenu popup = new androidx.appcompat.widget.PopupMenu(requireContext(), anchor);
        popup.getMenu().add(0, 1, 0, R.string.client_sort_new);
        popup.getMenu().add(0, 2, 1, R.string.client_sort_repairs);

        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: currentSortMode = "new"; break;
                case 2: currentSortMode = "repairs"; break;
                default: return false;
            }
            refreshList();
            return true;
        });
        popup.show();
    }

    /** Сортирует список на месте согласно выбранному в меню режиму (null — без изменений, порядок из БД). */
    private void applySort(List<Client> list) {
        if (currentSortMode == null || list == null) return;
        java.util.Comparator<Client> comparator;
        if ("repairs".equals(currentSortMode)) {
            comparator = (a, b) -> Integer.compare(countFor(b), countFor(a));
        } else {
            comparator = (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt());
        }
        java.util.Collections.sort(list, comparator);
    }

    private int countFor(Client client) {
        if (client.getPhone() == null) return 0;
        int[] c = orderCountsByPhone.get(client.getPhone());
        return c != null ? c[0] : 0;
    }

    /**
     * Диалог создания/редактирования клиента.
     */
    private void showClientDialog(@Nullable Client client) {
        if (!AccessManager.can(Permission.CLIENTS_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_client_form, null);

        EditText editName = form.findViewById(R.id.edit_client_name);
        EditText editPhone = form.findViewById(R.id.edit_client_phone);
        PhoneNumberFormatter.attach(editPhone);
        EditText editEmail = form.findViewById(R.id.edit_client_email);
        EditText editAddress = form.findViewById(R.id.edit_client_address);
        EditText editNotes = form.findViewById(R.id.edit_client_notes);

        android.widget.LinearLayout containerExtraPhones = form.findViewById(R.id.container_extra_phones);
        com.google.android.material.button.MaterialButton btnAddExtraPhone = form.findViewById(R.id.btn_add_extra_phone);
        btnAddExtraPhone.setOnClickListener(v -> ClientFormHelper.addExtraPhoneRow(requireContext(), containerExtraPhones, ""));

        android.widget.CheckBox checkboxConsent = form.findViewById(R.id.checkbox_client_consent);
        android.widget.ImageButton btnConsentInfo = form.findViewById(R.id.btn_client_consent_info);
        btnConsentInfo.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                .setTitle(R.string.client_consent_policy_title)
                .setMessage(R.string.client_consent_policy_text)
                .setPositiveButton(android.R.string.ok, null)
                .show());

        boolean isEdit = (client != null);
        if (isEdit) {
            editName.setText(client.getName());
            editPhone.setText(client.getPhone());
            editEmail.setText(client.getEmail());
            editAddress.setText(client.getAddress());
            editNotes.setText(client.getNotes());
            for (String extra : client.getExtraPhonesList()) {
                ClientFormHelper.addExtraPhoneRow(requireContext(), containerExtraPhones, extra);
            }
            checkboxConsent.setChecked(client.isConsentObtained());
        }

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(isEdit ? R.string.client_edit_title : R.string.client_add_title)
                .setView(form)
                .setPositiveButton(R.string.action_save, null)
                .setNegativeButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = getTrimmedText(editName);
            String phone = PhoneNumberFormatter.stripSpaces(getTrimmedText(editPhone));

            if (name.isEmpty() || phone.isEmpty()) {
                Toast.makeText(requireContext(), R.string.client_error_required, Toast.LENGTH_SHORT).show();
                return;
            }

            java.util.List<String> extraPhones = ClientFormHelper.collectExtraPhones(containerExtraPhones);
            boolean consentObtained = checkboxConsent.isChecked();

            if (isEdit) {
                boolean hadConsentBefore = client.isConsentObtained();
                client.setName(name);
                client.setPhone(phone);
                client.setEmail(getTrimmedText(editEmail));
                client.setAddress(getTrimmedText(editAddress));
                client.setNotes(getTrimmedText(editNotes));
                client.setExtraPhonesList(extraPhones);
                client.setConsentObtained(consentObtained);
                if (consentObtained && !hadConsentBefore) {
                    client.setConsentDate(System.currentTimeMillis());
                } else if (!consentObtained) {
                    client.setConsentDate(null);
                }

                viewModel.updateClient(client,
                        () -> {
                            HistoryLogger.logClientEdited(requireContext(), client.getName());
                            dialog.dismiss();
                            Toast.makeText(requireContext(), R.string.client_saved, Toast.LENGTH_SHORT).show();
                        },
                        () -> Toast.makeText(requireContext(), R.string.client_save_error, Toast.LENGTH_SHORT).show()
                );
            } else {
                Client newClient = new Client(name, phone);
                newClient.setEmail(getTrimmedText(editEmail));
                newClient.setAddress(getTrimmedText(editAddress));
                newClient.setNotes(getTrimmedText(editNotes));
                newClient.setExtraPhonesList(extraPhones);
                newClient.setConsentObtained(consentObtained);
                if (consentObtained) {
                    newClient.setConsentDate(System.currentTimeMillis());
                }

                viewModel.insertClient(newClient,
                        () -> {
                            HistoryLogger.logClientAdded(requireContext(), newClient.getName());
                            dialog.dismiss();
                            Toast.makeText(requireContext(), R.string.client_saved, Toast.LENGTH_SHORT).show();
                        },
                        () -> Toast.makeText(requireContext(), R.string.client_save_error, Toast.LENGTH_SHORT).show()
                );
            }
        }));

        dialog.show();
    }

    /** Добавляет строку с полем ввода дополнительного номера телефона и кнопкой удаления. */
    /**
     * Просмотр деталей клиента.
     */
    private void showClientDetails(Client client) {
        LiveData<Client> liveData = viewModel.getClientById(client.getId());
        liveData.observe(getViewLifecycleOwner(), new Observer<Client>() {
            @Override
            public void onChanged(Client fullClient) {
                liveData.removeObserver(this);
                if (fullClient == null) return;

                StringBuilder details = new StringBuilder();
                details.append(getString(R.string.client_detail_client, fullClient.getName())).append("\n");
                details.append(getString(R.string.client_detail_phone, fullClient.getPhone())).append("\n");
                for (String extra : fullClient.getExtraPhonesList()) {
                    details.append(getString(R.string.client_detail_extra_phone, extra)).append("\n");
                }
                if (fullClient.getEmail() != null && !fullClient.getEmail().isEmpty()) {
                    details.append("Email: ").append(fullClient.getEmail()).append("\n");
                }
                if (fullClient.getAddress() != null && !fullClient.getAddress().isEmpty()) {
                    details.append(getString(R.string.client_detail_address, "").replace("%s", "")).append(fullClient.getAddress()).append("\n");
                }
                if (fullClient.getNotes() != null && !fullClient.getNotes().isEmpty()) {
                    details.append("\nЗаметки:\n").append(fullClient.getNotes());
                }

                AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                        .setTitle(getString(R.string.client_detail_title))
                        .setMessage(details.toString())
                        .setPositiveButton(R.string.action_cancel, (d, which) -> d.dismiss());
                if (AccessManager.can(Permission.CLIENTS_EDIT)) {
                    builder.setNeutralButton(R.string.action_edit, (d, which) -> showClientDialog(fullClient));
                    builder.setNegativeButton(R.string.action_delete, (d, which) -> showDeleteConfirm(fullClient));
                }
                builder.show();
            }
        });
    }

    /**
     * Диалог «История изменений» — журнал добавлений, редактирований
     * и удалений клиентов.
     */
    @Override
    public void showHistoryDialog() {
        LiveData<List<HistoryLog>> liveData = AppDatabase.getInstance(requireContext())
                .historyLogDao().getByCategory(HistoryLog.CATEGORY_CLIENT);
        liveData.observe(getViewLifecycleOwner(), new Observer<List<HistoryLog>>() {
            @Override
            public void onChanged(List<HistoryLog> logs) {
                liveData.removeObserver(this);
                String text = buildHistoryText(logs);
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.history_dialog_title)
                        .setMessage(text)
                        .setPositiveButton(R.string.action_cancel, (d, which) -> d.dismiss())
                        .show();
            }
        });
    }

    private String buildHistoryText(List<HistoryLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return getString(R.string.history_empty);
        }
        SimpleDateFormat df = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
        StringBuilder sb = new StringBuilder();
        for (HistoryLog log : logs) {
            String line;
            switch (log.getAction()) {
                case HistoryLog.ACTION_ADD:
                    line = getString(R.string.history_action_added, log.getDescription());
                    break;
                case HistoryLog.ACTION_EDIT:
                    line = getString(R.string.history_action_edited, log.getDescription());
                    break;
                default:
                    line = getString(R.string.history_action_deleted, log.getDescription());
                    break;
            }
            sb.append(line).append("\n").append(df.format(log.getTimestamp())).append(com.fixlist.access.HistoryAuthor.suffix(log)).append("\n\n");
        }
        return sb.toString().trim();
    }

    /**
     * Подтверждение удаления.
     */
    private void showDeleteConfirm(Client client) {
        if (!AccessManager.can(Permission.CLIENTS_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_confirm_delete)
                .setMessage(getString(R.string.client_delete_confirm_message, client.getName()))
                .setPositiveButton(R.string.action_delete, (d, which) -> {
                    viewModel.deleteClient(client,
                            () -> {
                                HistoryLogger.logClientDeleted(requireContext(), client.getName());
                                Toast.makeText(requireContext(), R.string.client_deleted_confirmed, Toast.LENGTH_SHORT).show();
                            },
                            () -> Toast.makeText(requireContext(), R.string.client_save_error, Toast.LENGTH_SHORT).show()
                    );
                })
                .setNegativeButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .show();
    }

    @NonNull
    private static String getTrimmedText(@NonNull EditText editText) {
        CharSequence s = editText.getText();
        return s != null ? s.toString().trim() : "";
    }
}