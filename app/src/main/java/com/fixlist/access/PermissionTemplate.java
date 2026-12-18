package com.fixlist.access;

/**
 * Быстрые наборы прав при выдаче доступа: один нажатием вместо одиннадцати галочек.
 * Это не жёсткие роли: после применения набора права можно менять по одному.
 */
public enum PermissionTemplate {
    /** Мастер-приёмщик: оформляет заказы, ведёт клиентов, видит склад. */
    RECEIVER(Permission.ORDERS_VIEW, Permission.ORDERS_CREATE, Permission.ORDERS_EDIT,
            Permission.CLIENTS_VIEW, Permission.CLIENTS_EDIT, Permission.STOCK_VIEW),
    /** Мастер-исполнитель: видит заказы, ведёт статус, видит склад. */
    EXECUTOR(Permission.ORDERS_VIEW, Permission.ORDERS_EDIT, Permission.STOCK_VIEW),
    /** Менеджер: склад и закупки, заказы только для просмотра. */
    MANAGER(Permission.ORDERS_VIEW, Permission.STOCK_VIEW, Permission.STOCK_EDIT),
    /** Директор: все права из перечня (управление сотрудниками остаётся только у владельца). */
    DIRECTOR(Permission.values());

    private final int mask;

    PermissionTemplate(Permission... permissions) {
        int m = 0;
        for (Permission p : permissions) m |= p.mask();
        this.mask = Permission.normalize(m);
    }

    public int mask() { return mask; }

    /** Права сотрудника, которому доступ только что выдан: просмотр, создание и правка заказов, клиенты. */
    public static int defaultForNewAccess() {
        return Permission.normalize(Permission.ORDERS_VIEW.mask() | Permission.ORDERS_CREATE.mask()
                | Permission.ORDERS_EDIT.mask() | Permission.CLIENTS_VIEW.mask());
    }
}
