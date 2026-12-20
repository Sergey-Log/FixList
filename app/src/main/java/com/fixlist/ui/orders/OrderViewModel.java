package com.fixlist.ui.orders;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.access.AccessUser;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.dao.ClientDao;
import com.fixlist.data.database.dao.HistoryLogDao;
import com.fixlist.data.database.dao.OrderDao;
import com.fixlist.data.database.dao.PartDao;
import com.fixlist.data.database.dao.StockMovementDao;
import com.fixlist.data.database.dao.SyncTombstoneDao;
import com.fixlist.data.database.entity.Client;
import com.fixlist.data.database.entity.HistoryLog;
import com.fixlist.data.database.entity.Order;
import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.data.database.entity.Part;
import com.fixlist.data.database.entity.StockMovement;
import com.fixlist.data.database.entity.SyncTombstone;
import com.fixlist.data.database.model.OrderWithItems;
import com.fixlist.stock.StockAdjustmentPlanner;
import com.fixlist.stock.StockAdjustmentPlanner.PartStock;
import com.fixlist.stock.StockAdjustmentPlanner.Plan;
import com.fixlist.stock.StockAdjustmentPlanner.Shortage;
import com.fixlist.stock.StockAdjustmentPlanner.StockChange;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ViewModel экрана заказов: чтение из Room, запись и автосписание склада в фоновом потоке
 * внутри одной транзакции Room. Импорт из JSON/Firebase ходит в DAO напрямую и склад не трогает.
 */
public class OrderViewModel extends ViewModel {

    /** Колбэк для блокировки сохранения заказа при нехватке остатков на складе. */
    public interface StockErrorCallback {
        void onInsufficientStock(@NonNull String details);
    }

    /** Внутреннее исключение для отката транзакции Room при нехватке остатков. */
    private static final class InsufficientStockException extends RuntimeException {
        final String details;
        InsufficientStockException(String details) {
            this.details = details;
        }
    }

