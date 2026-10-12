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

    /** Изъятия минус пополнения — оставлено для обратной совместимости, не используется в UI. */
    @Query("SELECT COALESCE(SUM(amount), 0) FROM cash_operations WHERE type = 0")
    LiveData<Double> getTotalWithdrawn();

    /** Пополнения минус изъятия — итоговое влияние ручных операций на баланс кассы. */
    @Query("SELECT COALESCE(SUM(CASE WHEN type = 1 THEN amount ELSE -amount END), 0) FROM cash_operations")
    LiveData<Double> getNetCashOperations();
}
