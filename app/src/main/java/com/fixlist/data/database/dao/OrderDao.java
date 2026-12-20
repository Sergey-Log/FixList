package com.fixlist.data.database.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import com.fixlist.data.database.entity.Order;
import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.data.database.model.OrderWithItems;

import java.util.List;

@Dao
public interface OrderDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insertOrder(Order order);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertOrderItem(OrderItem item);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertOrderItems(List<OrderItem> items);

    @Update
    void updateOrder(Order order);

    @Query("DELETE FROM orders WHERE id = :orderId")
    void deleteOrderById(int orderId);

    @Query("DELETE FROM order_items WHERE orderId = :orderId")
    void deleteOrderItemsById(int orderId);

    /**
     * Обновляет updatedAt заказа без изменения остальных полей. Нужен, чтобы «тронуть»
     * таблицу `orders`: LiveData из {@link #getAllOrdersWithItems()} отслеживает изменения
     * только по таблицам, упомянутым в тексте @Query (то есть `orders`), а не по таблице
     * связанной сущности `order_items` из @Relation. Без этого вызова список заказов не
     * обновлялся бы сразу после добавления/изменения запчастей — только после следующего
     * изменения самой таблицы `orders` (например, при перезапуске приложения).
     */
    @Query("UPDATE orders SET updatedAt = :timestamp WHERE id = :orderId")
    void touchUpdatedAt(int orderId, long timestamp);

    @Query("SELECT * FROM orders ORDER BY createdAt DESC")
    LiveData<List<Order>> getAllOrders();

    @Transaction
    @Query("SELECT * FROM orders ORDER BY CASE WHEN status = 4 AND paymentStatus = 2 THEN 1 ELSE 0 END ASC, createdAt DESC")
    LiveData<List<OrderWithItems>> getAllOrdersWithItems();

    @Transaction
    @Query("SELECT * FROM orders ORDER BY createdAt DESC")
    List<OrderWithItems> getAllOrdersWithItemsSync();

    @Query("DELETE FROM orders")
    void deleteAllOrders();

    @Query("SELECT * FROM orders WHERE id = :id")
    LiveData<Order> getOrderById(int id);

    @Query("SELECT * FROM order_items WHERE orderId = :orderId")
    LiveData<List<OrderItem>> getOrderItems(int orderId);

    /** Синхронное чтение позиций заказа (для расчёта возврата/списания склада в транзакции). */
    @Query("SELECT * FROM order_items WHERE orderId = :orderId")
    List<OrderItem> getOrderItemsSync(int orderId);

    @Transaction
    default void insertOrderWithItems(Order order, List<OrderItem> items) {
        long newId = insertOrder(order);
        if (items != null && !items.isEmpty()) {
            for (OrderItem item : items) {
                item.setOrderId((int) newId);
            }
            insertOrderItems(items);
        }
    }

    @Transaction
    default void deleteOrderWithItems(Order order) {
        deleteOrderItemsById(order.getId());
        deleteOrderById(order.getId());
    }

    /**
     * Заменяет позиции заказа новым набором одной транзакцией и «трогает» updatedAt
     * заказа — см. {@link #touchUpdatedAt(int, long)} — чтобы список заказов и его
     * итоговая сумма обновились мгновенно, без перезапуска приложения.
     */
    @Transaction
    default void replaceOrderItems(int orderId, List<OrderItem> items) {
        deleteOrderItemsById(orderId);
        if (items != null && !items.isEmpty()) {
            for (OrderItem item : items) {
                item.setOrderId(orderId);
                item.setId(0);
            }
            insertOrderItems(items);
        }
        touchUpdatedAt(orderId, System.currentTimeMillis());
    }
}