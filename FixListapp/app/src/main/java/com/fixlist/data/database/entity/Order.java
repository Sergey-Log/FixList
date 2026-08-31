package com.fixlist.data.database.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "orders")
public class Order {

    @PrimaryKey(autoGenerate = true)
    private int id;

    private String clientName;
    private String clientPhone;
    private String deviceInfo;
    private String problem;
    private int status;
    private int paymentStatus; // 0 = не оплачено, 1 = частично, 2 = оплачено
    private double workPrice;   // Стоимость работы (отдельно от запчастей)
    private String photoPath;   // Путь к прикреплённому фото (локальный файл), может быть null
    private Integer receivedByEmployeeId;   // Кто принял заказ (может быть null)
    private Integer completedByEmployeeId;  // Кто выполнил заказ (может быть null)
    private long createdAt;
    private long updatedAt;

    public Order() {}

    /** Конструктор-копия — создаёт независимый объект, не связанный с оригиналом. */
    public Order(Order source) {
        this.id = source.id;
        this.clientName = source.clientName;
        this.clientPhone = source.clientPhone;
        this.deviceInfo = source.deviceInfo;
        this.problem = source.problem;
        this.status = source.status;
        this.paymentStatus = source.paymentStatus;
        this.workPrice = source.workPrice;
        this.photoPath = source.photoPath;
        this.receivedByEmployeeId = source.receivedByEmployeeId;
        this.completedByEmployeeId = source.completedByEmployeeId;
        this.createdAt = source.createdAt;
        this.updatedAt = source.updatedAt;
    }

    public Order(String clientName, String clientPhone, String deviceInfo, String problem) {
        this.clientName = clientName;
        this.clientPhone = clientPhone;
        this.deviceInfo = deviceInfo;
        this.problem = problem;
        this.status = 0;
        this.workPrice = 0.0;
        this.createdAt = System.currentTimeMillis();
        this.updatedAt = System.currentTimeMillis();
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getClientName() { return clientName; }
    public void setClientName(String clientName) { this.clientName = clientName; }

    public String getClientPhone() { return clientPhone; }
    public void setClientPhone(String clientPhone) { this.clientPhone = clientPhone; }

    public String getDeviceInfo() { return deviceInfo; }
    public void setDeviceInfo(String deviceInfo) { this.deviceInfo = deviceInfo; }

    public String getProblem() { return problem; }
    public void setProblem(String problem) { this.problem = problem; }

    public int getStatus() { return status; }
    public void setStatus(int status) {
        this.status = status;
        this.updatedAt = System.currentTimeMillis();
    }

    public static final int PAYMENT_NOT_PAID = 0;
    public static final int PAYMENT_PARTIAL = 1;
    public static final int PAYMENT_PAID = 2;

    public int getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(int paymentStatus) { this.paymentStatus = paymentStatus; }

    public static String getPaymentStatusText(android.content.Context ctx, int paymentStatus) {
        switch (paymentStatus) {
            case PAYMENT_PARTIAL: return ctx.getString(com.fixlist.R.string.payment_status_partial);
            case PAYMENT_PAID: return ctx.getString(com.fixlist.R.string.payment_status_paid);
            default: return ctx.getString(com.fixlist.R.string.payment_status_not_paid);
        }
    }

    public double getWorkPrice() { return workPrice; }
    public void setWorkPrice(double workPrice) { this.workPrice = workPrice; }

    public String getPhotoPath() { return photoPath; }
    public void setPhotoPath(String photoPath) { this.photoPath = photoPath; }

    public Integer getReceivedByEmployeeId() { return receivedByEmployeeId; }
    public void setReceivedByEmployeeId(Integer receivedByEmployeeId) { this.receivedByEmployeeId = receivedByEmployeeId; }

    public Integer getCompletedByEmployeeId() { return completedByEmployeeId; }
    public void setCompletedByEmployeeId(Integer completedByEmployeeId) { this.completedByEmployeeId = completedByEmployeeId; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public String getStatusText() {
        // Используй getStatusText(context) для локализации
        switch (status) {
            case 0: return "Новый";
            case 1: return "В работе";
            case 2: return "Ожидание запчастей";
            case 3: return "Готов";
            case 4: return "Выдан";
            default: return "Неизвестно";
        }
    }

    public static String getStatusText(android.content.Context ctx, int status) {
        switch (status) {
            case 0: return ctx.getString(com.fixlist.R.string.status_new);
            case 1: return ctx.getString(com.fixlist.R.string.status_in_progress);
            case 2: return ctx.getString(com.fixlist.R.string.status_waiting_parts);
            case 3: return ctx.getString(com.fixlist.R.string.status_ready);
            case 4: return ctx.getString(com.fixlist.R.string.status_issued);
            default: return ctx.getString(com.fixlist.R.string.status_new);
        }
    }
}
