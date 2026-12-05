package com.fixlist.profile;

/**
 * В какую из двух старых текстовых колонок заказа (deviceInfo или problem)
 * исторически попадало значение поля. Нужно, чтобы читать заказы, созданные до
 * появления Order.customFields, и чтобы список и поиск по заказам работали как раньше.
 */
public enum LegacySource {
    NONE,
    DEVICE,
    PROBLEM
}
