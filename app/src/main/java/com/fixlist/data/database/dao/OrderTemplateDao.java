package com.fixlist.data.database.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.fixlist.data.database.entity.OrderTemplate;

import java.util.List;

@Dao
public interface OrderTemplateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(OrderTemplate template);

    @Update
    void update(OrderTemplate template);

    @Delete
    void delete(OrderTemplate template);

    @Query("SELECT * FROM order_templates ORDER BY name ASC")
    LiveData<List<OrderTemplate>> getAll();

    @Query("SELECT * FROM order_templates ORDER BY name ASC")
    List<OrderTemplate> getAllSync();
}
