package com.fixlist.profile;

/**
 * Тип пользовательского или пресетного поля карточки заказа.
 * Значение любого поля хранится строкой: число с точкой, дата как миллисекунды,
 * выбор из списка как идентификатор варианта.
 */
public enum FieldType {
    TEXT("text"),
    NUMBER("number"),
    DATE("date"),
    CHOICE("choice");

    private final String code;

    FieldType(String code) { this.code = code; }

    /** Код типа в JSON профиля. */
    public String code() { return code; }

    /** Неизвестный код читается как обычный текст. */
    public static FieldType fromCode(String code) {
        for (FieldType t : values()) {
            if (t.code.equals(code)) return t;
        }
        return TEXT;
    }
}
