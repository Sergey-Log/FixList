package com.fixlist.ui.clients;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModel;

import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.dao.ClientDao;
import com.fixlist.data.database.entity.Client;
import com.fixlist.data.database.entity.SyncTombstone;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ViewModel экрана клиентов.
 */
public class ClientViewModel extends ViewModel {

    private final AppDatabase db;
    private final ClientDao clientDao;
    private final ExecutorService diskIo = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final LiveData<List<Client>> allClients;

    public ClientViewModel(@NonNull Context context) {
        this.db = AppDatabase.getInstance(context.getApplicationContext());
        this.clientDao = db.clientDao();
        this.allClients = clientDao.getAllClients();
    }

    @NonNull
    public LiveData<List<Client>> getAllClients() {
        return allClients;
    }

    @NonNull
    public LiveData<Client> getClientById(int id) {
        return clientDao.getClientById(id);
    }

    @NonNull
    public LiveData<List<Client>> searchClients(String query) {
        return clientDao.searchClients("%" + query + "%");
    }

    public void insertClient(Client client, @NonNull Runnable onSuccess, @NonNull Runnable onError) {
        diskIo.execute(() -> {
            try {
                clientDao.insertClient(client);
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                mainHandler.post(onError);
            }
        });
    }

    public void updateClient(Client client, @NonNull Runnable onSuccess, @NonNull Runnable onError) {
        diskIo.execute(() -> {
            try {
                client.setUpdatedAt(System.currentTimeMillis());
                clientDao.updateClient(client);
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                mainHandler.post(onError);
            }
        });
    }

    public void deleteClient(Client client, @NonNull Runnable onSuccess, @NonNull Runnable onError) {
        diskIo.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    if (client.getUuid() != null && !client.getUuid().isEmpty()) {
                        db.syncTombstoneDao().insert(new SyncTombstone(
                                SyncTombstone.TYPE_CLIENT, client.getUuid(), System.currentTimeMillis()));
                    }
                    clientDao.deleteClient(client);
                });
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                mainHandler.post(onError);
            }
        });
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        diskIo.shutdown();
    }
}