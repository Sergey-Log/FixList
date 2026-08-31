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
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.HistoryLog;
import com.fixlist.data.database.entity.Part;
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
    private ExtendedFloatingActionButton fabAdd;
    private SearchView searchField;
    private TextView emptyStateText;

    // ✅ Для работы с фото
    private androidx.activity.result.ActivityResultLauncher<String> photoPickerLauncher;
    private String pendingPartPhotoPath;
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
                        Toast.makeText(requireContext(), "Не удалось сохранить фото", Toast.LENGTH_SHORT).show();
                        return;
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
    }

    private void setupRecyclerView() {
        adapter = new PartsAdapter(this::showPartDetails, null);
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
        applySort(currentParts);
        adapter.submitList(currentParts);
        updateEmptyState(currentParts.isEmpty());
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

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.part_detail_title)
                .setMessage(details.toString())
                .setPositiveButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .setNeutralButton(R.string.action_edit, (d, which) -> showEditPartDialog(part))
                .setNegativeButton(R.string.action_delete, (d, which) -> showDeleteConfirmation(part))
                .show();
    }

    /**
     * ✅ Универсальный диалог создания/редактирования запчасти с фото и ценой продажи.
     */
    private void showPartDialog(@Nullable Part originalPart) {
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

        // ✅ Элементы фото
        ImageView imagePartPhoto = form.findViewById(R.id.image_part_photo);
        MaterialButton btnAttachPhoto = form.findViewById(R.id.btn_attach_photo);
        MaterialButton btnRemovePhoto = form.findViewById(R.id.btn_remove_photo);

        // Сохраняем ссылки для лаунчера
        currentPartPhotoView = imagePartPhoto;
        currentBtnRemovePhoto = btnRemovePhoto;
        pendingPartPhotoPath = null;

        // ✅ Кнопка прикрепления фото
        btnAttachPhoto.setOnClickListener(v -> photoPickerLauncher.launch("image/*"));

        // ✅ Кнопка удаления фото
        btnRemovePhoto.setOnClickListener(v -> {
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

            // ✅ Загружаем существующее фото
            if (existingPart.getPhotoPath() != null && !existingPart.getPhotoPath().isEmpty()) {
                File file = new File(existingPart.getPhotoPath());
                if (file.exists()) {
                    pendingPartPhotoPath = existingPart.getPhotoPath();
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
                viewModel.updatePartAsync(part,
                        () -> {
                            HistoryLogger.logPartEdited(requireContext(), part.getName());
                            dialog.dismiss();
                        },
                        () -> Toast.makeText(requireContext(),
                                "Ошибка сохранения", Toast.LENGTH_SHORT).show());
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
            sb.append(line).append("\n").append(df.format(log.getTimestamp())).append("\n\n");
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
        viewModel.insertPartAsync(part,
                () -> {
                    HistoryLogger.logPartAdded(requireContext(), part.getName());
                    dialog.dismiss();
                },
                () -> Toast.makeText(requireContext(),
                        "Ошибка сохранения", Toast.LENGTH_SHORT).show());
    }

    /** Спрашивает пользователя, что делать с найденным дублем: увеличить кол-во или добавить отдельно. */
    private void showDuplicatePartDialog(Part existing, Part newPart, AlertDialog formDialog) {
        String message = getString(R.string.parts_duplicate_message, existing.getName(), existing.getQuantity());
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.parts_duplicate_title)
                .setMessage(message)
                .setPositiveButton(R.string.parts_duplicate_increase, (d, which) -> {
                    existing.setQuantity(existing.getQuantity() + newPart.getQuantity());
                    viewModel.updatePartAsync(existing,
                            () -> {
                                HistoryLogger.logPartEdited(requireContext(), existing.getName());
                                formDialog.dismiss();
                            },
                            () -> Toast.makeText(requireContext(),
                                    "Ошибка сохранения", Toast.LENGTH_SHORT).show());
                })
                .setNegativeButton(R.string.parts_duplicate_add_new, (d, which) -> insertNewPart(newPart, formDialog))
                .setNeutralButton(R.string.action_cancel, (d, which) -> d.dismiss())
                .show();
    }

    private void showDeleteConfirmation(@NonNull Part part) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Удалить запчасть?")
                .setMessage("Вы уверены что хотите удалить \"" + part.getName() + "\"?\n\nЭто действие нельзя отменить.")
                .setPositiveButton("Удалить", (d, which) ->
                        viewModel.deletePartAsync(part,
                                () -> {
                                    HistoryLogger.logPartDeleted(requireContext(), part.getName());
                                    Toast.makeText(requireContext(),
                                            "Запчасть удалена", Toast.LENGTH_SHORT).show();
                                },
                                () -> Toast.makeText(requireContext(),
                                        "Ошибка удаления", Toast.LENGTH_SHORT).show()))
                .setNegativeButton("Отмена", (d, which) -> d.dismiss())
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
                Toast.makeText(requireContext(), "Неверный формат цены продажи", Toast.LENGTH_SHORT).show();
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
        return part;
    }

    @NonNull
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