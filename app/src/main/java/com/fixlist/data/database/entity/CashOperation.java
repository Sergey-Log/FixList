package com.fixlist.data.database.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Ручная операция с кассой — изъятие денег (владельцем, на зарплату и т.д.)
 * либо внесение средств (пополнение кассы наличными).
 * Приход в кассу от оплаченных заказов считается автоматически и здесь не хранится.
 */
@Entity(tableName = "cash_operations")
public class CashOperation {

    public static final int TYPE_WITHDRAWAL = 0; // изъятие
    public static final int TYPE_DEPOSIT = 1;    // внесение

    @PrimaryKey(autoGenerate = true)
    private int id;

    private double amount;      // сумма операции (всегда положительная)
    private String description; // на что/кому либо источник внесения
    private long timestamp;
    private int type = TYPE_WITHDRAWAL; // TYPE_WITHDRAWAL или TYPE_DEPOSIT
    private String uuid = java.util.UUID.randomUUID().toString();
    private long updatedAt = System.currentTimeMillis();

    public CashOperation() {
        this.timestamp = System.currentTimeMillis();
        this.updatedAt = this.timestamp;
    }

    public CashOperation(double amount, String description) {
        this();
        this.amount = amount;
        this.description = description;
    }

    public CashOperation(double amount, String description, int type) {
        this(amount, description);
        this.type = type;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public int getType() { return type; }
    public void setType(int type) { this.type = type; }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public boolean isDeposit() { return type == TYPE_DEPOSIT; }

    /** Знаковая сумма: положительная для внесения, отрицательная для изъятия — для расчёта баланса. */
    public double getSignedAmount() {
        return isDeposit() ? amount : -amount;
    }
}
