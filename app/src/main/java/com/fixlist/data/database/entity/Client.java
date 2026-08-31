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

    public Client() {
        this.createdAt = System.currentTimeMillis();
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

    /**
     * Получить количество заказов клиента (будет заполняться через Query).
     */
    public int getOrderCount() {
        return 0; // Заполняется через @Relation
    }
}