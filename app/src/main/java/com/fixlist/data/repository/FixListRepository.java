package com.fixlist.data.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;

import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.dao.PartDao;
import com.fixlist.data.database.entity.Part;

import java.util.List;

/**
 * Репозиторий FixList (паттерн Repository): абстракция над источником данных запчастей.
 * Единственный экземпляр на приложение; внутри использует Room {@link AppDatabase} и {@link PartDao}.
 */
public class FixListRepository {

    private static volatile FixListRepository INSTANCE;

    private final PartDao partDao;

    /**
     * Создать репозиторий: поднять БД и получить DAO.
     * Конструктор закрыт внешнему коду; используйте {@link #getInstance(Context)}.
     *
     * @param context контекст приложения (рекомендуется {@link Context#getApplicationContext()})
     */
    private FixListRepository(@NonNull Context context) {
        AppDatabase database = AppDatabase.getInstance(context);
        this.partDao = database.partDao();
    }

    /**
     * Потокобезопасный синглтон репозитория (double-check locking).
     *
     * @param context любой {@link Context}; для хранения берётся application context
     * @return общий экземпляр {@link FixListRepository}
     */
    @NonNull
    public static FixListRepository getInstance(@NonNull Context context) {
        if (INSTANCE == null) {
            synchronized (FixListRepository.class) {
                if (INSTANCE == null) {
                    INSTANCE = new FixListRepository(context.getApplicationContext());
                }
            }
        }
        return INSTANCE;
    }

    /**
     * Все запчасти, сортировка определена в DAO; обновления через {@link LiveData}.
     */
    @NonNull
    public LiveData<List<Part>> getAllParts() {
        return partDao.getAllParts();
    }

    /**
     * Одна запчасть по идентификатору (реактивно).
     */
    @NonNull
    public LiveData<Part> getPartById(int id) {
        return partDao.getPartById(id);
    }

    /**
     * Добавить запчасть в базу; вернуть {@code rowId}.
     * Вызов записи в Room нельзя выполнять с главного потока — используйте фоновый поток или {@code Executor}.
     */
    public long insertPart(@NonNull Part part) {
        return partDao.insert(part);
    }

    /**
     * Обновить запчасть. Не вызывать с главного потока (требование Room).
     */
    public void updatePart(@NonNull Part part) {
        partDao.update(part);
    }

    /**
     * Удалить запчасть. Не вызывать с главного потока (требование Room).
     */
    public void deletePart(@NonNull Part part) {
        partDao.delete(part);
    }

    /**
     * Поиск по названию или артикулу (логика LIKE в DAO).
     */
    @NonNull
    public LiveData<List<Part>> searchParts(String query) {
        return partDao.searchParts(query);
    }
}
