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

    @Query("DELETE FROM history_log")
    void deleteAll();
}