    private final Context appContext;
    private final AppDatabase db;
    private final OrderDao orderDao;
    private final PartDao partDao;
    private final ClientDao clientDao;
    private final HistoryLogDao historyLogDao;
    private final StockMovementDao stockMovementDao;
    private final SyncTombstoneDao syncTombstoneDao;
    private final ExecutorService diskIo = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public OrderViewModel(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.db = AppDatabase.getInstance(this.appContext);
        this.orderDao = db.orderDao();
        this.partDao = db.partDao();
        this.clientDao = db.clientDao();
        this.historyLogDao = db.historyLogDao();
        this.stockMovementDao = db.stockMovementDao();
        this.syncTombstoneDao = db.syncTombstoneDao();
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
     * Сохранить новый заказ, списать складские позиции и записать движения в журнал
     * одной транзакцией Room. При нехватке остатков транзакция откатывается.
     */
    public void insertOrder(
            @NonNull Order order,
            @Nullable List<OrderItem> items,
            @NonNull Runnable onUiSuccess,
            @NonNull StockErrorCallback onStockError,
            @NonNull Runnable onUiError
    ) {
        final AccessUser author = AccessManager.current();
        final List<OrderItem> copyItems = copyItems(items);
        diskIo.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    long newId = orderDao.insertOrder(order);
                    int orderId = (int) newId;
                    order.setId(orderId);

                    applyStockPlanInTransaction(orderId, Collections.emptyList(), copyItems, author);

                    if (!copyItems.isEmpty()) {
                        for (OrderItem item : copyItems) {
                            item.setOrderId(orderId);
                            item.setId(0);
                        }
                        orderDao.insertOrderItems(copyItems);
                    }

                    // Автоматически добавить клиента если телефон не пустой и не дублируется
                    String phone = order.getClientPhone();
                    if (phone != null && !phone.trim().isEmpty()) {
                        Client existing = clientDao.findByPhone(phone.trim());
                        if (existing == null) {
                            Client client = new Client();
                            client.setName(order.getClientName() != null ? order.getClientName() : "");
                            client.setPhone(phone.trim());
                            client.setCreatedAt(System.currentTimeMillis());
                            clientDao.insertClient(client);
                        }
                    }
                });
                mainHandler.post(onUiSuccess);
            } catch (InsufficientStockException e) {
                mainHandler.post(() -> onStockError.onInsufficientStock(e.details));
            } catch (Exception e) {
                mainHandler.post(onUiError);
            }
        });
    }

    /**
     * Обновить карточку заказа без изменения состава позиций и остатков склада.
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
     * Обновить карточку заказа и заменить его позиции в одной транзакции Room:
     * возвращает списанные ранее позиции, проверяет остатки, списывает новый набор,
     * пишет движения склада в журнал. При нехватке остатков не меняется ничего.
     */
    public void updateOrderWithItems(
            @NonNull Order order,
            @Nullable List<OrderItem> newItems,
            @NonNull Runnable onUiSuccess,
            @NonNull StockErrorCallback onStockError,
            @NonNull Runnable onUiError
    ) {
        final AccessUser author = AccessManager.current();
        final List<OrderItem> copyItems = copyItems(newItems);
        diskIo.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    int orderId = order.getId();
                    List<OrderItem> oldItems = orderDao.getOrderItemsSync(orderId);
                    applyStockPlanInTransaction(orderId, oldItems, copyItems, author);

                    order.setUpdatedAt(System.currentTimeMillis());
                    orderDao.updateOrder(order);
                    orderDao.deleteOrderItemsById(orderId);
                    if (!copyItems.isEmpty()) {
                        for (OrderItem item : copyItems) {
                            item.setOrderId(orderId);
                            item.setId(0);
                        }
                        orderDao.insertOrderItems(copyItems);
                    }
                });
                mainHandler.post(onUiSuccess);
            } catch (InsufficientStockException e) {
                mainHandler.post(() -> onStockError.onInsufficientStock(e.details));
            } catch (Exception e) {
                mainHandler.post(onUiError);
            }
        });
    }

    /**
     * Удалить заказ и все связанные позиции одной транзакцией, вернув на склад
     * только те позиции, которые ранее были списаны ({@code stockDeducted == true}).
     */
    public void deleteOrder(@NonNull Order order, @NonNull Runnable onUiSuccess, @NonNull Runnable onUiError) {
        final AccessUser author = AccessManager.current();
        diskIo.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    int orderId = order.getId();
                    List<OrderItem> oldItems = orderDao.getOrderItemsSync(orderId);
                    applyStockPlanInTransaction(orderId, oldItems, Collections.emptyList(), author);
                    if (order.getUuid() != null && !order.getUuid().isEmpty()) {
                        syncTombstoneDao.insert(new SyncTombstone(
                                SyncTombstone.TYPE_ORDER, order.getUuid(), System.currentTimeMillis()));
                    }
                    orderDao.deleteOrderWithItems(order);
                });
                mainHandler.post(onUiSuccess);
            } catch (Exception e) {
                mainHandler.post(onUiError);
            }
        });
    }

    /**
     * Рассчитывает и применяет движения склада внутри активной транзакции Room.
     * Кассовых операций не создаёт.
     */
    private void applyStockPlanInTransaction(
            int orderId,
            @NonNull List<OrderItem> oldItems,
            @NonNull List<OrderItem> newItems,
            @NonNull AccessUser author
    ) {
        Set<Integer> partIds = new HashSet<>();
        for (OrderItem item : oldItems) {
            if (item != null && item.getPartId() > 0) partIds.add(item.getPartId());
        }
        for (OrderItem item : newItems) {
            if (item != null && item.getPartId() > 0) partIds.add(item.getPartId());
        }

        Map<Integer, PartStock> stockMap = new HashMap<>();
        Map<Integer, String> uuidByPartId = new HashMap<>();
        for (int pid : partIds) {
            Part part = partDao.getPartByIdSync(pid);
            if (part != null) {
                stockMap.put(pid, new PartStock(part.getId(), part.getName(), part.getQuantity()));
                if (part.getUuid() != null) uuidByPartId.put(pid, part.getUuid());
            }
        }

        Plan plan = StockAdjustmentPlanner.plan(oldItems, newItems, stockMap);
        if (!plan.ok) {
            StringBuilder sb = new StringBuilder();
            for (Shortage s : plan.shortages) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(appContext.getString(
                        R.string.order_stock_insufficient_item,
                        s.partName, s.available, s.required
                ));
            }
            throw new InsufficientStockException(sb.toString());
        }

        for (StockChange change : plan.changes) {
            partDao.updateQuantity(change.partId, change.newQuantity);
            String partUuid = uuidByPartId.get(change.partId);
            if (partUuid != null && !partUuid.isEmpty()) {
                String reason = change.delta < 0
                        ? StockMovement.REASON_ORDER_DEDUCT : StockMovement.REASON_ORDER_RETURN;
                stockMovementDao.insert(new StockMovement(
                        partUuid, change.partId, change.delta, reason, author.id, author.name));
            }
            String desc = change.delta < 0
                    ? appContext.getString(R.string.history_stock_order_deduct,
                            orderId, change.partName, change.oldQuantity, change.newQuantity)
                    : appContext.getString(R.string.history_stock_order_return,
                            orderId, change.partName, change.oldQuantity, change.newQuantity);
            HistoryLog log = new HistoryLog(HistoryLog.CATEGORY_PART, HistoryLog.ACTION_EDIT, desc);
            log.setAuthorId(author.id);
            log.setAuthorName(author.name);
            historyLogDao.insert(log);
        }

        for (OrderItem item : newItems) {
            if (item == null) continue;
            boolean deducted = item.getPartId() > 0 && plan.deductedPartIds.contains(item.getPartId());
            item.setStockDeducted(deducted);
        }
    }

    /** Независимая копия списка позиций, чтобы фоновый поток не гонялся с UI. */
    @NonNull
    private static List<OrderItem> copyItems(@Nullable List<OrderItem> source) {
        List<OrderItem> out = new ArrayList<>();
        if (source == null) return out;
        for (OrderItem src : source) {
            if (src == null) continue;
            OrderItem copy = new OrderItem(src.getOrderId(), src.getPartId(),
                    src.getPartName(), src.getQuantity(), src.getPrice());
            copy.setId(src.getId());
            copy.setBuyCost(src.getBuyCost());
            copy.setStockDeducted(src.isStockDeducted());
            out.add(copy);
        }
        return out;
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        diskIo.shutdown();
    }
}
