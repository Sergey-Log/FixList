package com.fixlist.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.fixlist.data.database.entity.Order;
import com.fixlist.data.database.entity.OrderItem;
import com.fixlist.data.database.model.OrderWithItems;
import com.fixlist.utils.PayoutCalculator.RoleConfig;
import com.fixlist.utils.PayoutCalculator.ValidationError;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class PayoutCalculatorTest {

    private static OrderWithItems order(double workPrice, double partSell, double partBuy,
                                        Integer receivedBy, Integer completedBy) {
        OrderWithItems owi = new OrderWithItems();
        Order o = new Order();
        o.setWorkPrice(workPrice);
        o.setReceivedByEmployeeId(receivedBy);
        o.setCompletedByEmployeeId(completedBy);
        owi.order = o;
        if (partSell > 0 || partBuy > 0) {
            OrderItem item = new OrderItem(1, 1, "Запчасть", 1, partSell);
            item.setBuyCost(partBuy);
            owi.items = Collections.singletonList(item);
        } else {
            owi.items = Collections.emptyList();
        }
        return owi;
    }

    @Test
    public void percentSplitBetweenDifferentEmployeesAndOwner() {
        PayoutCalculator calc = new PayoutCalculator(50, 30, 70);
        // Прибыль = 2000 + 1000 - 600 = 2400 -> владелец 1200, пул 1200 -> 360 и 840
        OrderWithItems owi = order(2000, 1000, 600, 1, 2);
        PayoutCalculator.Result r = calc.calculate(Collections.singletonList(owi));
        assertEquals(1200.0, r.ownerTotal, 0.001);
        assertEquals(360.0, r.employeeTotals.get(1), 0.001);
        assertEquals(840.0, r.employeeTotals.get(2), 0.001);
    }

    @Test
    public void sameEmployeeGetsEntireWorkerPool() {
        PayoutCalculator calc = new PayoutCalculator(40, 30, 70);
        OrderWithItems owi = order(1000, 0, 0, 5, 5);
        PayoutCalculator.Result r = calc.calculate(Collections.singletonList(owi));
        assertEquals(400.0, r.ownerTotal, 0.001);
        assertEquals(600.0, r.employeeTotals.get(5), 0.001);
    }

    @Test
    public void orderWithoutEmployeesCountsFullProfitForOwner() {
        PayoutCalculator calc = new PayoutCalculator(50, 50, 50);
        OrderWithItems owi = order(3000, 1000, 500, null, null); // прибыль 3500
        PayoutCalculator.Result r = calc.calculate(Collections.singletonList(owi));
        assertEquals(3500.0, r.ownerTotal, 0.001);
        assertTrue(r.employeeTotals.isEmpty());
    }

    @Test
    public void fixedGreaterThanProfitNeverProducesNegativePayouts() {
        PayoutCalculator calc = new PayoutCalculator(
                RoleConfig.fixed(5000),
                RoleConfig.fixed(1000),
                RoleConfig.percent(100)
        );
        OrderWithItems owi = order(800, 0, 0, 1, 2);
        PayoutCalculator.Result r = calc.calculate(Collections.singletonList(owi));
        assertEquals(800.0, r.ownerTotal, 0.001);
        assertEquals(0.0, r.employeeTotals.get(1), 0.001);
        assertEquals(0.0, r.employeeTotals.get(2), 0.001);
    }

    @Test
    public void negativeProfitProducesZeroPayouts() {
        PayoutCalculator calc = new PayoutCalculator(50, 50, 50);
        OrderWithItems owi = order(0, 500, 1000, 1, 2); // прибыль -500
        PayoutCalculator.Result r = calc.calculate(Collections.singletonList(owi));
        assertEquals(0.0, r.ownerTotal, 0.001);
        assertEquals(0.0, r.employeeTotals.get(1), 0.001);
        assertEquals(0.0, r.employeeTotals.get(2), 0.001);
    }

    @Test
    public void mixedFixedAndPercentSplit() {
        PayoutCalculator calc = new PayoutCalculator(
                RoleConfig.percent(50),
                RoleConfig.fixed(200),
                RoleConfig.percent(100)
        );
        OrderWithItems owi = order(1000, 0, 0, 1, 2); // владелец 500, пул 500 -> приёмщик 200, исполнитель 300
        PayoutCalculator.Result r = calc.calculate(Collections.singletonList(owi));
        assertEquals(500.0, r.ownerTotal, 0.001);
        assertEquals(200.0, r.employeeTotals.get(1), 0.001);
        assertEquals(300.0, r.employeeTotals.get(2), 0.001);
    }

    @Test
    public void manualOverridesTakePrecedenceOverFormula() {
        PayoutCalculator calc = new PayoutCalculator(50, 30, 70);
        OrderWithItems owi = order(2000, 0, 0, 1, 2);
        owi.order.setReceivedPayoutOverride(250.0);
        PayoutCalculator.Result r = calc.calculate(Collections.singletonList(owi));
        assertEquals(1000.0, r.ownerTotal, 0.001);
        assertEquals(250.0, r.employeeTotals.get(1), 0.001);
        assertEquals(700.0, r.employeeTotals.get(2), 0.001);
    }

    @Test
    public void validationRejectsInvalidPercentagesAndNegativeAmounts() {
        assertEquals(ValidationError.OK,
                PayoutCalculator.validate(RoleConfig.percent(50), RoleConfig.percent(40), RoleConfig.percent(60)));
        assertEquals(ValidationError.WORKER_PERCENT_EXCEEDS_100,
                PayoutCalculator.validate(RoleConfig.percent(50), RoleConfig.percent(60), RoleConfig.percent(50)));
        assertEquals(ValidationError.INVALID_PERCENT,
                PayoutCalculator.validate(RoleConfig.percent(101), RoleConfig.percent(50), RoleConfig.percent(50)));
        assertEquals(ValidationError.NEGATIVE_AMOUNT,
                PayoutCalculator.validate(RoleConfig.fixed(-10), RoleConfig.percent(50), RoleConfig.percent(50)));
    }

    @Test
    public void performanceFor10000OrdersIsWellUnderOneSecond() {
        PayoutCalculator calc = new PayoutCalculator(50, 35, 65);
        List<OrderWithItems> batch = new ArrayList<>(10000);
        for (int i = 0; i < 10000; i++) {
            batch.add(order(1500 + (i % 500), 800, 400, (i % 5) + 1, ((i + 1) % 5) + 1));
        }
        long startNs = System.nanoTime();
        PayoutCalculator.Result r = calc.calculate(batch);
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        assertTrue("Expected positive owner total", r.ownerTotal > 0);
        assertTrue("Calculation for 10,000 orders must finish in <= 1000 ms, took " + elapsedMs + " ms",
                elapsedMs < 1000L);
    }
}
