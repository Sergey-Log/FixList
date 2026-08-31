package com.fixlist.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;
import java.util.Map;

/**
 * Синхронизация профиля пользователя (тип бизнеса, тема, язык)
 * с Firebase Realtime Database. Привязка идёт по uid из FirebaseAuth.
 *
 * Структура в БД: users/{uid}/settings/{businessType, themeMode, language}
 */
public class FirebaseProfileSync {

    public interface ProfileCallback {
        void onLoaded(@Nullable String businessType, int themeMode, int language);
        void onError(@NonNull String message);
    }

    private final DatabaseReference rootRef;

    public FirebaseProfileSync() {
        this.rootRef = FirebaseDatabase.getInstance().getReference("users");
    }

    @Nullable
    private String currentUid() {
        return FirebaseAuth.getInstance().getCurrentUser() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getUid()
                : null;
    }

    /**
     * Сохраняет профиль текущего пользователя в БД.
     * Ничего не делает если пользователь не авторизован — настройки тогда хранятся только локально.
     */
    public void saveProfile(@NonNull String businessType, int themeMode, int language) {
        String uid = currentUid();
        if (uid == null) return; // не залогинен — синхронизировать некого

        Map<String, Object> settings = new HashMap<>();
        settings.put("businessType", businessType);
        settings.put("themeMode", themeMode);
        settings.put("language", language);

        rootRef.child(uid).child("settings").setValue(settings);
    }

    /**
     * Загружает профиль текущего пользователя из БД (например, после входа на новом устройстве).
     */
    public void loadProfile(@NonNull ProfileCallback callback) {
        String uid = currentUid();
        if (uid == null) {
            callback.onError("Пользователь не авторизован");
            return;
        }

        rootRef.child(uid).child("settings").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!snapshot.exists()) {
                    callback.onLoaded(null, 2, 0); // профиля ещё нет — дефолтные значения
                    return;
                }
                String businessType = snapshot.child("businessType").getValue(String.class);
                Long themeModeLong = snapshot.child("themeMode").getValue(Long.class);
                Long languageLong = snapshot.child("language").getValue(Long.class);

                int themeMode = themeModeLong != null ? themeModeLong.intValue() : 2;
                int language = languageLong != null ? languageLong.intValue() : 0;

                callback.onLoaded(businessType, themeMode, language);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.onError(error.getMessage());
            }
        });
    }

    private static final String[] PAYOUT_PERCENT_KEYS = {
            "payout_owner_percent", "payout_receiver_percent", "payout_executor_percent"
    };
    private static final String[] PAYOUT_FIXED_MODE_KEYS = {
            "payout_owner_fixed_mode", "payout_receiver_fixed_mode", "payout_executor_fixed_mode"
    };
    private static final String[] PAYOUT_FIXED_AMOUNT_KEYS = {
            "payout_owner_fixed_amount", "payout_receiver_fixed_amount", "payout_executor_fixed_amount"
    };

    /** Сохраняет настройки выплат текущего пользователя в облако (users/{uid}/settings/payout). */
    public void savePayoutSettings(@NonNull android.content.SharedPreferences prefs) {
        String uid = currentUid();
        if (uid == null) return;

        Map<String, Object> payout = new HashMap<>();
        for (String key : PAYOUT_PERCENT_KEYS) payout.put(key, prefs.getInt(key, 0));
        for (String key : PAYOUT_FIXED_MODE_KEYS) payout.put(key, prefs.getBoolean(key, false));
        for (String key : PAYOUT_FIXED_AMOUNT_KEYS) payout.put(key, prefs.getFloat(key, 0f));

        rootRef.child(uid).child("settings").child("payout").setValue(payout);
    }

    /** Загружает настройки выплат из облака и записывает их в локальные SharedPreferences. */
    public void loadPayoutSettings(@NonNull android.content.SharedPreferences prefs, @NonNull Runnable onComplete) {
        String uid = currentUid();
        if (uid == null) { onComplete.run(); return; }

        rootRef.child(uid).child("settings").child("payout")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (snapshot.exists()) {
                            android.content.SharedPreferences.Editor editor = prefs.edit();
                            for (String key : PAYOUT_PERCENT_KEYS) {
                                Long v = snapshot.child(key).getValue(Long.class);
                                if (v != null) editor.putInt(key, v.intValue());
                            }
                            for (String key : PAYOUT_FIXED_MODE_KEYS) {
                                Boolean v = snapshot.child(key).getValue(Boolean.class);
                                if (v != null) editor.putBoolean(key, v);
                            }
                            for (String key : PAYOUT_FIXED_AMOUNT_KEYS) {
                                Double v = snapshot.child(key).getValue(Double.class);
                                if (v != null) editor.putFloat(key, v.floatValue());
                            }
                            editor.apply();
                        }
                        onComplete.run();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        onComplete.run();
                    }
                });
    }
}
