package com.fixlist.access;

import android.content.SharedPreferences;

/**
 * Запоминает id последнего вошедшего локального профиля (владелец или сотрудник),
 * чтобы PIN не запрашивался при каждом холодном запуске приложения, а только при
 * первом входе, смене профиля или после явной блокировки («Заблокировать»).
 */
public final class SessionStore {

    public static final int NO_SESSION = -1;
    private static final String KEY_USER_ID = "access_session_user_id";

    private SessionStore() {}

    /** Сохранённый id пользователя (0 = владелец, >0 = сотрудник) или {@link #NO_SESSION}. */
    public static int getSavedUserId(SharedPreferences prefs) {
        if (prefs == null) return NO_SESSION;
        try {
            return prefs.getInt(KEY_USER_ID, NO_SESSION);
        } catch (ClassCastException e) {
            return NO_SESSION;
        }
    }

    /** Сохраняет текущего пользователя; при null сбрасывает сессию. */
    public static void save(SharedPreferences prefs, AccessUser user) {
        if (prefs == null) return;
        if (user == null) {
            clear(prefs);
            return;
        }
        prefs.edit().putInt(KEY_USER_ID, user.id).apply();
    }

    /** Сбрасывает сохранённую сессию: при следующем открытии потребуется ввод PIN. */
    public static void clear(SharedPreferences prefs) {
        if (prefs == null) return;
        prefs.edit().remove(KEY_USER_ID).apply();
    }
}
