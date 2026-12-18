package com.fixlist.data.database.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import com.fixlist.data.database.entity.Employee;

import java.util.List;

@Dao
public interface EmployeeDao {

    @Insert
    long insert(Employee employee);

    /** Сохраняет изменения сотрудника: права, признак доступа, PIN. */
    @Update
    void update(Employee employee);

    /** Сотрудники, которым разрешён вход в приложение. */
    @Query("SELECT * FROM employees WHERE appAccess = 1 ORDER BY name ASC")
    List<Employee> getAccessSync();

    @Delete
    void delete(Employee employee);

    @Query("SELECT * FROM employees ORDER BY name ASC")
    LiveData<List<Employee>> getAll();

    @Query("SELECT * FROM employees ORDER BY name ASC")
    List<Employee> getAllSync();

    @Query("SELECT * FROM employees WHERE id = :id")
    Employee getByIdSync(int id);

    @Query("DELETE FROM employees")
    void deleteAll();
}
