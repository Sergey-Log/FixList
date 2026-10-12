package com.fixlist.utils;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fixlist.R;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/**
 * Обёртка над Firebase Authentication.
 * Инкапсулирует вход, регистрацию, выход и проверку текущего пользователя.
 *
 * Context в конструктор не передаётся (по тому же принципу, что и в
 * FirebaseDataSync/FirebaseProfileSync): поле authHelper создаётся как
 * инициализатор поля Activity, то есть до attach() — на этом этапе
 * getApplicationContext() ещё упал бы с NPE. Поэтому Context передаётся
 * отдельным параметром в те методы, которым он реально нужен (для
 * локализации текста ошибок через getString()).
 */
public class FirebaseAuthHelper {

    public interface AuthCallback {
        void onSuccess(@NonNull FirebaseUser user);
        void onError(@NonNull String message);
    }

    private final FirebaseAuth auth;

    public FirebaseAuthHelper() {
        this.auth = FirebaseAuth.getInstance();
    }

    /** Текущий вошедший пользователь, либо null если никто не вошёл. */
    @Nullable
    public FirebaseUser getCurrentUser() {
        return auth.getCurrentUser();
    }

    public boolean isLoggedIn() {
        return auth.getCurrentUser() != null;
    }

    /**
     * Вход по email и паролю.
     */
    public void login(@NonNull Context ctx, @NonNull String email, @NonNull String password, @NonNull AuthCallback callback) {
        Context appCtx = ctx.getApplicationContext();
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser user = result.getUser();
                    if (user != null) {
                        callback.onSuccess(user);
                    } else {
                        callback.onError(appCtx.getString(R.string.auth_error_no_user_data));
                    }
                })
                .addOnFailureListener(e -> callback.onError(mapError(appCtx, e.getMessage())));
    }

    /**
     * Регистрация нового пользователя по email и паролю.
     */
    public void register(@NonNull Context ctx, @NonNull String email, @NonNull String password, @NonNull AuthCallback callback) {
        Context appCtx = ctx.getApplicationContext();
        auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser user = result.getUser();
                    if (user != null) {
                        callback.onSuccess(user);
                    } else {
                        callback.onError(appCtx.getString(R.string.auth_error_no_user_created));
                    }
                })
                .addOnFailureListener(e -> callback.onError(mapError(appCtx, e.getMessage())));
    }

    public void signOut() {
        auth.signOut();
    }

    /**
     * Обновляет отображаемое имя (ник/название бизнеса) текущего пользователя.
     * Хранится в самом аккаунте Firebase — доступно на любом устройстве после входа.
     */
    public void updateDisplayName(@NonNull Context ctx, @NonNull String displayName, @NonNull Runnable onComplete, @NonNull AuthCallback errorCallback) {
        Context appCtx = ctx.getApplicationContext();
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return;
        com.google.firebase.auth.UserProfileChangeRequest request =
                new com.google.firebase.auth.UserProfileChangeRequest.Builder()
                        .setDisplayName(displayName)
                        .build();
        user.updateProfile(request)
                .addOnSuccessListener(v -> onComplete.run())
                .addOnFailureListener(e -> errorCallback.onError(mapError(appCtx, e.getMessage())));
    }

    /**
     * Простая валидация email — формат через regex.
     */
    public static boolean isValidEmail(@NonNull String email) {
        return android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches();
    }

    /**
     * Минимальные требования к паролю Firebase — 6+ символов.
     */
    public static boolean isValidPassword(@NonNull String password) {
        if (password.length() < 6) return false;
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isLetter(c)) hasLetter = true;
            if (Character.isDigit(c)) hasDigit = true;
        }
        return hasLetter && hasDigit;
    }

    /**
     * Переводит типовые ошибки Firebase Auth в локализованное сообщение
     * (текст самой Firebase всегда приходит на английском независимо от языка
     * интерфейса, поэтому матчинг по подстроке ведётся по исходным английским
     * фразам, а результат берётся из строковых ресурсов — на языке интерфейса).
     */
    private static String mapError(@NonNull Context appCtx, @Nullable String original) {
        if (original == null) return appCtx.getString(R.string.auth_error_unknown);

        if (original.contains("badly formatted")) return appCtx.getString(R.string.auth_error_invalid_email_format);
        if (original.contains("no user record")) return appCtx.getString(R.string.auth_error_user_not_found);
        if (original.contains("password is invalid")) return appCtx.getString(R.string.auth_error_wrong_password);
        if (original.contains("already in use")) return appCtx.getString(R.string.auth_error_email_in_use);
        if (original.contains("at least 6 characters")) return appCtx.getString(R.string.auth_error_weak_password);
        if (original.contains("network error")) return appCtx.getString(R.string.auth_error_network);
        if (original.contains("blocked all requests")) return appCtx.getString(R.string.auth_error_too_many_requests);

        return appCtx.getString(R.string.auth_error, original);
    }
}
