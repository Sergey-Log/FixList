package com.fixlist.data.database.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Сущность «Позиция заказа»: связь заказа с запчастью.
 */
@Entity(tableName = "order_items")
public class OrderItem {

    @PrimaryKey(autoGenerate = true)
    private int id;

    private int orderId;
    private int partId;
    private String partName;
    private int quantity;
    private double price;     // цена продажи за единицу
    private double buyCost;   // цена закупки за единицу (для расчёта прибыли)

    /**
     * true, если при добавлении позиции остаток на складе уже был списан.
     * У позиций, созданных до автосписания, false: при удалении такой позиции
     * на склад ничего не возвращается.
     */
    private boolean stockDeducted;

    public OrderItem() {
    }

    public OrderItem(int orderId, int partId, String partName, int quantity, double price) {
        this.orderId = orderId;
        this.partId = partId;
        this.partName = partName;
        this.quantity = quantity;
        this.price = price;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public int getOrderId() {
        return orderId;
    }

    public void setOrderId(int orderId) {
        this.orderId = orderId;
    }

    public int getPartId() {
        return partId;
    }

    public void setPartId(int partId) {
        this.partId = partId;
    }

    public String getPartName() {
        return partName;
    }

    public void setPartName(String partName) {
        this.partName = partName;
    }

    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public double getPrice() {
        return price;
    }

    public void setPrice(double price) {
        this.price = price;
    }

    public double getBuyCost() { return buyCost; }
    public void setBuyCost(double buyCost) { this.buyCost = buyCost; }

    public boolean isStockDeducted() { return stockDeducted; }
    public void setStockDeducted(boolean stockDeducted) { this.stockDeducted = stockDeducted; }

    /** Сумма по строке. */
    public double getTotal() {
        return price * quantity;
    }

    /** Себестоимость по строке (закупка × количество). */
    public double getBuyCostTotal() {
        return buyCost * quantity;
    }
}
