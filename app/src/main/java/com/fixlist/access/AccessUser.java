package com.fixlist.access;

/**
 * Пользователь, работающий с приложением сейчас: владелец или сотрудник с выданным доступом.
 * Идентификатор 0 принадлежит владельцу: у сотрудников идентификаторы в таблице начинаются с 1.
 */
public final class AccessUser {

    public static final int OWNER_ID = 0;

    public final int id;
    /** Имя для подписи и журнала; у владельца может быть null, пока приложение не подставило название. */
    public final String name;
    public final boolean owner;
    public final int mask;

    private AccessUser(int id, String name, boolean owner, int mask) {
        this.id = id;
        this.name = name;
        this.owner = owner;
        this.mask = mask;
    }

    public static AccessUser owner(String name) {
        return new AccessUser(OWNER_ID, name, true, Permission.all());
    }

    public static AccessUser employee(int id, String name, int mask) {
        return new AccessUser(id, name, false, Permission.normalize(mask));
    }

    /** У владельца есть всё, у сотрудника только выданное. */
    public boolean can(Permission p) {
        return owner || Permission.has(mask, p);
    }

    /** Управление сотрудниками, правами и PIN: только владелец, это право не выдаётся. */
    public boolean canManageAccess() {
        return owner;
    }
}
