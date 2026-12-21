package com.fixlist.ui.orders;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.fixlist.R;
import com.fixlist.data.database.entity.Order;
import com.fixlist.data.database.model.OrderWithItems;
import com.fixlist.profile.BusinessProfile;
import com.fixlist.profile.OrderStatuses;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Адаптер для списка заказов.
 * Отображает OrderWithItems (заказ + позиции).
 */
public class OrderAdapter extends ListAdapter<OrderWithItems, OrderAdapter.OrderViewHolder> {

    private OnOrderClickListener onClick;
    @Nullable
    private BusinessProfile businessProfile;

    public OrderAdapter(OnOrderClickListener onClick) {
        super(DIFF_CALLBACK);
        this.onClick = onClick;
    }

    /** Обновляет профиль бизнеса для отображения названий и цветов статусов. */
    public void setBusinessProfile(@Nullable BusinessProfile profile) {
        this.businessProfile = profile;
        notifyDataSetChanged();
    }

    private static final DiffUtil.ItemCallback<OrderWithItems> DIFF_CALLBACK = new DiffUtil.ItemCallback<OrderWithItems>() {
        @Override
        public boolean areItemsTheSame(@NonNull OrderWithItems oldItem, @NonNull OrderWithItems newItem) {
            return oldItem.order.getId() == newItem.order.getId();
        }

        @Override
        public boolean areContentsTheSame(@NonNull OrderWithItems oldItem, @NonNull OrderWithItems newItem) {
            return oldItem.order.getStatus() == newItem.order.getStatus() &&
                    oldItem.order.getPaymentStatus() == newItem.order.getPaymentStatus() &&
                    oldItem.order.getUpdatedAt() == newItem.order.getUpdatedAt();
        }
    };

    @NonNull
    @Override
    public OrderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_order, parent, false);
        return new OrderViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull OrderViewHolder holder, int position) {
        OrderWithItems orderWithItems = getItem(position);
        String lang = OrderFormBuilder.detectLang(holder.itemView.getContext());
        holder.bind(orderWithItems, businessProfile, lang);

        holder.itemView.setOnClickListener(v -> {
            if (onClick != null) {
                onClick.onOrderClick(orderWithItems);
            }
        });
    }

    static class OrderViewHolder extends RecyclerView.ViewHolder {
        private TextView textClientName;
        private TextView textStatusBadge;
        private TextView textDevice;
        private TextView textDate;
        private TextView textDueAt;
        private TextView textTotal;
        private TextView textPaymentBadge;

        OrderViewHolder(@NonNull View itemView) {
            super(itemView);
            textClientName = itemView.findViewById(R.id.order_client_name);
            textStatusBadge = itemView.findViewById(R.id.order_status_badge);
            textDevice = itemView.findViewById(R.id.order_device);
            textDate = itemView.findViewById(R.id.order_date);
            textDueAt = itemView.findViewById(R.id.order_due_at);
            textTotal = itemView.findViewById(R.id.order_total);
            textPaymentBadge = itemView.findViewById(R.id.order_payment_badge);
        }

        void bind(OrderWithItems orderWithItems, @Nullable BusinessProfile profile, String lang) {
            Order order = orderWithItems.order;

            // Клиент
            textClientName.setText(order.getClientName());

            // Статус с настраиваемым названием и цветом из профиля бизнеса
            textStatusBadge.setText(OrderStatuses.resolveLabel(
                    itemView.getContext(), profile, order.getStatus(), lang));
            textStatusBadge.setBackgroundColor(OrderStatuses.resolveColor(
                    itemView.getContext(), profile, order.getStatus()));

            // Устройство
            textDevice.setText(order.getDeviceInfo());

            // Дата
            SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
            textDate.setText(sdf.format(new Date(order.getCreatedAt())));

            // Пункт 3: ожидаемая дата выдачи — красным и жирным, если просрочено
            if (order.getDueAt() != null) {
                textDueAt.setVisibility(View.VISIBLE);
                String dueText = sdf.format(new Date(order.getDueAt()));
                if (order.isOverdue()) {
                    textDueAt.setText(itemView.getContext().getString(R.string.order_overdue_label) + ": " + dueText);
                    textDueAt.setTextColor(0xFFE53935);
                } else {
                    textDueAt.setText(itemView.getContext().getString(R.string.order_due_at_set, dueText));
                    textDueAt.setTextColor(0xFF757575);
                }
            } else {
                textDueAt.setVisibility(View.GONE);
            }

            // ✅ ИСПРАВЛЕНО: используем метод getTotalPrice() из модели
            // Он уже считает: запчасти + стоимость работы
            double total = orderWithItems.getTotalPrice();
            textTotal.setText(itemView.getContext().getString(R.string.order_list_total, total));

            // Статус оплаты с цветом
            textPaymentBadge.setText(com.fixlist.data.database.entity.Order.getPaymentStatusText(
                    itemView.getContext(), order.getPaymentStatus()));
            textPaymentBadge.setBackgroundColor(getPaymentColor(order.getPaymentStatus()));
        }

        private int getPaymentColor(int paymentStatus) {
            switch (paymentStatus) {
                case 1: return 0xFFFF9800; // Частично — оранжевый
                case 2: return 0xFF4CAF50; // Оплачено — зелёный
                default: return 0xFFE53935; // Не оплачено — красный
            }
        }
    }

    public interface OnOrderClickListener {
        void onOrderClick(OrderWithItems order);
    }
}