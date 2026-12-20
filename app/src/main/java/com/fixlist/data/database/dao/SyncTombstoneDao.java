package com.fixlist.data.database.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.fixlist.data.database.entity.SyncTombstone;

import java.util.List;

/** DAO для таблицы {@code sync_tombstones}: пометки об удалениях для двусторонней синхронизации. */
@Dao
public interface SyncTombstoneDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(SyncTombstone tombstone);

    @Query("SELECT * FROM sync_tombstones WHERE entityType = :entityType")
    List<SyncTombstone> getByTypeSync(String entityType);

    @Query("SELECT * FROM sync_tombstones")
    List<SyncTombstone> getAllSync();

    @Query("DELETE FROM sync_tombstones WHERE entityType = :entityType AND entityUuid = :entityUuid")
    void deleteByKey(String entityType, String entityUuid);

    @Query("DELETE FROM sync_tombstones")
    void deleteAll();
}
