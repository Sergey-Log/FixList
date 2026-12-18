package com.fixlist.profile;

import java.util.List;

/**
 * Проверка поля, которое владелец создаёт или правит в редакторе профиля.
 * Вынесена из экрана, чтобы правила проверялись обычными тестами.
 */
public final class ProfileValidation {

    public enum Problem {
        NONE,
        /** Название не задано ни на русском, ни на английском. */
        LABEL_EMPTY,
        /** Для поля «выбор из списка» нет ни одного непустого варианта. */
        NO_OPTIONS
    }

    private ProfileValidation() {}

    /** Проверяет поле владельца. У полей пресета название может быть пустым (тогда берётся стандартное). */
    public static Problem checkCustomField(String labelRu, String labelEn, FieldType type,
                                           List<FieldDef.Option> options) {
        if (isBlank(labelRu) && isBlank(labelEn)) return Problem.LABEL_EMPTY;
        if (type == FieldType.CHOICE && countNonEmpty(options) == 0) return Problem.NO_OPTIONS;
        return Problem.NONE;
    }

    /** Сколько вариантов имеют название хотя бы на одном языке. */
    public static int countNonEmpty(List<FieldDef.Option> options) {
        if (options == null) return 0;
        int n = 0;
        for (FieldDef.Option o : options) {
            if (!isBlank(o.ru) || !isBlank(o.en)) n++;
        }
        return n;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
