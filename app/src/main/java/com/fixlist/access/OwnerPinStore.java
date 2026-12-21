package com.fixlist.access;

import android.content.SharedPreferences;

/** PIN владельца: хэш и соль в настройках приложения (в таблицу сотрудников владелец не входит). */
public final class OwnerPinStore {

    private static final String KEY_HASH = "owner_pin_hash";
    private static final String KEY_SALT = "owner_pin_salt";

    private OwnerPinStore() {}

    public static boolean hasPin(SharedPreferences prefs) {
        String hash = getHash(prefs);
        String salt = getSalt(prefs);
        return hash != null && !hash.isEmpty() && salt != null && !salt.isEmpty();
    }

    /** Возвращает сохранённый PBKDF2-хэш PIN владельца (Base64) или null, если PIN не задан. */
    public static String getHash(SharedPreferences prefs) {
        try {
            return prefs.getString(KEY_HASH, null);
        } catch (ClassCastException e) {
            return null;
        }
    }

    /** Возвращает сохранённую соль PIN владельца (Base64) или null, если PIN не задан. */
    public static String getSalt(SharedPreferences prefs) {
        try {
            return prefs.getString(KEY_SALT, null);
        } catch (ClassCastException e) {
            return null;
        }
    }

    /**
     * Восстанавливает готовые солёный PBKDF2-хэш и соль (например, после загрузки из аккаунта бизнеса).
     * Если хэш или соль пусты, ничего не меняет и возвращает false.
     */
    public static boolean restoreHash(SharedPreferences prefs, String hash, String salt) {
        if (hash == null || hash.trim().isEmpty() || salt == null || salt.trim().isEmpty()) {
            return false;
        }
        prefs.edit()
                .putString(KEY_HASH, hash.trim())
                .putString(KEY_SALT, salt.trim())
                .apply();
        return true;
    }

    /** Задаёт PIN. Возвращает false, если PIN не подходит по формату (тогда ничего не меняется). */
    public static boolean setPin(SharedPreferences prefs, String pin) {
        if (!PinHasher.isValidPin(pin)) return false;
        String salt = PinHasher.newSalt();
        prefs.edit().putString(KEY_SALT, salt).putString(KEY_HASH, PinHasher.hash(pin, salt)).apply();
        return true;
    }

    public static boolean verify(SharedPreferences prefs, String pin) {
        return PinHasher.verify(pin, getHash(prefs), getSalt(prefs));
    }

    public static void clear(SharedPreferences prefs) {
        prefs.edit().remove(KEY_HASH).remove(KEY_SALT).apply();
    }
}
