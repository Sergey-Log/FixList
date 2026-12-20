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
    private String photoPaths;  // Все фото заказа через разделитель PHOTO_SEPARATOR, может быть null
    private Integer receivedByEmployeeId;   // Кто принял заказ (может быть null)
    private Integer completedByEmployeeId;  // Кто выполнил заказ (может быть null)
    private long createdAt;
    private long updatedAt;
    private Double manualTotal;        // Итог, введённый вручную (null = считать автоматически)
    private boolean notified;          // Клиент оповещён о готовности заказа
    private long statusChangedAt;      // Время последней смены статуса заказа
    private Double receivedPayoutOverride;   // Ручная корректировка начисления принявшему (null = авторасчёт)
    private Double completedPayoutOverride;  // Ручная корректировка начисления исполнителю (null = авторасчёт)
    private Long dueAt;                // Ожидаемая дата/время выдачи (null = не задано)
    private String customFields;       // Значения полей карточки заказа (JSON {"ключ":"значение"}); null у старых заказов
    private String uuid = java.util.UUID.randomUUID().toString(); // Глобальный UUID заказа для синхронизации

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
        this.photoPaths = source.photoPaths;
        this.receivedByEmployeeId = source.receivedByEmployeeId;
        this.completedByEmployeeId = source.completedByEmployeeId;
        this.createdAt = source.createdAt;
        this.updatedAt = source.updatedAt;
        this.manualTotal = source.manualTotal;
        this.notified = source.notified;
        this.statusChangedAt = source.statusChangedAt;
        this.receivedPayoutOverride = source.receivedPayoutOverride;
        this.completedPayoutOverride = source.completedPayoutOverride;
        this.dueAt = source.dueAt;
        this.customFields = source.customFields;
        this.uuid = source.uuid;
    }

    public Order(String clientName, String clientPhone, String deviceInfo, String problem) {
        this.clientName = clientName;
        this.clientPhone = clientPhone;
        this.deviceInfo = deviceInfo;
        this.problem = problem;
        this.status = 0;
        this.workPrice = 0.0;
        this.createdAt = System.currentTimeMillis();
        this.updatedAt = this.createdAt;
        this.statusChangedAt = this.createdAt;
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
        boolean changed = this.status != status;
        this.status = status;
        this.updatedAt = System.currentTimeMillis();
        if (changed) {
            this.statusChangedAt = this.updatedAt;
        }
    }

    public long getStatusChangedAt() { return statusChangedAt; }
    public void setStatusChangedAt(long statusChangedAt) { this.statusChangedAt = statusChangedAt; }

    /** Итог, введённый вручную; null означает — считать автоматически (работа + запчасти). */
    public Double getManualTotal() { return manualTotal; }
    public void setManualTotal(Double manualTotal) { this.manualTotal = manualTotal; }

    public boolean isNotified() { return notified; }
    public void setNotified(boolean notified) { this.notified = notified; }

    public Double getReceivedPayoutOverride() { return receivedPayoutOverride; }
    public void setReceivedPayoutOverride(Double receivedPayoutOverride) { this.receivedPayoutOverride = receivedPayoutOverride; }

    public Double getCompletedPayoutOverride() { return completedPayoutOverride; }
    public void setCompletedPayoutOverride(Double completedPayoutOverride) { this.completedPayoutOverride = completedPayoutOverride; }

    /** Ожидаемая дата/время выдачи заказа; null — не задано. */
    public Long getDueAt() { return dueAt; }
    public void setDueAt(Long dueAt) { this.dueAt = dueAt; }

    /** Просрочен ли заказ: дедлайн задан, уже прошёл, а заказ ещё не готов/не выдан (статус 0-2). */
    public boolean isOverdue() {
        return dueAt != null && dueAt < System.currentTimeMillis() && status < 3;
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

    public static final String PHOTO_SEPARATOR = ";";

    /** Все фото заказа (сырое хранимое значение через разделитель). */
    public String getPhotoPaths() { return photoPaths; }
    public void setPhotoPaths(String photoPaths) { this.photoPaths = photoPaths; }

    /** Список всех фото заказа (без пустых элементов), в порядке добавления. */
    public java.util.List<String> getPhotoPathsList() {
        java.util.List<String> result = new java.util.ArrayList<>();
        if (photoPaths == null || photoPaths.trim().isEmpty()) return result;
        for (String p : photoPaths.split(PHOTO_SEPARATOR)) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) result.add(trimmed);
        }
        return result;
    }

    /** Задаёт список фото заказа целиком (перезаписывает текущий). */
    public void setPhotoPathsList(java.util.List<String> paths) {
        if (paths == null || paths.isEmpty()) {
            this.photoPaths = null;
            return;
        }
        this.photoPaths = String.join(PHOTO_SEPARATOR, paths);
    }

    public Integer getReceivedByEmployeeId() { return receivedByEmployeeId; }
    public void setReceivedByEmployeeId(Integer receivedByEmployeeId) { this.receivedByEmployeeId = receivedByEmployeeId; }

    public Integer getCompletedByEmployeeId() { return completedByEmployeeId; }
    public void setCompletedByEmployeeId(Integer completedByEmployeeId) { this.completedByEmployeeId = completedByEmployeeId; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public String getCustomFields() { return customFields; }
    public void setCustomFields(String customFields) { this.customFields = customFields; }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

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
