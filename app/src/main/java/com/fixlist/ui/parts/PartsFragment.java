package com.fixlist.ui.parts;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.LinearLayout;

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
import com.fixlist.access.HistoryAuthor;
import com.fixlist.access.Permission;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.HistoryLog;
import com.fixlist.data.database.entity.Part;
import com.fixlist.data.database.entity.StockReceipt;
import com.fixlist.stock.StockAdjustmentPlanner;
import com.fixlist.utils.HistoryLogger;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

/**
 * Экран списка запчастей (СКЛАД).
 * ✅ Добавлена поддержка фото для каждой запчасти.
 * ✅ Добавлено поле "Цена продажи" для правильного расчёта суммы заказа.
 */
public class PartsFragment extends Fragment implements com.fixlist.ui.HistoryLogHost {

    private PartsViewModel viewModel;
    private RecyclerView recyclerView;
    private PartsAdapter adapter;
    private List<Part> currentParts = new java.util.ArrayList<>();
    /** null = без сортировки (порядок из БД). */
    private String currentSortMode = null;
    /** Фильтр по остаткам: all, low (1..2), out (0). */
    private String currentStockFilter = "all";
    private ExtendedFloatingActionButton fabAdd;
    private SearchView searchField;
    private TextView emptyStateText;

    // ✅ Для работы с фото
    private androidx.activity.result.ActivityResultLauncher<String> photoPickerLauncher;
    private String pendingPartPhotoPath;
    // Фото, с которым запчасть была открыта на редактирование — см. аналогичный
    // комментарий в OrdersFragment.originalPhotoPathAtDialogOpen.
    private String originalPartPhotoPathAtDialogOpen;
    private ImageView currentPartPhotoView;
    private MaterialButton currentBtnRemovePhoto;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_parts, container, false);
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // ✅ Регистрация лаунчера для выбора фото
        photoPickerLauncher = registerForActivityResult(
                new androidx.activity.result.contract.ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri == null) return;
                    String localPath = com.fixlist.utils.PhotoStorageHelper
                            .copyToLocalStorage(requireContext(), uri);
                    if (localPath == null) {
                        Toast.makeText(requireContext(), R.string.error_photo_save_failed, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    // Временная копия этой же сессии, ещё не сохранённая в запчасть, —
                    // больше не нужна никому, удаляем сразу.
                    if (pendingPartPhotoPath != null && !pendingPartPhotoPath.equals(originalPartPhotoPathAtDialogOpen)) {
                        com.fixlist.utils.PhotoStorageHelper.delete(pendingPartPhotoPath);
                    }
                    pendingPartPhotoPath = localPath;
                    if (currentPartPhotoView != null) {
                        currentPartPhotoView.setImageURI(android.net.Uri.fromFile(new File(localPath)));
                        currentPartPhotoView.setVisibility(View.VISIBLE);
                    }
                    // ✅ Показываем кнопку удаления
                    if (currentBtnRemovePhoto != null) {
                        currentBtnRemovePhoto.setVisibility(View.VISIBLE);
                    }
                }
        );
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        recyclerView = view.findViewById(R.id.recycler_view);
        fabAdd = view.findViewById(R.id.fab_add);
        searchField = view.findViewById(R.id.search_field);
        emptyStateText = view.findViewById(R.id.empty_state_text);
        ImageButton btnSortParts = view.findViewById(R.id.btn_sort_parts);
        btnSortParts.setOnClickListener(this::showSortMenu);

        setupRecyclerView();
        setupViewModel();
        setupFab();
        setupSearch();
        setupStockFilters(view);
        applyPermissions();
    }

    private void setupStockFilters(View view) {
        com.google.android.material.chip.ChipGroup group = view.findViewById(R.id.chip_group_parts_filter);
        if (group == null) return;
        group.setOnCheckedStateChangeListener((g, checkedIds) -> {
            int id = checkedIds.isEmpty() ? R.id.chip_parts_all : checkedIds.get(0);
            if (id == R.id.chip_parts_low) currentStockFilter = "low";
            else if (id == R.id.chip_parts_out) currentStockFilter = "out";
            else currentStockFilter = "all";
            onPartsListChanged(currentParts);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        applyPermissions();
    }

    /** Применяет права текущего пользователя к кнопкам редактирования склада. */
    public void applyPermissions() {
        if (fabAdd != null) {
            fabAdd.setVisibility(AccessManager.can(Permission.STOCK_EDIT) ? View.VISIBLE : View.GONE);
        }
    }

    private void setupRecyclerView() {
        adapter = new PartsAdapter(this::showPartDetails, this::showStockMovementDialog);
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        recyclerView.setAdapter(adapter);
    }

    private void setupViewModel() {
        viewModel = new ViewModelProvider(this, new PartsViewModelFactory(requireContext()))
                .get(PartsViewModel.class);

        viewModel.searchParts("").observe(getViewLifecycleOwner(), this::onPartsListChanged);
    }

    private void onPartsListChanged(@Nullable List<Part> parts) {
        currentParts = parts != null ? new java.util.ArrayList<>(parts) : new java.util.ArrayList<>();
        List<Part> filtered = new java.util.ArrayList<>();
        for (Part p : currentParts) {
            if (p == null) continue;
            if ("out".equals(currentStockFilter) && p.getQuantity() > 0) continue;
            if ("low".equals(currentStockFilter) && (p.getQuantity() <= 0 || p.getQuantity() > 2)) continue;
            filtered.add(p);
        }
        applySort(filtered);
        adapter.submitList(filtered);
        updateEmptyState(filtered.isEmpty());
    }

    /** Показывает меню выбора сортировки склада и переприменяет её к текущему списку. */
    private void showSortMenu(View anchor) {
        androidx.appcompat.widget.PopupMenu popup = new androidx.appcompat.widget.PopupMenu(requireContext(), anchor);
        popup.getMenu().add(0, 1, 0, R.string.parts_sort_new);
        popup.getMenu().add(0, 2, 1, R.string.parts_sort_quantity);
        popup.getMenu().add(0, 3, 2, R.string.parts_sort_price);

        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: currentSortMode = "new"; break;
                case 2: currentSortMode = "quantity"; break;
                case 3: currentSortMode = "price"; break;
                default: return false;
            }
            onPartsListChanged(currentParts);
            return true;
        });
        popup.show();
    }

    /** Сортирует список на месте согласно выбранному в меню режиму (null — без изменений, порядок из БД). */
    private void applySort(List<Part> list) {
        if (currentSortMode == null || list == null) return;
        java.util.Comparator<Part> comparator;
        switch (currentSortMode) {
            case "quantity":
                comparator = (a, b) -> Integer.compare(b.getQuantity(), a.getQuantity());
                break;
            case "price":
                comparator = (a, b) -> Double.compare(b.getSellPrice(), a.getSellPrice());
                break;
            case "new":
            default:
                comparator = (a, b) -> Integer.compare(b.getId(), a.getId());
                break;
        }
        java.util.Collections.sort(list, comparator);
    }

    private void updateEmptyState(boolean empty) {
        emptyStateText.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private void setupFab() {
        fabAdd.setOnClickListener(v -> showAddPartDialog());
    }

    private void setupSearch() {
        searchField.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                viewModel.searchParts(query != null ? query : "");
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                viewModel.searchParts(newText != null ? newText : "");
                return true;
            }
        });
    }

    private void showAddPartDialog() {
        showPartDialog(null);
    }

    private void showEditPartDialog(@NonNull Part part) {
        showPartDialog(part);
    }

    /**
     * Диалог с деталями запчасти (тап по элементу списка) —
     * такой же стиль, как у клиентов и заказов: Редактировать / Удалить / Отмена.
     */
    private void showPartDetails(@NonNull Part part) {
        boolean canEdit = AccessManager.can(Permission.STOCK_EDIT);
        StringBuilder details = new StringBuilder();
        details.append(getString(R.string.part_detail_name, part.getName())).append("\n\n");
        if (part.getArticle() != null && !part.getArticle().isEmpty()) {
            details.append(getString(R.string.part_detail_article, part.getArticle())).append("\n\n");
        }
        details.append(getString(R.string.part_detail_quantity, part.getQuantity())).append("\n\n");
        if (part.getBuyPrice() > 0) {
            details.append(getString(R.string.part_detail_buy_price,
                    String.format("%.0f ₽", part.getBuyPrice()))).append("\n\n");
        }
        details.append(getString(R.string.part_detail_sell_price,
                String.format("%.0f ₽", part.getSellPrice())));
        if (canEdit) {
            details.append("\n\n").append(getString(R.string.part_stock_movement_hint));
        }

        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, pad / 2, pad, 0);

        TextView detailsView = new TextView(requireContext());
        detailsView.setText(details.toString());
        detailsView.setTextIsSelectable(true);
        content.addView(detailsView);

        // Кнопка истории закупочных цен — доступна всем, кто видит склад (закупочные цены не скрываются).
        MaterialButton btnReceipts = new MaterialButton(requireContext(),
                null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnReceipts.setText(R.string.part_receipts_button);
        btnReceipts.setAllCaps(false);
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        btnParams.topMargin = pad;
        btnReceipts.setLayoutParams(btnParams);
        btnReceipts.setOnClickListener(v -> showStockReceiptsDialog(part));
        content.addView(btnReceipts);

        android.widget.ScrollView scroll = new android.widget.ScrollView(requireContext());
        scroll.addView(content);

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.part_detail_title)
                .setView(scroll)
                .setPositiveButton(R.string.action_cancel, (d, which) -> d.dismiss());
        if (canEdit) {
            builder.setNeutralButton(R.string.action_edit, (d, which) -> showEditPartDialog(part));
            builder.setNegativeButton(R.string.action_delete, (d, which) -> showDeleteConfirmation(part));
        }
        builder.show();
    }

    /** Диалог истории приходов и закупочных цен конкретной запчасти. */
    private void showStockReceiptsDialog(@NonNull Part part) {
        LiveData<List<StockReceipt>> liveData = viewModel.getStockReceipts(part.getId());
        liveData.observe(getViewLifecycleOwner(), new Observer<List<StockReceipt>>() {
            @Override
            public void onChanged(List<StockReceipt> receipts) {
                liveData.removeObserver(this);
                String text = buildReceiptsText(receipts);
                new AlertDialog.Builder(requireContext())
                        .setTitle(getString(R.string.part_receipts_title, part.getName()))
                        .setMessage(text)
                        .setPositiveButton(R.string.about_app_close, (d, which) -> d.dismiss())
                        .show();
            }
        });
    }

    private String buildReceiptsText(@Nullable List<StockReceipt> receipts) {
        if (receipts == null || receipts.isEmpty()) {
            return getString(R.string.part_receipts_empty);
        }
        SimpleDateFormat df = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
        StringBuilder sb = new StringBuilder();
        for (StockReceipt r : receipts) {
            String date = df.format(r.getTimestamp());
            String author = HistoryAuthor.suffixForName(r.getAuthorName());
            if (r.getBuyPrice() > 0) {
                sb.append(getString(R.string.part_receipts_line,
                        date, author, r.getQuantity(),
                        String.format(Locale.getDefault(), "%.0f ₽", r.getBuyPrice()),
                        String.format(Locale.getDefault(), "%.0f ₽", r.getAvgBuyPriceAfter())));
            } else {
                sb.append(getString(R.string.part_receipts_line_no_price,
                        date, author, r.getQuantity()));
            }
            sb.append("\n\n");
        }
        return sb.toString().trim();
    }

    /**
     * ✅ Универсальный диалог создания/редактирования запчасти с фото и ценой продажи.
     */
    private void showPartDialog(@Nullable Part originalPart) {
        if (!AccessManager.can(Permission.STOCK_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        // Работаем с независимой копией, чтобы не мутировать объект,
        // на который ссылается адаптер списка (иначе DiffUtil не увидит изменений)
        final Part existingPart = (originalPart != null) ? new Part(originalPart) : null;

        View form = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_part_form, null);

        EditText editTextName = form.findViewById(R.id.edit_text_name);
        EditText editTextArticle = form.findViewById(R.id.edit_text_article);
        EditText editTextQuantity = form.findViewById(R.id.edit_text_quantity);
        EditText editTextBuyPrice = form.findViewById(R.id.edit_text_buy_price);
        // ✅ НОВОЕ: поле цены продажи
        EditText editTextSellPrice = form.findViewById(R.id.edit_text_sell_price);
        EditText editTextLocation = form.findViewById(R.id.edit_text_location);

        // ✅ Элементы фото
        ImageView imagePartPhoto = form.findViewById(R.id.image_part_photo);
        MaterialButton btnAttachPhoto = form.findViewById(R.id.btn_attach_photo);
        MaterialButton btnRemovePhoto = form.findViewById(R.id.btn_remove_photo);

        // Сохраняем ссылки для лаунчера
        currentPartPhotoView = imagePartPhoto;
        currentBtnRemovePhoto = btnRemovePhoto;
        pendingPartPhotoPath = null;
        originalPartPhotoPathAtDialogOpen = null;

        // ✅ Кнопка прикрепления фото
        btnAttachPhoto.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));

        // ✅ Кнопка удаления фото
        btnRemovePhoto.setOnClickListener(v -> {
            if (pendingPartPhotoPath != null && !pendingPartPhotoPath.equals(originalPartPhotoPathAtDialogOpen)) {
                com.fixlist.utils.PhotoStorageHelper.delete(pendingPartPhotoPath);
            }
            pendingPartPhotoPath = null;
            imagePartPhoto.setImageURI(null);
            imagePartPhoto.setVisibility(View.GONE);
            btnRemovePhoto.setVisibility(View.GONE);
            Toast.makeText(requireContext(), getString(R.string.part_photo_deleted), Toast.LENGTH_SHORT).show();
        });

        boolean isEdit = (existingPart != null);

        // Заполняем форму если редактируем
        if (isEdit) {
            editTextName.setText(existingPart.getName() != null ? existingPart.getName() : "");
            editTextArticle.setText(existingPart.getArticle() != null ? existingPart.getArticle() : "");
            editTextQuantity.setText(String.valueOf(existingPart.getQuantity()));
            editTextBuyPrice.setText(existingPart.getBuyPrice() > 0 ? String.valueOf(existingPart.getBuyPrice()) : "");
            // ✅ Загружаем цену продажи
            editTextSellPrice.setText(existingPart.getSellPrice() > 0 ? String.valueOf(existingPart.getSellPrice()) : "");
            editTextLocation.setText(existingPart.getLocation() != null ? existingPart.getLocation() : "");

            // ✅ Загружаем существующее фото
            if (existingPart.getPhotoPath() != null && !existingPart.getPhotoPath().isEmpty()) {
                File file = new File(existingPart.getPhotoPath());
                if (file.exists()) {
                    pendingPartPhotoPath = existingPart.getPhotoPath();
                    originalPartPhotoPathAtDialogOpen = existingPart.getPhotoPath();
                    try {
                        android.graphics.Bitmap bitmap = android.graphics.BitmapFactory
                                .decodeFile(file.getAbsolutePath());
                        if (bitmap != null) {
                            imagePartPhoto.setImageBitmap(bitmap);
                            imagePartPhoto.setVisibility(View.VISIBLE);
                            btnRemovePhoto.setVisibility(View.VISIBLE);
                        }
                    } catch (Exception e) {
                        // Игнорируем
                    }
                }
            }
        }

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(isEdit ? R.string.parts_dialog_edit_title : R.string.parts_dialog_add_title)
                .setView(form)
                .setPositiveButton(R.string.parts_dialog_save, null)
                .setNegativeButton(R.string.parts_dialog_cancel, (d, which) -> d.dismiss())
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!validatePartForm(form)) return;

            Part part = buildPartFromForm(form, existingPart);

            // ✅ Сохраняем путь к фото
            part.setPhotoPath(pendingPartPhotoPath);

            if (isEdit) {
                int oldQuantity = originalPart.getQuantity();
                String oldLocation = originalPart.getLocation();
                String oldPhotoPath = originalPart.getPhotoPath();
                viewModel.updatePartAsync(part,
                        () -> {
                            // Утечка файлов (аудит, пункт 3): удаляем старое фото, если
                            // оно сменилось или было убрано.
                            if (oldPhotoPath != null && !oldPhotoPath.equals(part.getPhotoPath())) {
                                com.fixlist.utils.PhotoStorageHelper.delete(oldPhotoPath);
                            }
                            HistoryLogger.logPartEdited(requireContext(),
                                    describePartChange(part, oldQuantity, oldLocation));
                            dialog.dismiss();
                        },
                        () -> Toast.makeText(requireContext(),
                                getString(R.string.error_generic_save), Toast.LENGTH_SHORT).show());
            } else {
                Part duplicate = findDuplicatePart(part.getName());
                if (duplicate != null) {
                    showDuplicatePartDialog(duplicate, part, dialog);
                } else {
                    insertNewPart(part, dialog);
                }
            }
        }));

        // ✅ Очищаем ссылки при закрытии диалога
        dialog.setOnDismissListener(d -> {
            currentPartPhotoView = null;
            currentBtnRemovePhoto = null;
        });

        dialog.show();
    }

    /**
     * Диалог «История изменений» — показывает журнал добавлений,
     * редактирований и удалений запчастей.
     */
    @Override
    public void showHistoryDialog() {
        LiveData<List<HistoryLog>> liveData = AppDatabase.getInstance(requireContext())
                .historyLogDao().getByCategory(HistoryLog.CATEGORY_PART);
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

    /** Ищет запчасть с таким же названием (без учёта регистра/пробелов) в текущем списке. */
    @Nullable
    private Part findDuplicatePart(String name) {
        if (name == null) return null;
        String normalized = name.trim();
        for (Part p : currentParts) {
            if (p.getName() != null && p.getName().trim().equalsIgnoreCase(normalized)) {
                return p;
            }
        }
        return null;
    }

    private void insertNewPart(Part part, AlertDialog dialog) {
        viewModel.insertPartWithReceiptAsync(part,
                () -> {
                    HistoryLogger.logPartAdded(requireContext(), part.getName());
                    dialog.dismiss();
                },
                () -> Toast.makeText(requireContext(),
                        getString(R.string.error_generic_save), Toast.LENGTH_SHORT).show());
    }

    /** Спрашивает пользователя, что делать с найденным дублем: увеличить кол-во или добавить отдельно. */
    private void showDuplicatePartDialog(Part existing, Part newPart, AlertDialog formDialog) {
        String message = getString(R.string.parts_duplicate_message, existing.getName(), existing.getQuantity());
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.parts_duplicate_title)
                .setMessage(message)
                .setPositiveButton(R.string.parts_duplicate_increase, (d, which) -> {
                    int oldQuantity = existing.getQuantity();
                    int addedQty = newPart.getQuantity();
                    existing.setQuantity(oldQuantity + addedQty);
                    double incomingPrice = newPart.getBuyPrice() > 0 ? newPart.getBuyPrice() : existing.getBuyPrice();
                    if (newPart.getBuyPrice() > 0 && addedQty > 0) {
                        existing.setBuyPrice(StockAdjustmentPlanner.weightedAverageBuyPrice(
                                existing.getBuyPrice(), oldQuantity, newPart.getBuyPrice(), addedQty));
                    }
                    viewModel.recordStockInAsync(existing, addedQty, incomingPrice,
                            () -> {
                                HistoryLogger.logPartEdited(requireContext(),
                                        describePartChange(existing, oldQuantity, existing.getLocation()));
                                formDialog.dismiss();
                            },
                            () -> Toast.makeText(requireContext(),
                                    getString(R.string.error_generic_save), Toast.LENGTH_SHORT).show());
                })
                .setNegativeButton(R.string.parts_duplicate_add_new, (d, which) -> insertNewPart(newPart, formDialog))
                .setNeutralButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .show();
    }

    private void showDeleteConfirmation(@NonNull Part part) {
        if (!AccessManager.can(Permission.STOCK_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.part_delete_confirm_title)
                .setMessage(getString(R.string.part_delete_confirm_message, part.getName()))
                .setPositiveButton(R.string.action_delete, (d, which) ->
                        viewModel.deletePartAsync(part,
                                () -> {
                                    // Утечка файлов (аудит, пункт 3): удаляем фото
                                    // удалённой запчасти с диска.
                                    com.fixlist.utils.PhotoStorageHelper.delete(part.getPhotoPath());
                                    HistoryLogger.logPartDeleted(requireContext(), part.getName());
                                    Toast.makeText(requireContext(),
                                            getString(R.string.part_deleted_confirmed), Toast.LENGTH_SHORT).show();
                                },
                                () -> Toast.makeText(requireContext(),
                                        getString(R.string.error_generic_delete), Toast.LENGTH_SHORT).show()))
                .setNegativeButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .show();
    }

    private boolean validatePartForm(@NonNull View form) {
        EditText editName = form.findViewById(R.id.edit_text_name);
        EditText editQuantity = form.findViewById(R.id.edit_text_quantity);
        EditText editSellPrice = form.findViewById(R.id.edit_text_sell_price);  // ✅
        String name = getTrimmedText(editName);

        if (name.isEmpty()) {
            Toast.makeText(requireContext(), R.string.parts_error_name_required, Toast.LENGTH_SHORT).show();
            editName.requestFocus();
            return false;
        }
        try {
            int qty = parseInt(form, R.id.edit_text_quantity);
            if (qty < 0) {
                Toast.makeText(requireContext(), getString(R.string.part_error_qty_negative), Toast.LENGTH_SHORT).show();
                editQuantity.requestFocus();
                return false;
            }
        } catch (NumberFormatException e) {
            Toast.makeText(requireContext(), R.string.parts_error_invalid_number, Toast.LENGTH_SHORT).show();
            editQuantity.requestFocus();
            return false;
        }

        // ✅ Валидация цены продажи
        String sellStr = getTrimmedText(editSellPrice);
        if (!sellStr.isEmpty()) {
            try {
                double sellPrice = parsePrice(sellStr);
                if (sellPrice < 0) {
                    Toast.makeText(requireContext(), getString(R.string.part_error_sell_negative), Toast.LENGTH_SHORT).show();
                    editSellPrice.requestFocus();
                    return false;
                }
            } catch (NumberFormatException e) {
                Toast.makeText(requireContext(), R.string.part_sell_price_invalid, Toast.LENGTH_SHORT).show();
                editSellPrice.requestFocus();
                return false;
            }
        }

        return true;
    }

    @NonNull
    private Part buildPartFromForm(@NonNull View form, @Nullable Part existing) {
        Part part = existing != null ? existing : new Part();
        part.setName(textOrEmpty(form, R.id.edit_text_name));
        part.setArticle(textOrEmpty(form, R.id.edit_text_article));
        part.setQuantity(parseInt(form, R.id.edit_text_quantity));
        part.setBuyPrice(parseDouble(form, R.id.edit_text_buy_price));
        // ✅ Сохраняем цену продажи
        part.setSellPrice(parseDouble(form, R.id.edit_text_sell_price));
        EditText editLocation = form.findViewById(R.id.edit_text_location);
        part.setLocation(getTrimmedText(editLocation));
        return part;
    }

    /**
     * Пункт 7: унифицированные складские операции «Поступление»/«Списание» —
     * ввод дельты вместо перезаписи абсолютного количества. Доступно по долгому
     * нажатию на карточку запчасти (см. {@link #showPartDetails} — там есть подсказка).
     */
    private void showStockMovementDialog(@NonNull Part part) {
        if (!AccessManager.can(Permission.STOCK_EDIT)) {
            Toast.makeText(requireContext(), R.string.access_no_permission, Toast.LENGTH_SHORT).show();
            return;
        }
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout form = new LinearLayout(requireContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad, pad / 2, pad, 0);

        TextView textCurrent = new TextView(requireContext());
        textCurrent.setText(getString(R.string.part_stock_movement_current, part.getQuantity()));
        form.addView(textCurrent);

        android.widget.RadioGroup radioGroup = new android.widget.RadioGroup(requireContext());
        radioGroup.setOrientation(android.widget.RadioGroup.HORIZONTAL);
        android.widget.RadioButton radioIn = new android.widget.RadioButton(requireContext());
        radioIn.setId(View.generateViewId());
        radioIn.setText(R.string.part_stock_movement_type_in);
        radioIn.setChecked(true);
        android.widget.RadioButton radioOut = new android.widget.RadioButton(requireContext());
        radioOut.setId(View.generateViewId());
        radioOut.setText(R.string.part_stock_movement_type_out);
        radioGroup.addView(radioIn);
        radioGroup.addView(radioOut);
        LinearLayout.LayoutParams radioParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        radioParams.topMargin = pad / 2;
        radioGroup.setLayoutParams(radioParams);
        form.addView(radioGroup);

        EditText editQuantity = new EditText(requireContext());
        editQuantity.setHint(R.string.part_stock_movement_qty_hint);
        editQuantity.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        form.addView(editQuantity);

        // Цена закупки за единицу — актуальна только для "Поступления", для пересчёта
        // средней себестоимости запчасти.
        EditText editPrice = new EditText(requireContext());
        editPrice.setHint(R.string.part_stock_movement_price_hint);
        editPrice.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(editPrice);

        EditText editComment = new EditText(requireContext());
        editComment.setHint(R.string.part_stock_movement_comment_hint);
        form.addView(editComment);

        radioGroup.setOnCheckedChangeListener((group, checkedId) ->
                editPrice.setVisibility(radioIn.isChecked() ? View.VISIBLE : View.GONE));

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.part_stock_movement_title)
                .setView(form)
                .setPositiveButton(R.string.action_save, (d, which) -> {
                    String qtyText = getTrimmedText(editQuantity);

                    // ✅ FIX 1: Используем временную переменную для парсинга,
                    // чтобы полностью избежать конфликтов компилятора с final в try-catch.
                    int parsedDelta;
                    try {
                        parsedDelta = Integer.parseInt(qtyText);
                    } catch (NumberFormatException e) {
                        parsedDelta = 0;
                    }
                    final int delta = parsedDelta; // Теперь delta гарантированно final и присвоена ровно 1 раз

                    if (delta <= 0) {
                        Toast.makeText(requireContext(), R.string.part_stock_movement_error_required, Toast.LENGTH_SHORT).show();
                        return;
                    }

                    boolean isStockIn = radioIn.isChecked();
                    int oldQuantity = part.getQuantity();
                    int newQuantity = isStockIn ? oldQuantity + delta : oldQuantity - delta;

                    if (newQuantity < 0) {
                        Toast.makeText(requireContext(),
                                getString(R.string.part_stock_movement_error_not_enough, oldQuantity),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }

                    String comment = getTrimmedText(editComment);

                    // ✅ FIX 2: oldBuyPrice объявляем как final сразу при инициализации
                    final double oldBuyPrice = part.getBuyPrice();
                    part.setQuantity(newQuantity);

                    // Пересчёт средней себестоимости при поступлении с указанной ценой:
                    boolean costChanged = false;
                    double newAvgCost = oldBuyPrice;
                    double recordedIncomingPrice = oldBuyPrice;
                    if (isStockIn) {
                        String priceText = getTrimmedText(editPrice);
                        if (!priceText.isEmpty()) {
                            double incomingPrice;
                            try {
                                incomingPrice = Double.parseDouble(priceText.replace(",", "."));
                            } catch (NumberFormatException e) {
                                incomingPrice = -1;
                            }
                            if (incomingPrice >= 0 && newQuantity > 0) {
                                recordedIncomingPrice = incomingPrice;
                                newAvgCost = StockAdjustmentPlanner.weightedAverageBuyPrice(
                                        oldBuyPrice, oldQuantity, incomingPrice, delta);
                                if (Math.abs(newAvgCost - oldBuyPrice) > 0.005) {
                                    part.setBuyPrice(newAvgCost);
                                    costChanged = true;
                                }
                            }
                        }
                    }

                    final double finalNewAvgCost = newAvgCost;
                    final boolean finalCostChanged = costChanged;

                    String movementLabel = isStockIn
                            ? getString(R.string.part_stock_movement_type_in)
                            : getString(R.string.part_stock_movement_type_out);
                    String movementDescription = movementLabel + ": " + describePartChange(part, oldQuantity, part.getLocation())
                            + (comment.isEmpty() ? "" : " — " + comment);

                    final android.content.Context appContext = requireContext().getApplicationContext();
                    Runnable onSaved = () -> {
                        HistoryLogger.logPartEdited(appContext, movementDescription);

                        StringBuilder message = new StringBuilder(getString(R.string.part_stock_movement_done));
                        if (finalCostChanged) {
                            message.append("\n").append(getString(R.string.part_stock_movement_cost_updated, finalNewAvgCost));
                        }

                        if (!isStockIn && oldBuyPrice > 0) {
                            double cashAmount = oldBuyPrice * delta;

                            String cashDescription = getString(R.string.part_stock_movement_type_out)
                                    + ": " + part.getName()
                                    + (comment.isEmpty() ? "" : " — " + comment);

                            com.fixlist.data.database.entity.CashOperation cashOp =
                                    new com.fixlist.data.database.entity.CashOperation(
                                            cashAmount, cashDescription,
                                            com.fixlist.data.database.entity.CashOperation.TYPE_WITHDRAWAL);

                            new Thread(() -> AppDatabase.getInstance(appContext)
                                    .cashOperationDao().insert(cashOp)).start();

                            HistoryLogger.logCashAdded(appContext,
                                    "\u2212" + String.format(java.util.Locale.getDefault(), "%.0f ₽", cashAmount)
                                            + " — " + cashDescription);

                            message.append("\n").append(getString(R.string.part_stock_movement_cash_deducted, cashAmount));
                        }

                        if (isAdded()) {
                            Toast.makeText(requireContext(), message.toString(), Toast.LENGTH_LONG).show();
                        }
                    };
                    Runnable onSaveError = () -> {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), getString(R.string.error_generic_save), Toast.LENGTH_SHORT).show();
                        }
                    };

                    if (isStockIn) {
                        viewModel.recordStockInAsync(part, delta, recordedIncomingPrice, onSaved, onSaveError);
                    } else {
                        viewModel.updatePartAsync(part, onSaved, onSaveError);
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @NonNull
    /**
     * Формирует читаемое описание изменений запчасти для истории склада (пункт 12):
     * фиксирует изменение количества (приход/списание) и местоположения, чтобы в отчётах
     * было видно не только факт правки, но и что именно изменилось.
     */
    private String describePartChange(Part part, int oldQuantity, String oldLocation) {
        StringBuilder sb = new StringBuilder(part.getName());
        int newQuantity = part.getQuantity();
        if (newQuantity != oldQuantity) {
            sb.append(" (").append(oldQuantity).append(" \u2192 ").append(newQuantity).append(" шт.)");
        }
        String newLocation = part.getLocation();
        boolean locationChanged = !java.util.Objects.equals(
                oldLocation == null ? "" : oldLocation.trim(),
                newLocation == null ? "" : newLocation.trim());
        if (locationChanged && newLocation != null && !newLocation.trim().isEmpty()) {
            sb.append(", точка: ").append(newLocation.trim());
        }
        return sb.toString();
    }

    private static String getTrimmedText(@NonNull EditText editText) {
        CharSequence s = editText.getText();
        return s != null ? s.toString().trim() : "";
    }

    @NonNull
    private static String textOrEmpty(@NonNull View form, int editTextId) {
        EditText et = form.findViewById(editTextId);
        CharSequence s = et.getText();
        return s != null ? s.toString().trim() : "";
    }

    private static int parseInt(@NonNull View form, int editTextId) {
        String s = textOrEmpty(form, editTextId);
        return s.isEmpty() ? 0 : Integer.parseInt(s);
    }

    private static double parseDouble(@NonNull View form, int editTextId) {
        String s = textOrEmpty(form, editTextId);
        return s.isEmpty() ? 0.0 : parsePrice(s);
    }

    private static double parsePrice(@NonNull String priceStr) {
        return Double.parseDouble(priceStr.replace(',', '.').trim());
    }
}