package com.fixlist.data.database.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.fixlist.data.database.entity.StockReceipt;

import java.util.List;

/**
 * DAO для таблицы {@code stock_receipts}: история приходов запчастей и закупочных цен.
 */
@Dao
public interface StockReceiptDao {

    @Insert
    long insert(StockReceipt receipt);

    /** История приходов одной запчасти, новые сверху. */
    @Query("SELECT * FROM stock_receipts WHERE partId = :partId ORDER BY timestamp DESC, id DESC")
    LiveData<List<StockReceipt>> getByPart(int partId);

    @Query("SELECT * FROM stock_receipts WHERE partId = :partId ORDER BY timestamp DESC, id DESC")
    List<StockReceipt> getByPartSync(int partId);

    @Query("SELECT * FROM stock_receipts ORDER BY timestamp ASC, id ASC")
    List<StockReceipt> getAllSync();

    @Query("DELETE FROM stock_receipts")
    void deleteAll();
}
