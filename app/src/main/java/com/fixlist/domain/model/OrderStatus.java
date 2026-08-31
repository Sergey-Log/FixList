package com.fixlist.domain.model;

/**
 * Статус заказа в доменной модели приложения FixList.
 */
public enum OrderStatus {

    /** Новый заказ. */
    NEW("Новый заказ", -1),

    /** В работе. */
    IN_PROGRESS("В работе", -1),

    /** Ожидание запчастей. */
    WAITING_PARTS("Ожидание запчастей", -1),

    /** Готов. */
    DONE("Готов", -1),

    /** Отменён. */
    CANCELLED("Отменён", -1);

    /** Текстовое описание статуса на русском (для UI и отчётов). */
    private final String description;

    /**
     * Идентификатор цветового ресурса ({@code R.color.*}) для отображения статуса;
     * {@code -1} означает, что цвет пока не привязан.
     */
    private final int colorRes;

    OrderStatus(String description, int colorRes) {
        this.description = description;
        this.colorRes = colorRes;
    }

    /**
     * Вернуть русскоязычное описание статуса.
     */
    public String getDescription() {
        return description;
    }

    /**
     * Ресурс цвета для статуса или {@code -1}, если цвет не задан.
     */
    public int getColorRes() {
        return colorRes;
    }
}
