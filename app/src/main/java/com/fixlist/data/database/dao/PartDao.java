package com.fixlist.data.database.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import com.fixlist.data.database.entity.Part;

import java.util.List;

/**
 * DAO для таблицы {@code parts}: операции вставки, обновления, удаления и выборки запчастей.
 */
@Dao
public interface PartDao {

    /**
     * Вставить новую запчасть; вернуть идентификатор вставленной строки.
     */
    @Insert
    long insert(Part part);

    /**
     * Обновить существующую запчасть в базе.
     */
    @Update
    void update(Part part);

    /**
     * Удалить запчасть из базы.
     */
    @Delete
    void delete(Part part);

    /**
     * Все запчасти, отсортированные по наименованию по возрастанию.
     */
    @Query("SELECT * FROM parts ORDER BY name ASC")
    LiveData<List<Part>> getAllParts();

    @Query("SELECT * FROM parts ORDER BY name ASC")
    List<Part> getAllPartsSync();

    @Query("DELETE FROM parts")
    void deleteAllParts();

    /**
     * Одна запчасть по идентификатору.
     */
    @Query("SELECT * FROM parts WHERE id = :id")
    LiveData<Part> getPartById(int id);

    /** Синхронное чтение запчасти по id (для транзакций автосписания). */
    @Query("SELECT * FROM parts WHERE id = :id")
    Part getPartByIdSync(int id);

    /** Обновление только остатка запчасти внутри транзакции. */
    @Query("UPDATE parts SET quantity = :quantity WHERE id = :partId")
    void updateQuantity(int partId, int quantity);

    /**
     * Поиск по подстроке в названии, артикуле или местоположении (LIKE) — чтобы можно
     * было найти все запчасти на конкретной точке склада по названию местоположения.
     */
    @Query("SELECT * FROM parts WHERE name LIKE '%' || :query || '%' OR article LIKE '%' || :query || '%' OR location LIKE '%' || :query || '%' ORDER BY name ASC")
    LiveData<List<Part>> searchParts(String query);
}