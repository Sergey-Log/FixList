package com.fixlist.access;

import android.content.SharedPreferences;

/** PIN владельца: хэш и соль в настройках приложения (в таблицу сотрудников владелец не входит). */
public final class OwnerPinStore {

    private static final String KEY_HASH = "owner_pin_hash";
    private static final String KEY_SALT = "owner_pin_salt";

    private OwnerPinStore() {}

    public static boolean hasPin(SharedPreferences prefs) {
        try {
            String hash = prefs.getString(KEY_HASH, null);
            String salt = prefs.getString(KEY_SALT, null);
            return hash != null && !hash.isEmpty() && salt != null && !salt.isEmpty();
        } catch (ClassCastException e) {
            return false;
        }
    }

    /** Задаёт PIN. Возвращает false, если PIN не подходит по формату (тогда ничего не меняется). */
    public static boolean setPin(SharedPreferences prefs, String pin) {
        if (!PinHasher.isValidPin(pin)) return false;
        String salt = PinHasher.newSalt();
        prefs.edit().putString(KEY_SALT, salt).putString(KEY_HASH, PinHasher.hash(pin, salt)).apply();
        return true;
    }

    public static boolean verify(SharedPreferences prefs, String pin) {
        try {
            return PinHasher.verify(pin, prefs.getString(KEY_HASH, null), prefs.getString(KEY_SALT, null));
        } catch (ClassCastException e) {
            return false;
        }
    }

    public static void clear(SharedPreferences prefs) {
        prefs.edit().remove(KEY_HASH).remove(KEY_SALT).apply();
    }
}
