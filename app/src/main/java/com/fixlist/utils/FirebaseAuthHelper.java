package com.fixlist.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/**
 * Обёртка над Firebase Authentication.
 * Инкапсулирует вход, регистрацию, выход и проверку текущего пользователя.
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
    public void login(@NonNull String email, @NonNull String password, @NonNull AuthCallback callback) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser user = result.getUser();
                    if (user != null) {
                        callback.onSuccess(user);
                    } else {
                        callback.onError("Не удалось получить данные пользователя");
                    }
                })
                .addOnFailureListener(e -> callback.onError(mapErrorToRussian(e.getMessage())));
    }

    /**
     * Регистрация нового пользователя по email и паролю.
     */
    public void register(@NonNull String email, @NonNull String password, @NonNull AuthCallback callback) {
        auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser user = result.getUser();
                    if (user != null) {
                        callback.onSuccess(user);
                    } else {
                        callback.onError("Не удалось создать пользователя");
                    }
                })
                .addOnFailureListener(e -> callback.onError(mapErrorToRussian(e.getMessage())));
    }

    public void signOut() {
        auth.signOut();
    }

    /**
     * Обновляет отображаемое имя (ник/название бизнеса) текущего пользователя.
     * Хранится в самом аккаунте Firebase — доступно на любом устройстве после входа.
     */
    public void updateDisplayName(@NonNull String displayName, @NonNull Runnable onComplete, @NonNull AuthCallback errorCallback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return;
        com.google.firebase.auth.UserProfileChangeRequest request =
                new com.google.firebase.auth.UserProfileChangeRequest.Builder()
                        .setDisplayName(displayName)
                        .build();
        user.updateProfile(request)
                .addOnSuccessListener(v -> onComplete.run())
                .addOnFailureListener(e -> errorCallback.onError(mapErrorToRussian(e.getMessage())));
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
     * Переводит типовые ошибки Firebase Auth на русский — для понятных Toast-сообщений.
     */
    private static String mapErrorToRussian(@Nullable String original) {
        if (original == null) return "Неизвестная ошибка";

        if (original.contains("badly formatted")) return "Некорректный формат email";
        if (original.contains("no user record")) return "Пользователь с таким email не найден";
        if (original.contains("password is invalid")) return "Неверный пароль";
        if (original.contains("already in use")) return "Этот email уже зарегистрирован";
        if (original.contains("at least 6 characters")) return "Пароль должен быть не менее 6 символов";
        if (original.contains("network error")) return "Нет подключения к интернету";
        if (original.contains("blocked all requests")) return "Слишком много попыток. Попробуйте позже";

        return "Ошибка: " + original;
    }
}
