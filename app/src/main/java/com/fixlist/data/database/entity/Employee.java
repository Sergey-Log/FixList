package com.fixlist.data.database.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Сотрудник (для распределения выплат по заказам: кто принял / кто выполнил).
 */
@Entity(tableName = "employees")
public class Employee {

    public static final String ROLE_MANAGER = "manager";
    public static final String ROLE_EMPLOYEE = "employee";

    @PrimaryKey(autoGenerate = true)
    private int id;

    private String name;
    private String role = ROLE_EMPLOYEE;

    public Employee() {}

    public Employee(String name) {
        this.name = name;
    }

    public Employee(String name, String role) {
        this.name = name;
        this.role = role;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getRole() { return role != null ? role : ROLE_EMPLOYEE; }
    public void setRole(String role) { this.role = role; }

    public boolean isManager() { return ROLE_MANAGER.equals(role); }
}
