package com.fixlist.access;

/**
 * Текущий пользователь приложения. Живёт столько же, сколько процесс: после закрытия приложения
 * при следующем запуске вход нужен снова (PIN спрашивается при запуске). Таймера бездействия нет.
 * Поворот экрана и пересоздание экранов вход не сбрасывают.
 */
public final class AccessManager {

    private static volatile AccessUser current = AccessUser.owner(null);
    private static volatile boolean loggedIn;

    private AccessManager() {}

    public static AccessUser current() { return current; }

    /** Был ли в этом запуске выбран пользователь (либо вход не требовался и выбран владелец). */
    public static boolean isLoggedIn() { return loggedIn; }

    public static void setCurrent(AccessUser user) {
        current = user;
        loggedIn = true;
    }

    public static boolean can(Permission p) { return current.can(p); }

    public static boolean isOwner() { return current.owner; }

    /** Сбрасывает состояние: нужно тестам и выходу из учётной записи. */
    public static void reset() {
        current = AccessUser.owner(null);
        loggedIn = false;
    }
}
