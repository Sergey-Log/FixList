package com.fixlist.data.database.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Сущность: Клиент.
 */
@Entity(tableName = "clients")
public class Client {

    @PrimaryKey(autoGenerate = true)
    private int id;

    private String name;
    private String phone;
    private String email;
    private String address;
    private String notes;
    private long createdAt;
    /** Дополнительные номера телефонов клиента, через разделитель {@link #PHONE_SEPARATOR}. */
    private String extraPhones;
    /** Согласие клиента на обработку персональных данных получено (152-ФЗ). Необязательное поле. */
    private boolean consentObtained;
    /** Момент отметки согласия; null, если согласие не отмечено. */
    private Long consentDate;
    /** Глобальный UUID записи для синхронизации между устройствами. */
    private String uuid = java.util.UUID.randomUUID().toString();
    /** Время последнего изменения записи (мс). */
    private long updatedAt = System.currentTimeMillis();

    public static final String PHONE_SEPARATOR = ";";

    public Client() {
        this.createdAt = System.currentTimeMillis();
        this.updatedAt = this.createdAt;
    }

    public Client(String name, String phone) {
        this();
        this.name = name;
        this.phone = phone;
    }

    // Getters and Setters
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    /** Дополнительные номера телефонов клиента (сырое хранимое значение). */
    public String getExtraPhones() { return extraPhones; }
    public void setExtraPhones(String extraPhones) { this.extraPhones = extraPhones; }

    public boolean isConsentObtained() { return consentObtained; }
    public void setConsentObtained(boolean consentObtained) { this.consentObtained = consentObtained; }

    public Long getConsentDate() { return consentDate; }
    public void setConsentDate(Long consentDate) { this.consentDate = consentDate; }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    /** Список дополнительных номеров (без пустых элементов). */
    public java.util.List<String> getExtraPhonesList() {
        java.util.List<String> result = new java.util.ArrayList<>();
        if (extraPhones == null || extraPhones.trim().isEmpty()) return result;
        for (String p : extraPhones.split(PHONE_SEPARATOR)) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) result.add(trimmed);
        }
        return result;
    }

    /** Задаёт дополнительные номера телефонов списком (перезаписывает текущие). */
    public void setExtraPhonesList(java.util.List<String> phones) {
        if (phones == null || phones.isEmpty()) {
            this.extraPhones = null;
            return;
        }
        this.extraPhones = String.join(PHONE_SEPARATOR, phones);
    }

    /** Все номера клиента (основной + дополнительные) — удобно для поиска/отображения. */
    public java.util.List<String> getAllPhones() {
        java.util.List<String> result = new java.util.ArrayList<>();
        if (phone != null && !phone.trim().isEmpty()) result.add(phone.trim());
        result.addAll(getExtraPhonesList());
        return result;
    }

    /**
     * Получить количество заказов клиента (будет заполняться через Query).
     */
    public int getOrderCount() {
        return 0; // Заполняется через @Relation
    }
}