package com.fixlist.utils;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

/**
 * Единая точка применения языка приложения.
 *
 * Использует AppCompatDelegate.setApplicationLocales() — штатный механизм AndroidX
 * для языка "на уровне приложения". В отличие от ручного Configuration/Locale.setDefault():
 *  - применяется мгновенно и сам аккуратно пересоздаёт все живые Activity
 *    (видимую — сразу, свёрнутую/фоновую — тихо, без вспышки, когда она снова станет видимой);
 *  - не требует ручного перезапуска через Intent/CLEAR_TOP;
 *  - при включённом autoStoreLocale (см. AndroidManifest.xml) язык сам сохраняется
 *    и восстанавливается между холодными запусками приложения.
 */
public class LocaleHelper {

    /** langIndex: 0 = русский, 1 = английский (как хранится в настройках приложения). */
    public static void applyLanguage(int langIndex) {
        String tag = (langIndex == 1) ? "en" : "ru";
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag));
    }
}
