package com.fixlist.ui.orders;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fixlist.R;
import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.data.database.entity.Part;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Выбор запчастей для заказа: чекбокс, количество, пересчёт итога.
 * ✅ ДОБАВЛЕНА поддержка фильтрации (поиска) по имени и артикулу.
 */
public class OrderPartPickerAdapter extends RecyclerView.Adapter<OrderPartPickerAdapter.VH> {

    public interface TotalListener {
        void onTotalChanged(double total);
    }

    private final TotalListener totalListener;

    // ✅ Полный список запчастей (не меняется при фильтрации)
    private List<Part> allParts = new ArrayList<>();

    // ✅ Отфильтрованный список (отображается в RecyclerView)
    private List<Part> filteredParts = new ArrayList<>();

    private final Map<Integer, Boolean> selected = new HashMap<>();
    private final Map<Integer, Integer> quantities = new HashMap<>();
    /** Количество, уже списанное текущим редактируемым заказом (доступно ему сверх текущего остатка). */
    private final Map<Integer, Integer> alreadyDeducted = new HashMap<>();

    public OrderPartPickerAdapter(@NonNull TotalListener totalListener) {
        this.totalListener = totalListener;
    }

    /**
     * Предзаполняет выбор чекбоксов и количества по уже добавленным в заказ позициям.
     * Нужно вызывать после {@link #setParts(List)}, иначе список запчастей ещё не готов.
     * Без этого при повторном открытии пикера уже добавленные запчасти не были отмечены
     * галочкой, из-за чего убрать позицию можно было только через двойной клик по чекбоксу.
     */
    public void preselect(List<OrderItem> existingItems) {
        selected.clear();
        quantities.clear();
        if (existingItems == null) return;
        for (OrderItem item : existingItems) {
            selected.put(item.getPartId(), true);
            quantities.put(item.getPartId(), item.getQuantity());
        }
        notifyDataSetChanged();
        notifyTotal();
    }

    /**
     * Передаёт исходные позиции редактируемого заказа (из БД), чтобы при проверке остатка
     * учитывать уже списанное этим же заказом количество ({@code stockDeducted == true}).
     */
    public void setAlreadyDeducted(List<OrderItem> originalItems) {
        alreadyDeducted.clear();
        if (originalItems == null) return;
        for (OrderItem item : originalItems) {
            if (item != null && item.getPartId() > 0 && item.isStockDeducted() && item.getQuantity() > 0) {
                Integer prev = alreadyDeducted.get(item.getPartId());
                alreadyDeducted.put(item.getPartId(), (prev != null ? prev : 0) + item.getQuantity());
            }
        }
    }

    /**
     * Устанавливает полный список запчастей.
     */
    public void setParts(List<Part> list) {
        allParts = list != null ? new ArrayList<>(list) : new ArrayList<>();
        filteredParts = new ArrayList<>(allParts); // Изначально показываем все
        notifyDataSetChanged();
        notifyTotal();
    }

    /**
     * ✅ Фильтрация запчастей по поисковому запросу.
     * Ищет по имени и артикулу (без учёта регистра).
     *
     * @param query поисковый запрос (пустая строка = показать все)
     */
    public void filter(String query) {
        String lowerQuery = query != null ? query.toLowerCase().trim() : "";

        filteredParts.clear();

        if (lowerQuery.isEmpty()) {
            // Если запрос пустой — показываем все запчасти
            filteredParts.addAll(allParts);
        } else {
            // Фильтруем по имени или артикулу
            for (Part part : allParts) {
                String name = part.getName() != null ? part.getName().toLowerCase() : "";
                String article = part.getArticle() != null ? part.getArticle().toLowerCase() : "";

                if (name.contains(lowerQuery) || article.contains(lowerQuery)) {
                    filteredParts.add(part);
                }
            }
        }

        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_order_part_row, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        // ✅ Используем filteredParts вместо parts
        Part part = filteredParts.get(position);
        int pid = part.getId();
        holder.watcher.partId = pid;

        holder.name.setText(part.getName() != null ? part.getName() : "");
        holder.article.setText(holder.itemView.getContext().getString(R.string.parts_list_article,
                part.getArticle() != null ? part.getArticle() : ""));
        holder.stockPrice.setText(holder.itemView.getContext().getString(
                R.string.order_part_row_stock_price,
                part.getQuantity(),
                part.getSellPrice()
        ));

        holder.check.setOnCheckedChangeListener(null);
        holder.check.setChecked(Boolean.TRUE.equals(selected.get(pid)));
        holder.check.setOnCheckedChangeListener((buttonView, isChecked) -> {
            selected.put(pid, isChecked);
            if (isChecked && !quantities.containsKey(pid)) {
                quantities.put(pid, 1);
            }
            holder.qty.removeTextChangedListener(holder.watcher);
            holder.qty.setText(String.valueOf(quantities.getOrDefault(pid, 1)));
            holder.qty.addTextChangedListener(holder.watcher);
            notifyTotal();
        });

        holder.qty.removeTextChangedListener(holder.watcher);
        holder.qty.setText(String.valueOf(quantities.getOrDefault(pid, 1)));
        holder.qty.addTextChangedListener(holder.watcher);
    }

