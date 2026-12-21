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

    /**
     * Сохраняет все профили бизнеса (встроенные и пользовательские {@code c_...}) в
     * {@code users/{uid}/businessProfiles}. Узел перезаписывается целиком, чтобы удалённые
     * локально кастомные профили не воскресали при последующей загрузке.
     */
    public void saveBusinessProfiles(@NonNull android.content.SharedPreferences prefs) {
        String uid = currentUid();
        if (uid == null) return;
        Map<String, String> stored = com.fixlist.profile.ProfileStore.getStoredProfiles(prefs);
        Map<String, Object> payload = new HashMap<>();
        for (Map.Entry<String, String> e : stored.entrySet()) {
            payload.put(e.getKey(), e.getValue());
        }
        rootRef.child(uid).child("businessProfiles").setValue(payload.isEmpty() ? null : payload);
    }

    /** Загружает все профили бизнеса (встроенные и {@code c_...}) из облака в локальные SharedPreferences. */
    public void loadBusinessProfiles(@NonNull android.content.SharedPreferences prefs, @NonNull Runnable onComplete) {
        String uid = currentUid();
        if (uid == null) { onComplete.run(); return; }

        rootRef.child(uid).child("businessProfiles")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        for (DataSnapshot child : snapshot.getChildren()) {
                            String profileId = child.getKey();
                            if (profileId == null || !com.fixlist.profile.BusinessTypes.isValidId(profileId)) continue;
                            String json = child.getValue(String.class);
                            if (json != null && !json.trim().isEmpty()) {
                                com.fixlist.profile.ProfileStore.putStoredProfile(prefs, profileId, json);
                            }
                        }
                        onComplete.run();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        onComplete.run();
                    }
                });
    }

    /**
     * Сохраняет солёный PBKDF2-хэш и соль PIN владельца в {@code users/{uid}/access/ownerPin}
     * (открытый PIN никогда не передаётся). Если PIN сброшен локально, узел в облаке очищается.
     */
    public void saveOwnerPinHash(@NonNull android.content.SharedPreferences prefs) {
        String uid = currentUid();
        if (uid == null) return;
        DatabaseReference pinRef = rootRef.child(uid).child("access").child("ownerPin");
        String hash = com.fixlist.access.OwnerPinStore.getHash(prefs);
        String salt = com.fixlist.access.OwnerPinStore.getSalt(prefs);
        if (hash == null || hash.isEmpty() || salt == null || salt.isEmpty()) {
            pinRef.removeValue();
            return;
        }
        Map<String, Object> pinData = new HashMap<>();
        pinData.put("hash", hash);
        pinData.put("salt", salt);
        pinRef.setValue(pinData);
    }

    /**
     * Загружает солёный PBKDF2-хэш и соль PIN владельца из {@code users/{uid}/access/ownerPin}
     * и восстанавливает их в локальных настройках через {@link com.fixlist.access.OwnerPinStore#restoreHash}.
     */
    public void loadOwnerPinHash(@NonNull android.content.SharedPreferences prefs, @NonNull Runnable onComplete) {
        String uid = currentUid();
        if (uid == null) { onComplete.run(); return; }

        rootRef.child(uid).child("access").child("ownerPin")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (snapshot.exists()) {
                            String hash = snapshot.child("hash").getValue(String.class);
                            String salt = snapshot.child("salt").getValue(String.class);
                            com.fixlist.access.OwnerPinStore.restoreHash(prefs, hash, salt);
                        }
                        onComplete.run();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        onComplete.run();
                    }
                });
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
