package com.fixlist.ui.orders;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;

import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.dao.OrderDao;
import com.fixlist.data.database.dao.PartDao;
import com.fixlist.data.database.entity.Order;
import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.data.database.entity.Part;
import com.fixlist.data.database.model.OrderWithItems;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ViewModel экрана заказов: чтение из Room, запись в фоновом потоке.
 */
public class OrderViewModel extends ViewModel {

    private final OrderDao orderDao;
    private final PartDao partDao;
    private final com.fixlist.data.database.dao.ClientDao clientDao;
    private final ExecutorService diskIo = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public OrderViewModel(@NonNull Context context) {
        AppDatabase db = AppDatabase.getInstance(context.getApplicationContext());
        this.orderDao = db.orderDao();
        this.partDao = db.partDao();
        this.clientDao = db.clientDao();
    }

    @NonNull
    public LiveData<List<OrderWithItems>> getAllOrdersWithItems() {
        return orderDao.getAllOrdersWithItems();
    }

    @NonNull
    public LiveData<Order> getOrderById(int id) {
        return orderDao.getOrderById(id);
    }

    @NonNull
    public LiveData<List<OrderItem>> getOrderItems(int orderId) {
        return orderDao.getOrderItems(orderId);
    }

    @NonNull
    public LiveData<List<Part>> getAllParts() {
        return partDao.getAllParts();
    }

    /**
     * Сохранить заказ и позиции в одной транзакции Room.
     */
    public void insertOrder(
            @NonNull Order order,
            @Nullable List<OrderItem> items,
            @NonNull Runnable onUiSuccess,
            @NonNull Runnable onUiError
    ) {
        diskIo.execute(() -> {
            try {
                orderDao.insertOrderWithItems(order, items);

                // Автоматически добавить клиента если телефон не пустой и не дублируется
                String phone = order.getClientPhone();
                if (phone != null && !phone.trim().isEmpty()) {
                    com.fixlist.data.database.entity.Client existing = clientDao.findByPhone(phone.trim());
                    if (existing == null) {
                        com.fixlist.data.database.entity.Client client =
                                new com.fixlist.data.database.entity.Client();
                        client.setName(order.getClientName() != null ? order.getClientName() : "");
                        client.setPhone(phone.trim());
                        client.setCreatedAt(System.currentTimeMillis());
                        clientDao.insertClient(client);
                    }
                }

                mainHandler.post(onUiSuccess);
            } catch (Exception e) {
                mainHandler.post(onUiError);
            }
        });
    }

    /**
     * Обновить карточку заказа (без замены состава позиций).
     */
    public void updateOrder(@NonNull Order order, @NonNull Runnable onUiSuccess, @NonNull Runnable onUiError) {
        diskIo.execute(() -> {
            try {
                order.setUpdatedAt(System.currentTimeMillis());
                orderDao.updateOrder(order);
                mainHandler.post(onUiSuccess);
            } catch (Exception e) {
                mainHandler.post(onUiError);
            }
        });
    }

    /**
     * Удалить заказ и все связанные позиции.
     */
    public void deleteOrder(@NonNull Order order, @NonNull Runnable onUiSuccess, @NonNull Runnable onUiError) {
        diskIo.execute(() -> {
            try {
                orderDao.deleteOrderWithItems(order);
                mainHandler.post(onUiSuccess);
            } catch (Exception e) {
                mainHandler.post(onUiError);
            }
        });
    }

    /**
     * Добавить одну запчасть в существующий заказ.
     */
    public void addPartToOrder(int orderId, OrderItem item, Runnable onSuccess, Runnable onError) {
        diskIo.execute(() -> {
            try {
                item.setOrderId(orderId);
                orderDao.insertOrderItem(item);
                // «Трогаем» updatedAt — иначе список заказов не увидит новую позицию мгновенно
                // (см. комментарий к OrderDao.touchUpdatedAt).
                orderDao.touchUpdatedAt(orderId, System.currentTimeMillis());
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                mainHandler.post(onError);
            }
        });
    }

    /**
     * Добавить несколько запчастей в существующий заказ.
     * ✅ ИСПРАВЛЕНО: сначала удаляет старые позиции, потом добавляет новые.
     */
    public void addPartsToOrder(int orderId, List<OrderItem> items, Runnable onSuccess, Runnable onError) {
        diskIo.execute(() -> {
            try {
                // ✅ Одна транзакция: удаляет старые позиции, добавляет новые и «трогает»
                // updatedAt заказа — это гарантирует мгновенное обновление суммы в списке
                // (см. комментарий к OrderDao.touchUpdatedAt).
                orderDao.replaceOrderItems(orderId, items);
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                mainHandler.post(onError);
            }
        });
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        diskIo.shutdown();
    }
}