package com.fixlist.access;

/**
 * Перечень прав, которые владелец выдаёт сотрудникам (как права администраторов группы в Telegram).
 * Каждое право это один бит маски, хранящейся в Employee.permissions.
 * Управление сотрудниками и правами в перечень не входит: оно есть только у владельца и не выдаётся.
 * <p>
 * Права ограничивают только интерфейс приложения. Данные в экспорте и отчётах они не защищают.
 */
public enum Permission {
    ORDERS_VIEW(0),
    ORDERS_CREATE(1),
    /** Правка и удаление заказов, смена статуса. */
    ORDERS_EDIT(2),
    PAYOUTS_VIEW(3),
    STOCK_VIEW(4),
    STOCK_EDIT(5),
    CASH_VIEW(6),
    CASH_EDIT(7),
    REPORTS(8),
    CLIENTS_VIEW(9),
    CLIENTS_EDIT(10);

    private final int bit;

    Permission(int bit) { this.bit = bit; }

    public int mask() { return 1 << bit; }

    /** Право, без которого это право не имеет смысла (создавать и править нельзя без просмотра), или null. */
    public Permission requires() {
        switch (this) {
            case ORDERS_CREATE:
            case ORDERS_EDIT:  return ORDERS_VIEW;
            case STOCK_EDIT:   return STOCK_VIEW;
            case CASH_EDIT:    return CASH_VIEW;
            case CLIENTS_EDIT: return CLIENTS_VIEW;
            default:           return null;
        }
    }

    /** Маска со всеми правами. */
    public static int all() {
        int mask = 0;
        for (Permission p : values()) mask |= p.mask();
        return mask;
    }

    public static boolean has(int mask, Permission p) {
        return (mask & p.mask()) != 0;
    }

    /** Убирает неизвестные биты и добавляет недостающие «просмотры» для выданных «правок». */
    public static int normalize(int mask) {
        int result = mask & all();
        for (Permission p : values()) {
            Permission need = p.requires();
            if (need != null && has(result, p)) result |= need.mask();
        }
        return result;
    }

    /** Выдаёт право вместе с тем, без чего оно не работает. */
    public static int grant(int mask, Permission p) {
        int result = mask | p.mask();
        Permission need = p.requires();
        if (need != null) result |= need.mask();
        return normalize(result);
    }

    /** Забирает право вместе с теми, которые без него не работают (забрали просмотр, ушла и правка). */
    public static int revoke(int mask, Permission p) {
        int result = mask & ~p.mask();
        for (Permission other : values()) {
            if (other.requires() == p) result &= ~other.mask();
        }
        return normalize(result);
    }
}
