package com.fixlist.utils;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Копирует выбранное пользователем фото (Uri из галереи) в приватную папку
 * приложения files/order_photos/. Это нужно потому что Uri из системного
 * выбора файла может стать недействительным после перезапуска приложения —
 * а локальная копия остаётся доступной всегда.
 */
public class PhotoStorageHelper {

    private static final String PHOTOS_DIR = "order_photos";

    /**
     * Копирует фото по Uri в локальное хранилище.
     * @return абсолютный путь к сохранённому файлу, либо null при ошибке.
     */
    @Nullable
    public static String copyToLocalStorage(@NonNull Context context, @NonNull Uri sourceUri) {
        File dir = new File(context.getFilesDir(), PHOTOS_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            return null;
        }

        String fileName = "order_" + System.currentTimeMillis() + ".jpg";
        File destFile = new File(dir, fileName);

        try (InputStream in = context.getContentResolver().openInputStream(sourceUri);
             FileOutputStream out = new FileOutputStream(destFile)) {

            if (in == null) return null;

            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return destFile.getAbsolutePath();

        } catch (IOException e) {
            return null;
        }
    }

    /** Удаляет ранее сохранённое фото (например, при удалении заказа или замене фото). */
    public static void delete(@Nullable String path) {
        if (path == null) return;
        File file = new File(path);
        if (file.exists()) {
            file.delete();
        }
    }

    /**
     * "Сборщик мусора" для фото: удаляет из папки {@code order_photos} все файлы,
     * на которые не ссылается ни один текущий заказ/запчасть в базе. Нужен на случай
     * массовых операций, где путь к фото не переживает round-trip (например, импорт
     * бэкапа: JSON не содержит photoPath, поэтому существующие файлы после импорта
     * становятся сиротами все разом, а не по одному — точечные PhotoStorageHelper.delete()
     * в UI-коде такой случай не покрывают).
     *
     * @param referencedPaths все photoPath, которые сейчас реально используются
     *                        (из orders и parts), любые другие файлы в папке — мусор.
     */
    public static void cleanupOrphans(@NonNull Context context, @NonNull java.util.Set<String> referencedPaths) {
        File dir = new File(context.getFilesDir(), PHOTOS_DIR);
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (!referencedPaths.contains(file.getAbsolutePath())) {
                file.delete();
            }
        }
    }
}
