package com.fixlist.access;

import static org.junit.Assert.assertEquals;

import com.fixlist.data.database.entity.HistoryLog;

import org.junit.Test;

public class HistoryAuthorTest {

    @Test
    public void knownAuthorIsShownInBrackets() {
        HistoryLog log = new HistoryLog("part", "add", "Дисплей");
        log.setAuthorName("Анна");
        assertEquals(" (Анна)", HistoryAuthor.suffix(log));
    }

    @Test
    public void unknownAuthorGivesNothing() {
        HistoryLog log = new HistoryLog("part", "add", "Дисплей");
        assertEquals("", HistoryAuthor.suffix(log));
        log.setAuthorName("   ");
        assertEquals("", HistoryAuthor.suffix(log));
        assertEquals("", HistoryAuthor.suffix(null));
    }

    @Test
    public void authorNameIsTrimmed() {
        HistoryLog log = new HistoryLog("cash", "add", "Внесение");
        log.setAuthorName("  Пётр ");
        assertEquals(" (Пётр)", HistoryAuthor.suffix(log));
    }
}
