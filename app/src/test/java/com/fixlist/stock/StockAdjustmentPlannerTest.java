package com.fixlist.stock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.stock.StockAdjustmentPlanner.PartStock;
import com.fixlist.stock.StockAdjustmentPlanner.Plan;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class StockAdjustmentPlannerTest {

    private static OrderItem item(int partId, String name, int qty, boolean deducted) {
        OrderItem it = new OrderItem(1, partId, name, qty, 1000);
        it.setStockDeducted(deducted);
        return it;
    }

    private static Map<Integer, PartStock> stock(PartStock... parts) {
        Map<Integer, PartStock> map = new HashMap<>();
        for (PartStock p : parts) map.put(p.id, p);
        return map;
    }

    @Test
    public void newOrderDeductsWarehouseItemsAndMarksThemDeducted() {
        Map<Integer, PartStock> s = stock(new PartStock(10, "Дисплей", 5));
        Plan plan = StockAdjustmentPlanner.plan(
                Collections.emptyList(),
                Collections.singletonList(item(10, "Дисплей", 2, false)),
                s
        );
        assertTrue(plan.ok);
        assertEquals(1, plan.changes.size());
        assertEquals(10, plan.changes.get(0).partId);
        assertEquals(5, plan.changes.get(0).oldQuantity);
        assertEquals(3, plan.changes.get(0).newQuantity);
        assertEquals(-2, plan.changes.get(0).delta);
        assertTrue(plan.deductedPartIds.contains(10));
    }

    @Test
    public void insufficientStockBlocksEntireSaveAndProducesNoChanges() {
        Map<Integer, PartStock> s = stock(
                new PartStock(10, "Дисплей", 5),
                new PartStock(11, "АКБ", 1)
        );
        Plan plan = StockAdjustmentPlanner.plan(
                Collections.emptyList(),
                Arrays.asList(
                        item(10, "Дисплей", 2, false),
                        item(11, "АКБ", 3, false)
                ),
                s
        );
        assertFalse(plan.ok);
        assertTrue(plan.changes.isEmpty());
        assertTrue(plan.deductedPartIds.isEmpty());
        assertEquals(1, plan.shortages.size());
        assertEquals(11, plan.shortages.get(0).partId);
        assertEquals("АКБ", plan.shortages.get(0).partName);
        assertEquals(1, plan.shortages.get(0).available);
        assertEquals(3, plan.shortages.get(0).required);
    }

    @Test
    public void manualItemsNeverTouchWarehouse() {
        Map<Integer, PartStock> s = stock(new PartStock(10, "Дисплей", 5));
        Plan plan = StockAdjustmentPlanner.plan(
                Collections.singletonList(item(0, "Ручная деталь", 2, true)),
                Collections.singletonList(item(0, "Другая ручная", 4, false)),
                s
        );
        assertTrue(plan.ok);
        assertTrue(plan.changes.isEmpty());
        assertTrue(plan.deductedPartIds.isEmpty());
    }

    @Test
    public void deleteOrderReturnsOnlyPreviouslyDeductedItems() {
        Map<Integer, PartStock> s = stock(
                new PartStock(10, "Дисплей", 3),
                new PartStock(11, "Шлейф", 4)
        );
        Plan plan = StockAdjustmentPlanner.plan(
                Arrays.asList(
                        item(10, "Дисплей", 2, true),
                        item(11, "Шлейф", 1, false) // старый заказ до автосписания
                ),
                Collections.emptyList(),
                s
        );
        assertTrue(plan.ok);
        assertEquals(1, plan.changes.size());
        assertEquals(10, plan.changes.get(0).partId);
        assertEquals(3, plan.changes.get(0).oldQuantity);
        assertEquals(5, plan.changes.get(0).newQuantity);
        assertEquals(2, plan.changes.get(0).delta);
    }

    @Test
    public void editOrderAccountsForReturnedOldDeductedStock() {
        // На складе сейчас 0, но в этом заказе уже списано 2 шт.
        // Пользователь меняет количество с 2 на 2 (и добавляет другую запчасть):
        Map<Integer, PartStock> s = stock(
                new PartStock(10, "Дисплей", 0),
                new PartStock(11, "Клей", 3)
        );
        Plan plan = StockAdjustmentPlanner.plan(
                Collections.singletonList(item(10, "Дисплей", 2, true)),
                Arrays.asList(
                        item(10, "Дисплей", 2, false),
                        item(11, "Клей", 1, false)
                ),
                s
        );
        assertTrue(plan.ok);
        // По дисплею дельта 0 — лишнего изменения и записи в журнал нет, но флаг deducted остаётся!
        assertEquals(1, plan.changes.size());
        assertEquals(11, plan.changes.get(0).partId);
        assertEquals(-1, plan.changes.get(0).delta);
        assertTrue(plan.deductedPartIds.contains(10));
        assertTrue(plan.deductedPartIds.contains(11));
    }

    @Test
    public void editOrderIncreaseAndDecreaseQuantities() {
        Map<Integer, PartStock> s = stock(
                new PartStock(10, "Дисплей", 2),
                new PartStock(11, "АКБ", 1)
        );
        // Было: дисплей 2 (списан), АКБ 3 (списана). Стало: дисплей 4, АКБ 1.
        Plan plan = StockAdjustmentPlanner.plan(
                Arrays.asList(item(10, "Дисплей", 2, true), item(11, "АКБ", 3, true)),
                Arrays.asList(item(10, "Дисплей", 4, false), item(11, "АКБ", 1, false)),
                s
        );
        assertTrue(plan.ok);
        assertEquals(2, plan.changes.size());
        assertEquals(-2, plan.changes.get(0).delta); // 2 + 2 - 4 = 0
        assertEquals(0, plan.changes.get(0).newQuantity);
        assertEquals(2, plan.changes.get(1).delta);  // 1 + 3 - 1 = 3
        assertEquals(3, plan.changes.get(1).newQuantity);
    }

    @Test
    public void editOrderExceedingStockPlusReturnedIsBlocked() {
        Map<Integer, PartStock> s = stock(new PartStock(10, "Дисплей", 1));
        Plan plan = StockAdjustmentPlanner.plan(
                Collections.singletonList(item(10, "Дисплей", 2, true)),
                Collections.singletonList(item(10, "Дисплей", 4, false)),
                s
        );
        assertFalse(plan.ok);
        assertEquals(1, plan.shortages.size());
        assertEquals(3, plan.shortages.get(0).available); // 1 на складе + 2 в заказе
        assertEquals(4, plan.shortages.get(0).required);
    }

    @Test
    public void deletedPartIsSkippedSilentlyOnReturnAndEdit() {
        Map<Integer, PartStock> emptyStock = stock();
        Plan onDelete = StockAdjustmentPlanner.plan(
                Collections.singletonList(item(99, "Удалённая", 2, true)),
                Collections.emptyList(),
                emptyStock
        );
        assertTrue(onDelete.ok);
        assertTrue(onDelete.changes.isEmpty());

        Plan onEdit = StockAdjustmentPlanner.plan(
                Collections.singletonList(item(99, "Удалённая", 2, true)),
                Collections.singletonList(item(99, "Удалённая", 2, false)),
                emptyStock
        );
        assertTrue(onEdit.ok);
        assertTrue(onEdit.changes.isEmpty());
        assertFalse(onEdit.deductedPartIds.contains(99));
    }

    @Test
    public void duplicatePartIdsInNewItemsAreSummedBeforeCheck() {
        Map<Integer, PartStock> s = stock(new PartStock(10, "Винт", 3));
        Plan plan = StockAdjustmentPlanner.plan(
                Collections.emptyList(),
                Arrays.asList(
                        item(10, "Винт", 2, false),
                        item(10, "Винт", 2, false)
                ),
                s
        );
        assertFalse(plan.ok);
        assertEquals(3, plan.shortages.get(0).available);
        assertEquals(4, plan.shortages.get(0).required);
    }

    @Test
    public void weightedAverageBuyPriceFormula() {
        // 2 шт по 100 + приход 2 шт по 200 -> 4 шт по 150
        assertEquals(150.0, StockAdjustmentPlanner.weightedAverageBuyPrice(100.0, 2, 200.0, 2), 0.001);
        // 0 шт по 0 + приход 5 шт по 300 -> 300
        assertEquals(300.0, StockAdjustmentPlanner.weightedAverageBuyPrice(0.0, 0, 300.0, 5), 0.001);
        // отрицательная цена игнорируется
        assertEquals(100.0, StockAdjustmentPlanner.weightedAverageBuyPrice(100.0, 2, -5.0, 3), 0.001);
        // нулевой приход игнорируется
        assertEquals(100.0, StockAdjustmentPlanner.weightedAverageBuyPrice(100.0, 2, 250.0, 0), 0.001);
    }
}
