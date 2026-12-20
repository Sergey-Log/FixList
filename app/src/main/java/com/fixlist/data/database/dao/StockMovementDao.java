package com.fixlist.data.database.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.fixlist.data.database.entity.StockMovement;

import java.util.List;

/** DAO для таблицы {@code stock_movements}: журнал дельт остатков склада для синхронизации. */
@Dao
public interface StockMovementDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(StockMovement movement);

    @Query("SELECT * FROM stock_movements ORDER BY timestamp ASC, id ASC")
    List<StockMovement> getAllSync();

    @Query("SELECT * FROM stock_movements WHERE partUuid = :partUuid ORDER BY timestamp ASC, id ASC")
    List<StockMovement> getByPartUuidSync(String partUuid);

    @Query("DELETE FROM stock_movements")
    void deleteAll();
}
