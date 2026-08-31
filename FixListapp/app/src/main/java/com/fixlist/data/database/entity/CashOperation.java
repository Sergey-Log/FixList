package com.fixlist.data.database.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Ручная операция с кассой — изъятие денег (владельцем, на зарплату и т.д.).
 * Приход в кассу считается автоматически из оплаченных заказов и здесь не хранится.
 */
@Entity(tableName = "cash_operations")
public class CashOperation {

    @PrimaryKey(autoGenerate = true)
    private int id;

    private double amount;      // сумма изъятия
    private String description; // на что/кому
    private long timestamp;

    public CashOperation() {
        this.timestamp = System.currentTimeMillis();
    }

    public CashOperation(double amount, String description) {
        this();
        this.amount = amount;
        this.description = description;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
}
