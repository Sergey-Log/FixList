package com.fixlist.utils;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.fixlist.BuildConfig;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

/**
 * Проверка наличия новой версии приложения.
 *
 * Информация о последней версии хранится в Firebase Realtime Database, в узле
 * "app_meta" (никакого нового бэкенда подключать не нужно — та же база, что уже
 * используется для синхронизации данных). Формат узла:
 *
 *   app_meta/
 *     latest_version_code   (число — сравнивается с BuildConfig.VERSION_CODE)
 *     latest_version_name   (строка — просто для показа пользователю, напр. "1.2.0")
 *     update_url             (строка — ссылка, которая откроется в браузере)
 *     changelog               (строка, необязательно — короткое "что нового")
 *
 * Обновлять эти четыре поля нужно вручную через Firebase Console при выпуске
 * новой версии — то же место, где вручную ставится блокировка аккаунта.
 *
 * Проверка выполняется не чаще раза в сутки (если force = false), чтобы не
 * дёргать базу при каждом запуске приложения — время последней проверки
 * хранится локально в SharedPreferences.
 */
public class UpdateChecker {

    private static final String PREFS = "fixlist_settings";
    private static final String KEY_LAST_CHECK = "last_update_check_time";
    private static final long CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000; // раз в сутки

    public interface UpdateListener {
        void onUpdateAvailable(@NonNull String versionName, @NonNull String updateUrl, @Nullable String changelog);
    }

    public static void checkForUpdate(@NonNull Context context, boolean force, @NonNull UpdateListener listener) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long lastCheck = prefs.getLong(KEY_LAST_CHECK, 0);
        long now = System.currentTimeMillis();
        if (!force && (now - lastCheck) < CHECK_INTERVAL_MS) {
            return;
        }

        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("app_meta");
        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                // Отмечаем момент проверки независимо от результата — раз в сутки
                // не долбим базу, даже если она была недоступна/пустая.
                prefs.edit().putLong(KEY_LAST_CHECK, now).apply();

                if (!snapshot.exists()) return;

                Long latestCode = snapshot.child("latest_version_code").getValue(Long.class);
                String versionName = snapshot.child("latest_version_name").getValue(String.class);
                String updateUrl = snapshot.child("update_url").getValue(String.class);
                String changelog = snapshot.child("changelog").getValue(String.class);

                if (latestCode == null || updateUrl == null || updateUrl.trim().isEmpty()) return;

                if (latestCode > BuildConfig.VERSION_CODE) {
                    listener.onUpdateAvailable(
                            versionName != null ? versionName : "",
                            updateUrl,
                            changelog);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // Тихо игнорируем: нет сети/базы — не мешаем пользователю всплывающими ошибками.
            }
        });
    }
}
