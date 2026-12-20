package com.fixlist.ui.parts;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.fixlist.R;
import com.fixlist.data.database.entity.Part;

import java.io.File;

/**
 * Адаптер для списка запчастей (СКЛАД).
 *
 * Функции:
 * - Короткий клик → редактирование запчасти
 * - Долгий клик → удаление запчасти (с подтверждением)
 *
 * Отображает:
 * - Фото (если есть)
 * - Название (обязательно)
 * - Артикул (если есть)
 * - Количество
 * - Цена закупки (если > 0)
 */
public class PartsAdapter extends ListAdapter<Part, PartsAdapter.PartViewHolder> {

    private OnPartClickListener onClick;
    private OnPartLongClickListener onLongClick;

    public PartsAdapter(OnPartClickListener onClick, OnPartLongClickListener onLongClick) {
        super(DIFF_CALLBACK);
        this.onClick = onClick;
        this.onLongClick = onLongClick;
    }

    private static final DiffUtil.ItemCallback<Part> DIFF_CALLBACK = new DiffUtil.ItemCallback<Part>() {
        @Override
        public boolean areItemsTheSame(@NonNull Part oldItem, @NonNull Part newItem) {
            return oldItem.getId() == newItem.getId();
        }

        @Override
        public boolean areContentsTheSame(@NonNull Part oldItem, @NonNull Part newItem) {
            // ✅ Добавили сравнение photoPath
            boolean samePhoto = (oldItem.getPhotoPath() == null && newItem.getPhotoPath() == null)
                    || (oldItem.getPhotoPath() != null && oldItem.getPhotoPath().equals(newItem.getPhotoPath()));

            return oldItem.getName().equals(newItem.getName()) &&
                    oldItem.getQuantity() == newItem.getQuantity() &&
                    oldItem.getBuyPrice() == newItem.getBuyPrice() &&
                    oldItem.getSellPrice() == newItem.getSellPrice() &&
                    java.util.Objects.equals(oldItem.getLocation(), newItem.getLocation()) &&
                    samePhoto;
        }
    };

    @NonNull
    @Override
    public PartViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_part, parent, false);
        return new PartViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PartViewHolder holder, int position) {
        Part part = getItem(position);
        holder.bind(part);

        holder.itemView.setOnClickListener(v -> {
            if (onClick != null) {
                onClick.onPartClick(part);
            }
        });

        holder.itemView.setOnLongClickListener(v -> {
            if (onLongClick != null) {
                onLongClick.onPartLongClick(part);
                return true;
            }
            return false;
        });
    }

    static class PartViewHolder extends RecyclerView.ViewHolder {
        private TextView textName;
        private TextView textArticle;
        private TextView textQuantity;
        private TextView textLocation;
        private TextView textPrice;
        private ImageView imagePhoto;  // ✅ Добавили

        PartViewHolder(@NonNull View itemView) {
            super(itemView);
            textName = itemView.findViewById(R.id.part_name);
            textArticle = itemView.findViewById(R.id.part_article);
            textQuantity = itemView.findViewById(R.id.part_quantity);
            textLocation = itemView.findViewById(R.id.part_location);
            textPrice = itemView.findViewById(R.id.part_price);
            imagePhoto = itemView.findViewById(R.id.part_photo);  // ✅ Добавили
        }

        void bind(Part part) {
            // Название (всегда есть)
            textName.setText(part.getName());

            // Артикул (показываем только если есть)
            if (part.getArticle() != null && !part.getArticle().isEmpty()) {
                textArticle.setText("Арт: " + part.getArticle());
                textArticle.setVisibility(View.VISIBLE);
            } else {
                textArticle.setVisibility(View.GONE);
            }

            // Количество с визуальной подсветкой малого остатка (≤2) и отсутствия (0)
            int qty = part.getQuantity();
            String qtyText = itemView.getContext().getString(R.string.parts_list_quantity, qty);
            if (qty <= 0) {
                textQuantity.setText(qtyText + itemView.getContext().getString(R.string.parts_out_of_stock_suffix));
                textQuantity.setTextColor(0xFFD32F2F);
                textQuantity.setTypeface(null, android.graphics.Typeface.BOLD);
            } else if (qty <= 2) {
                textQuantity.setText(qtyText);
                textQuantity.setTextColor(androidx.core.content.ContextCompat.getColor(
                        itemView.getContext(), R.color.orange));
                textQuantity.setTypeface(null, android.graphics.Typeface.BOLD);
            } else {
                textQuantity.setText(qtyText);
                textQuantity.setTextColor(androidx.core.content.ContextCompat.getColor(
                        itemView.getContext(), R.color.stat_text_secondary));
                textQuantity.setTypeface(null, android.graphics.Typeface.NORMAL);
            }

            // Местоположение (показываем только если указано)
            if (part.getLocation() != null && !part.getLocation().trim().isEmpty()) {
                textLocation.setText(itemView.getContext().getString(R.string.part_location_label, part.getLocation().trim()));
                textLocation.setVisibility(View.VISIBLE);
            } else {
                textLocation.setVisibility(View.GONE);
            }

            // Цена продажи (показываем только если > 0)
            if (part.getSellPrice() > 0) {
                textPrice.setText(itemView.getContext().getString(R.string.part_sell_price_label, part.getSellPrice()));
                textPrice.setVisibility(View.VISIBLE);
            } else {
                textPrice.setVisibility(View.GONE);
            }

            // ✅ Отображение фото запчасти
            if (part.getPhotoPath() != null && !part.getPhotoPath().isEmpty()) {
                File file = new File(part.getPhotoPath());
                if (file.exists()) {
                    try {
                        android.graphics.Bitmap bitmap = android.graphics.BitmapFactory
                                .decodeFile(file.getAbsolutePath());
                        if (bitmap != null) {
                            imagePhoto.setImageBitmap(bitmap);
                            imagePhoto.setVisibility(View.VISIBLE);
                        } else {
                            imagePhoto.setVisibility(View.GONE);
                        }
                    } catch (Exception e) {
                        imagePhoto.setVisibility(View.GONE);
                    }
                } else {
                    imagePhoto.setVisibility(View.GONE);
                }
            } else {
                imagePhoto.setVisibility(View.GONE);
            }
        }
    }

    public interface OnPartClickListener {
        void onPartClick(Part part);
    }

    public interface OnPartLongClickListener {
        void onPartLongClick(Part part);
    }
}