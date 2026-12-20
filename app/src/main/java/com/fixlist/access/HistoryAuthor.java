package com.fixlist.access;

import com.fixlist.data.database.entity.HistoryLog;

/** Подпись автора записи журнала для вывода на экран. */
public final class HistoryAuthor {

    private HistoryAuthor() {}

    /** « (Анна)» или пустая строка, если автор не известен (записи, сделанные до появления учёта авторов). */
    public static String suffix(HistoryLog log) {
        return suffixForName(log != null ? log.getAuthorName() : null);
    }

    /** « (Анна)» или пустая строка для произвольного имени автора (например, в StockReceipt). */
    public static String suffixForName(String authorName) {
        if (authorName == null || authorName.trim().isEmpty()) return "";
        return " (" + authorName.trim() + ")";
    }
}
