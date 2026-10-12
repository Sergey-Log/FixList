package com.fixlist.ui.clients;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.fixlist.R;
import com.fixlist.data.database.entity.Client;

import java.util.HashMap;
import java.util.Map;

/**
 * Адаптер для списка клиентов.
 */
public class ClientAdapter extends ListAdapter<Client, ClientAdapter.ClientViewHolder> {

    private OnClientClickListener onClick;
    private Map<String, int[]> orderCounts = new HashMap<>();

    public ClientAdapter(OnClientClickListener onClick) {
        super(DIFF_CALLBACK);
        this.onClick = onClick;
    }

    /** Обновляет счётчики заказов (всего/активных) по номеру телефона клиента. */
    public void setOrderCounts(Map<String, int[]> counts) {
        this.orderCounts = counts != null ? counts : new HashMap<>();
        notifyDataSetChanged();
    }

    private static final DiffUtil.ItemCallback<Client> DIFF_CALLBACK = new DiffUtil.ItemCallback<Client>() {
        @Override
        public boolean areItemsTheSame(@NonNull Client oldItem, @NonNull Client newItem) {
            return oldItem.getId() == newItem.getId();
        }

        @Override
        public boolean areContentsTheSame(@NonNull Client oldItem, @NonNull Client newItem) {
            return oldItem.getName().equals(newItem.getName()) &&
                    oldItem.getPhone().equals(newItem.getPhone());
        }
    };

    @NonNull
    @Override
    public ClientViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_client, parent, false);
        return new ClientViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ClientViewHolder holder, int position) {
        Client client = getItem(position);

        // ✅ ПЕРЕДАЁМ orderCounts в bind()
        holder.bind(client, orderCounts);

        holder.itemView.setOnClickListener(v -> {
            if (onClick != null) {
                onClick.onClientClick(client);
            }
        });
    }

    static class ClientViewHolder extends RecyclerView.ViewHolder {
        private TextView textName;
        private TextView textPhone;
        private TextView textOrdersCount;
        private android.widget.ImageView btnCall;

        ClientViewHolder(@NonNull View itemView) {
            super(itemView);
            textName = itemView.findViewById(R.id.client_name);
            textPhone = itemView.findViewById(R.id.client_phone);
            textOrdersCount = itemView.findViewById(R.id.client_orders_count);
            btnCall = itemView.findViewById(R.id.client_call_button);
        }

        // ✅ ДОБАВЛЯЕМ ПАРАМЕТР orderCounts
        void bind(Client client, Map<String, int[]> orderCounts) {
            textName.setText(client.getName());
            textPhone.setText(client.getPhone());

            // Нажатие на телефон — скопировать в буфер обмена
            textPhone.setOnClickListener(v -> {
                if (client.getPhone() == null || client.getPhone().isEmpty()) return;
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        itemView.getContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("phone", client.getPhone()));
                android.widget.Toast.makeText(itemView.getContext(), com.fixlist.R.string.phone_copied, android.widget.Toast.LENGTH_SHORT).show();
            });

            // Кнопка звонка — открыть номеронабиратель
            btnCall.setOnClickListener(v -> {
                if (client.getPhone() == null || client.getPhone().isEmpty()) return;
                android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_DIAL,
                        android.net.Uri.parse("tel:" + client.getPhone()));
                itemView.getContext().startActivity(intent);
            });

            // ✅ Теперь используем переданный параметр orderCounts
            int[] counts = orderCounts.get(client.getPhone());
            int total = counts != null ? counts[0] : 0;
            int active = counts != null ? counts[1] : 0;
            textOrdersCount.setText(itemView.getContext().getString(R.string.client_orders_count_full, total, active));
        }
    }

    public interface OnClientClickListener {
        void onClientClick(Client client);
    }
}