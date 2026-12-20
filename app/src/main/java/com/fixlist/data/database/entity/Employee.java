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

    /**
     * Битовая маска выданных прав (перечень прав и значения битов задаёт отдельный класс
     * на этапе «Права и PIN»). 0 = ничего не выдано. Владелец в эту таблицу не входит.
     */
    private int permissions;

    /** Может ли сотрудник входить в приложение под своим профилем (отдельная галочка). */
    private boolean appAccess;

    /**
     * PIN сотрудника хранится только в виде хэша (Base64) и случайной соли (Base64).
     * Открытый PIN нигде не сохраняется. null = PIN ещё не задан.
     * В JSON-бэкап и в облако эти два поля не попадают.
     */
    private String pinHash;
    private String pinSalt;

    /** Глобальный UUID сотрудника для синхронизации между устройствами. */
    private String uuid = java.util.UUID.randomUUID().toString();
    /** Время последнего изменения записи (мс). */
    private long updatedAt = System.currentTimeMillis();
    /** Firebase Auth UID сотрудника после присоединения к организации (null, если ещё не привязан). */
    private String firebaseUid;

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

    public int getPermissions() { return permissions; }
    public void setPermissions(int permissions) { this.permissions = permissions; }

    public boolean isAppAccess() { return appAccess; }
    public void setAppAccess(boolean appAccess) { this.appAccess = appAccess; }

    public String getPinHash() { return pinHash; }
    public void setPinHash(String pinHash) { this.pinHash = pinHash; }

    public String getPinSalt() { return pinSalt; }
    public void setPinSalt(String pinSalt) { this.pinSalt = pinSalt; }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    public String getFirebaseUid() { return firebaseUid; }
    public void setFirebaseUid(String firebaseUid) { this.firebaseUid = firebaseUid; }
}
