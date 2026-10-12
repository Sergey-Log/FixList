package com.fixlist.data.database.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.fixlist.data.database.entity.HistoryLog;

import java.util.List;

@Dao
public interface HistoryLogDao {

    @Insert
    void insert(HistoryLog log);

    @Query("SELECT * FROM history_log WHERE category = :category ORDER BY timestamp DESC")
    LiveData<List<HistoryLog>> getByCategory(String category);

    @Query("SELECT * FROM history_log")
    List<HistoryLog> getAllSync();

    /** Все события за период (по времени) — для включения в отчёты за смену/период. */
    @Query("SELECT * FROM history_log WHERE timestamp BETWEEN :start AND :end ORDER BY timestamp ASC")
    List<HistoryLog> getInRangeSync(long start, long end);

    @Query("DELETE FROM history_log")
    void deleteAll();
}
