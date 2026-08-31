package com.fixlist.data.database.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;

import com.fixlist.data.database.entity.CashOperation;

import java.util.List;

@Dao
public interface CashOperationDao {

    @Insert
    void insert(CashOperation operation);

    @Delete
    void delete(CashOperation operation);

    @Query("SELECT * FROM cash_operations ORDER BY timestamp DESC")
    LiveData<List<CashOperation>> getAll();

    @Query("SELECT * FROM cash_operations ORDER BY timestamp DESC")
    List<CashOperation> getAllSync();

    @Query("DELETE FROM cash_operations")
    void deleteAll();

    @Query("SELECT COALESCE(SUM(amount), 0) FROM cash_operations")
    LiveData<Double> getTotalWithdrawn();
}
