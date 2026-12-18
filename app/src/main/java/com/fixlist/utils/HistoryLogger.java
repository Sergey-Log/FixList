package com.fixlist.utils;

import android.content.Context;

import com.fixlist.access.AccessManager;
import com.fixlist.access.AccessUser;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.HistoryLog;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Утилита для записи событий в историю изменений (добавление/редактирование/
 * удаление запчастей и клиентов). Запись выполняется в фоновом потоке.
 */
public class HistoryLogger {

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    private HistoryLogger() {}

    private static void log(Context ctx, String category, String action, String description) {
        Context appCtx = ctx.getApplicationContext();
        // Автор определяется в момент действия, а не в фоновом потоке: к тому времени пользователь мог смениться.
        final AccessUser author = AccessManager.current();
        EXEC.execute(() -> {
            HistoryLog entry = new HistoryLog(category, action, description);
            entry.setAuthorId(author.id);
            entry.setAuthorName(author.name);
            AppDatabase.getInstance(appCtx).historyLogDao().insert(entry);
        });
    }

    public static void logPartAdded(Context ctx, String partName) {
        log(ctx, HistoryLog.CATEGORY_PART, HistoryLog.ACTION_ADD, partName);
    }

    public static void logPartEdited(Context ctx, String partName) {
        log(ctx, HistoryLog.CATEGORY_PART, HistoryLog.ACTION_EDIT, partName);
    }

    public static void logPartDeleted(Context ctx, String partName) {
        log(ctx, HistoryLog.CATEGORY_PART, HistoryLog.ACTION_DELETE, partName);
    }

    public static void logClientAdded(Context ctx, String clientName) {
        log(ctx, HistoryLog.CATEGORY_CLIENT, HistoryLog.ACTION_ADD, clientName);
    }

    public static void logClientEdited(Context ctx, String clientName) {
        log(ctx, HistoryLog.CATEGORY_CLIENT, HistoryLog.ACTION_EDIT, clientName);
    }

    public static void logClientDeleted(Context ctx, String clientName) {
        log(ctx, HistoryLog.CATEGORY_CLIENT, HistoryLog.ACTION_DELETE, clientName);
    }

    public static void logCashAdded(Context ctx, String description) {
        log(ctx, HistoryLog.CATEGORY_CASH, HistoryLog.ACTION_ADD, description);
    }

    public static void logCashDeleted(Context ctx, String description) {
        log(ctx, HistoryLog.CATEGORY_CASH, HistoryLog.ACTION_DELETE, description);
    }

    /** Пункт 5/10: фиксирует смену статуса заказа с точным временем. */
    public static void logOrderStatusChanged(Context ctx, String orderLabel, String oldStatus, String newStatus) {
        log(ctx, HistoryLog.CATEGORY_ORDER, HistoryLog.ACTION_STATUS_CHANGE,
                orderLabel + ": " + oldStatus + " \u2192 " + newStatus);
    }
}
