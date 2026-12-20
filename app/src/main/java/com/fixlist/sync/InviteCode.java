package com.fixlist.sync;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.security.SecureRandom;

/**
 * Генерация, нормализация и проверка одноразовых кодов приглашения сотрудника в организацию.
 * Алфавит без визуально похожих символов (0/O, 1/I/L), длина 8 символов (формат показа XXXX-XXXX).
 */
public final class InviteCode {

    public static final int CODE_LENGTH = 8;
    public static final long DEFAULT_TTL_MS = 7L * 24L * 60L * 60L * 1000L; // 7 дней
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private InviteCode() {}

    /** Генерирует новый случайный 8-символьный код (без дефисов, для ключа в Firebase). */
    @NonNull
    public static String generate() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    /** Приводит пользовательский ввод к каноническому виду (убирает пробелы/дефисы, верхний регистр). */
    @NonNull
    public static String normalize(@Nullable String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        String upper = raw.toUpperCase(java.util.Locale.US);
        for (int i = 0; i < upper.length(); i++) {
            char c = upper.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Проверяет, что нормализованный код состоит из 8 допустимых символов. */
    public static boolean isValid(@Nullable String raw) {
        String code = normalize(raw);
        if (code.length() != CODE_LENGTH) return false;
        for (int i = 0; i < code.length(); i++) {
            if (ALPHABET.indexOf(code.charAt(i)) < 0) return false;
        }
        return true;
    }

    /** Форматирует код для удобного чтения и диктовки: {@code ABCD-EFGH}. */
    @NonNull
    public static String formatForDisplay(@Nullable String raw) {
        String code = normalize(raw);
        if (code.length() != CODE_LENGTH) return code;
        return code.substring(0, 4) + "-" + code.substring(4);
    }

    /** Истёк ли срок действия приглашения. */
    public static boolean isExpired(long expiresAt, long nowMs) {
        return expiresAt <= 0 || nowMs > expiresAt;
    }
}
