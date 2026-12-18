package com.fixlist.access;

import com.fixlist.data.database.entity.Employee;

/** Работа с PIN сотрудника: хэш и соль лежат в самом сотруднике, открытый PIN не сохраняется. */
public final class EmployeePins {

    private EmployeePins() {}

    public static boolean hasPin(Employee e) {
        return e.getPinHash() != null && !e.getPinHash().isEmpty()
                && e.getPinSalt() != null && !e.getPinSalt().isEmpty();
    }

    /** Задаёт новый PIN. Возвращает false, если PIN не подходит по формату. */
    public static boolean setPin(Employee e, String pin) {
        if (!PinHasher.isValidPin(pin)) return false;
        String salt = PinHasher.newSalt();
        e.setPinSalt(salt);
        e.setPinHash(PinHasher.hash(pin, salt));
        return true;
    }

    public static boolean verify(Employee e, String pin) {
        return hasPin(e) && PinHasher.verify(pin, e.getPinHash(), e.getPinSalt());
    }

    public static void clear(Employee e) {
        e.setPinHash(null);
        e.setPinSalt(null);
    }
}
