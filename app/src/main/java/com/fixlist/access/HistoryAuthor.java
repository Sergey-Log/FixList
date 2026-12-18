package com.fixlist.access;

import com.fixlist.data.database.entity.HistoryLog;

/** Подпись автора записи журнала для вывода на экран. */
public final class HistoryAuthor {

    private HistoryAuthor() {}

    /** « (Анна)» или пустая строка, если автор не известен (записи, сделанные до появления учёта авторов). */
    public static String suffix(HistoryLog log) {
        String name = log != null ? log.getAuthorName() : null;
        if (name == null || name.trim().isEmpty()) return "";
        return " (" + name.trim() + ")";
    }
}
