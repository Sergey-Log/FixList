package com.fixlist.data.database.model;

import androidx.room.Embedded;
import androidx.room.Relation;

import com.fixlist.data.database.entity.Order;
import com.fixlist.data.database.entity.OrderItem;

import java.util.Collections;
import java.util.List;

public class OrderWithItems {

    @Embedded
    public Order order;

    @Relation(parentColumn = "id", entityColumn = "orderId", entity = OrderItem.class)
    public List<OrderItem> items;

    /** Сумма запчастей */
    public double getPartsPrice() {
        if (items == null || items.isEmpty()) return 0d;
        double sum = 0d;
        for (OrderItem item : items) sum += item.getTotal();
        return sum;
    }

    /**
     * Итого = запчасти + работа, если сумма не введена вручную.
     * Если у заказа задан {@code manualTotal} — используется он, независимо от
     * состава запчастей (часть деталей может закупаться под заказ отдельно).
     */
    public double getTotalPrice() {
        if (order != null && order.getManualTotal() != null) {
            return order.getManualTotal();
        }
        double workPrice = (order != null) ? order.getWorkPrice() : 0d;
        return getPartsPrice() + workPrice;
    }

    /** Итого, посчитанное автоматически (работа + запчасти), без учёта ручного ввода. */
    public double getAutoTotalPrice() {
        double workPrice = (order != null) ? order.getWorkPrice() : 0d;
        return getPartsPrice() + workPrice;
    }

    /** Себестоимость запчастей (закупочные цены × количество) */
    public double getPartsCost() {
        if (items == null || items.isEmpty()) return 0d;
        double cost = 0d;
        for (OrderItem item : items) cost += item.getBuyCostTotal();
        return cost;
    }

    /** Прибыль = выручка (работа + продажа запчастей) − себестоимость запчастей */
    public double getProfit() {
        return getTotalPrice() - getPartsCost();
    }

    public List<OrderItem> getItemsSafe() {
        return items != null ? items : Collections.emptyList();
    }
}
