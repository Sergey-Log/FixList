package com.fixlist.utils;

import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;

/**
 * Форматирует номер телефона по мере ввода.
 *
 * Для номеров из 11 цифр, начинающихся с 7 или 8 (российский формат),
 * применяется маска "X XXX XXX XX XX", например 89202629999 -> "8 920 262 99 99".
 *
 * Для более длинных номеров (другие страны, код +XX и т.д.) используется
 * простая группировка по 3 цифры — так как единого формата для всех стран
 * не существует.
 *
 * Жёсткое ограничение — 15 цифр, это официальный максимум номера
 * по стандарту E.164 для любой страны мира.
 */
public class PhoneNumberFormatter implements TextWatcher {

    private static final int MAX_DIGITS = 15; // предел E.164 для любой страны
    private boolean isFormatting = false;
    private final EditText editText;

    public PhoneNumberFormatter(EditText editText) {
        this.editText = editText;
    }

    /** Удобный метод для подключения к полю ввода одной строкой. */
    public static void attach(EditText editText) {
        editText.addTextChangedListener(new PhoneNumberFormatter(editText));
    }

    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {}

    @Override
    public void afterTextChanged(Editable s) {
        if (isFormatting) return;
        isFormatting = true;

        String raw = s.toString();
        boolean hasPlus = raw.startsWith("+");
        String digits = raw.replaceAll("[^0-9]", "");

        // Автозамена 8 → +7: для единообразия базы номеров и скорости ввода
        // (проще в реализации, чем подстановка шаблона "+7" по умолчанию с
        // отдельной обработкой Backspace для нестандартных номеров).
        if (!hasPlus && digits.startsWith("8")) {
            hasPlus = true;
            digits = "7" + digits.substring(1);
        }

        if (digits.length() > MAX_DIGITS) {
            digits = digits.substring(0, MAX_DIGITS);
        }

        String formatted = format(digits, hasPlus);

        s.replace(0, s.length(), formatted);
        editText.setSelection(formatted.length());

        isFormatting = false;
    }

    /** Убирает пробелы из отформатированного номера — для сохранения в БД. */
    public static String stripSpaces(String formatted) {
        if (formatted == null) return null;
        return formatted.replaceAll("\\s+", "");
    }

    private String format(String digits, boolean hasPlus) {
        StringBuilder sb = new StringBuilder();
        if (hasPlus) sb.append("+");
        if (digits.isEmpty()) return sb.toString();

        if (digits.length() <= 11) {
            // Российский формат: X XXX XXX XX XX
            int[] groups = {1, 3, 3, 2, 2};
            int pos = 0;
            boolean first = true;
            for (int groupLen : groups) {
                if (pos >= digits.length()) break;
                int end = Math.min(pos + groupLen, digits.length());
                if (!first) sb.append(" ");
                sb.append(digits, pos, end);
                first = false;
                pos = end;
            }
        } else {
            // Более длинный международный номер — группируем по 3 цифры
            for (int i = 0; i < digits.length(); i += 3) {
                if (i > 0) sb.append(" ");
                sb.append(digits, i, Math.min(i + 3, digits.length()));
            }
        }
        return sb.toString();
    }
}
