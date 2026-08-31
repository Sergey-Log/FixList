package com.fixlist.utils;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

/**
 * Проверка доступа к премиум-функциям: синхронизация с облаком, настройки выплат,
 * сотрудники, отчёты по периоду.
 *
 * Правила:
 * - Без аккаунта (не залогинен) — премиум-функции недоступны.
 * - С аккаунтом, но заблокированным вручную (флаг users/{uid}/account/blocked
 *   в Firebase Realtime Database, выставляется администратором вручную через
 *   консоль Firebase — из самого приложения этот флаг никогда не пишется) —
 *   тоже недоступны (мягкое ограничение: локальный учёт заказов/клиентов/склада
 *   продолжает работать как обычно).
 *
 * Статус блокировки кэшируется локально в SharedPreferences, чтобы работать
 * офлайн — обновляется тихо в фоне при запуске приложения и при синхронизации.
 */
public class PremiumAccessGate {

    private static final String PREFS = "fixlist_settings";
    private static final String KEY_BLOCKED_CACHE = "account_blocked_cached";

    private PremiumAccessGate() {}

    /** Есть ли вообще активный вход в аккаунт (без проверки блокировки). */
    public static boolean hasAccount() {
        return FirebaseAuth.getInstance().getCurrentUser() != null;
    }

    /** Текст сообщения, объясняющего, почему функция недоступна прямо сейчас. */
    public static int getUnavailableMessageRes() {
        return hasAccount() ? com.fixlist.R.string.premium_feature_unavailable
                : com.fixlist.R.string.premium_account_required;
    }

    /** Доступны ли сейчас премиум-функции (синхронизация/выплаты/сотрудники/отчёты). */
    public static boolean isPremiumAvailable(@NonNull Context context) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return false; // нет аккаунта — премиум недоступен

        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return !prefs.getBoolean(KEY_BLOCKED_CACHE, false);
    }

    /**
     * Тихо проверяет статус блокировки в Firebase и обновляет локальный кэш.
     * Вызывать при запуске приложения и перед/после синхронизации.
     * Ничего не делает, если нет аккаунта или нет сети (в этом случае остаётся
     * прежнее закэшированное значение).
     */
    public static void refreshBlockedStatus(@NonNull Context context) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("users")
                .child(user.getUid()).child("account").child("blocked");

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                boolean blocked = Boolean.TRUE.equals(snapshot.getValue(Boolean.class));
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().putBoolean(KEY_BLOCKED_CACHE, blocked).apply();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // Нет сети или отменено — оставляем прежнее закэшированное значение как есть
            }
        });
    }
}
