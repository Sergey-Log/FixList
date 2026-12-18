package com.fixlist.access;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Хэширование PIN. Открытый PIN нигде не хранится: сохраняются случайная соль и результат PBKDF2.
 * <p>
 * Алгоритм PBKDF2WithHmacSHA1: на minSdk 24 вариант с SHA-256 недоступен (он появился в API 26).
 * Соль у каждого PIN своя, число итераций записано в самом хэше, поэтому его можно увеличить позже.
 * <p>
 * Честное ограничение: PIN из 4–6 цифр имеет от 10 тысяч до миллиона вариантов. Тот, кто получил файл
 * базы данных, подберёт его за секунды или минуты. Это защита от случайного доступа к интерфейсу,
 * а не от целенаправленного взлома.
 */
public final class PinHasher {

    public static final int MIN_LENGTH = 4;
    public static final int MAX_LENGTH = 6;

    private static final String ALGORITHM = "PBKDF2WithHmacSHA1";
    private static final String PREFIX = "pbkdf2";
    private static final int ITERATIONS = 20000;
    private static final int KEY_BITS = 256;
    private static final int SALT_BYTES = 16;

    private PinHasher() {}

    /** PIN: только цифры, от 4 до 6 знаков. */
    public static boolean isValidPin(String pin) {
        if (pin == null) return false;
        int n = pin.length();
        if (n < MIN_LENGTH || n > MAX_LENGTH) return false;
        for (int i = 0; i < n; i++) {
            char c = pin.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    /** Новая случайная соль в виде hex-строки. */
    public static String newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        return toHex(salt);
    }

    /** Хэш в виде «pbkdf2$итерации$hex». */
    public static String hash(String pin, String saltHex) {
        return PREFIX + "$" + ITERATIONS + "$" + toHex(derive(pin, fromHex(saltHex), ITERATIONS));
    }

    /** Проверяет PIN по сохранённым хэшу и соли. Любая некорректность данных даёт false, а не исключение. */
    public static boolean verify(String pin, String storedHash, String saltHex) {
        if (pin == null || storedHash == null || saltHex == null) return false;
        String[] parts = storedHash.split("\\$");
        if (parts.length != 3 || !PREFIX.equals(parts[0])) return false;
        try {
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 1) return false;
            byte[] expected = fromHex(parts[2]);
            byte[] actual = derive(pin, fromHex(saltHex), iterations);
            return MessageDigest.isEqual(expected, actual);   // сравнение за постоянное время
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static byte[] derive(String pin, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BITS);
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2 is not available", e);
        }
    }

    // hex без java.util.Base64 (он появился только в API 26)
    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static byte[] fromHex(String hex) {
        if (hex.length() % 2 != 0) throw new IllegalArgumentException("odd hex length");
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(hex.charAt(2 * i), 16);
            int lo = Character.digit(hex.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("bad hex");
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }
}
