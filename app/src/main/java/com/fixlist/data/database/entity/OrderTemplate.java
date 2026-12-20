package com.fixlist.data.database.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Пункт 1: шаблон заказа для часто повторяющихся услуг.
 * Позволяет одним нажатием подставить в новый заказ типовое устройство/тип,
 * описание проблемы и стоимость работы — дальше поля можно свободно менять.
 */
@Entity(tableName = "order_templates")
public class OrderTemplate {

    @PrimaryKey(autoGenerate = true)
    private int id;

    @NonNull
    private String name = "";          // Название шаблона, например "Замена стекла iPhone 12"
    private String deviceType = "";    // Устройство/тип — подставляется в поле "Устройство"
    private String description = "";   // Подставляется в поле "Описание проблемы"
    private double workPrice;          // Подставляется в поле "Сумма за работу"
    private String uuid = java.util.UUID.randomUUID().toString();
    private long updatedAt = System.currentTimeMillis();

    public OrderTemplate() {}

    public OrderTemplate(@NonNull String name, String deviceType, String description, double workPrice) {
        this.name = name;
        this.deviceType = deviceType;
        this.description = description;
        this.workPrice = workPrice;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    @NonNull
    public String getName() { return name; }
    public void setName(@NonNull String name) { this.name = name; }

    public String getDeviceType() { return deviceType; }
    public void setDeviceType(String deviceType) { this.deviceType = deviceType; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public double getWorkPrice() { return workPrice; }
    public void setWorkPrice(double workPrice) { this.workPrice = workPrice; }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