    @Override
    public int getItemCount() {
        // ✅ Возвращаем размер отфильтрованного списка
        return filteredParts.size();
    }

    /**
     * Проверка количеств для отмеченных позиций (1…остаток на складе).
     * ✅ Работает с allParts (полным списком), а не с filteredParts.
     */
    public boolean validateQuantities() {
        for (Part p : allParts) {
            int pid = p.getId();
            if (!Boolean.TRUE.equals(selected.get(pid))) {
                continue;
            }
            int q = quantities.getOrDefault(pid, 1);
            int maxAllowed = p.getQuantity() + alreadyDeducted.getOrDefault(pid, 0);
            if (q < 1 || q > maxAllowed) {
                return false;
            }
        }
        return true;
    }

    /**
     * Собрать позиции заказа (orderId выставит DAO при вставке).
     * ✅ Работает с allParts (полным списком), а не с filteredParts.
     */
    @NonNull
    public List<OrderItem> buildOrderItems() {
        List<OrderItem> out = new ArrayList<>();
        for (Part p : allParts) {
            int pid = p.getId();
            if (!Boolean.TRUE.equals(selected.get(pid))) {
                continue;
            }
            int q = quantities.getOrDefault(pid, 1);
            String pname = p.getName() != null ? p.getName() : "";
            out.add(new OrderItem(0, pid, pname, q, p.getSellPrice()));
            out.get(out.size() - 1).setBuyCost(p.getBuyPrice());
        }
        return out;
    }

    void notifyTotal() {
        double sum = 0d;
        // ✅ Работаем с allParts (полным списком)
        for (Part p : allParts) {
            int pid = p.getId();
            if (!Boolean.TRUE.equals(selected.get(pid))) {
                continue;
            }
            int q = quantities.getOrDefault(pid, 1);
            sum += p.getSellPrice() * q;
        }
        totalListener.onTotalChanged(sum);
    }

    static class QtyWatcher extends TextWatcherStub {
        int partId = -1;
        private final OrderPartPickerAdapter adapter;

        QtyWatcher(OrderPartPickerAdapter adapter) {
            this.adapter = adapter;
        }

        @Override
        public void afterTextChanged(Editable s) {
            if (partId < 0) {
                return;
            }
            try {
                int v = Integer.parseInt(s.toString().trim());
                adapter.quantities.put(partId, Math.max(1, v));
            } catch (NumberFormatException e) {
                adapter.quantities.put(partId, 1);
            }
            adapter.notifyTotal();
        }
    }

    static abstract class TextWatcherStub implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }
    }

    class VH extends RecyclerView.ViewHolder {
        final CheckBox check;
        final TextView name;
        final TextView article;
        final TextView stockPrice;
        final EditText qty;
        final QtyWatcher watcher;

        VH(@NonNull View itemView) {
            super(itemView);
            check = itemView.findViewById(R.id.check_part_selected);
            name = itemView.findViewById(R.id.part_row_name);
            article = itemView.findViewById(R.id.part_row_article);
            stockPrice = itemView.findViewById(R.id.part_row_stock_price);
            qty = itemView.findViewById(R.id.edit_part_qty);
            watcher = new QtyWatcher(OrderPartPickerAdapter.this);
        }
    }
}