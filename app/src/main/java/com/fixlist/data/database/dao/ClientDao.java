package com.fixlist.data.database.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import com.fixlist.data.database.entity.Client;

import java.util.List;

@Dao
public interface ClientDao {

    @Insert
    long insertClient(Client client);

    @Update
    void updateClient(Client client);

    @Delete
    void deleteClient(Client client);

    @Query("SELECT * FROM clients ORDER BY name ASC")
    LiveData<List<Client>> getAllClients();

    @Query("SELECT * FROM clients ORDER BY name ASC")
    List<Client> getAllClientsSync();

    @Query("DELETE FROM clients")
    void deleteAllClients();

    @Query("SELECT * FROM clients WHERE id = :id")
    LiveData<Client> getClientById(int id);

    @Query("SELECT * FROM clients WHERE name LIKE :query OR phone LIKE :query OR extraPhones LIKE :query ORDER BY name ASC")
    LiveData<List<Client>> searchClients(String query);

    /** Поиск клиента по точному совпадению телефона — для проверки дубликатов */
    @Query("SELECT * FROM clients WHERE phone = :phone LIMIT 1")
    Client findByPhone(String phone);

    @Query("SELECT COUNT(*) FROM clients")
    int getClientCount();
}