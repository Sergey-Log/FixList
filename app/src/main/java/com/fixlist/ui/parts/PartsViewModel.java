package com.fixlist.ui.parts;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;
import androidx.lifecycle.ViewModel;

import com.fixlist.access.AccessManager;
import com.fixlist.access.AccessUser;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.Part;
import com.fixlist.data.database.entity.StockMovement;
import com.fixlist.data.database.entity.StockReceipt;
import com.fixlist.data.database.entity.SyncTombstone;
import com.fixlist.data.repository.FixListRepository;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * ViewModel экрана запчастей: данные из {@link FixListRepository}, обновления UI через {@link LiveData}.
 */
public class PartsViewModel extends ViewModel {

    private final FixListRepository repository;
    private final AppDatabase db;

    /** Фоновый поток для операций Room insert/update/delete (запрещено на главном потоке). */
    private final ExecutorService diskIo = Executors.newSingleThreadExecutor();

    /** Полный список запчастей из базы (реактивно). */
    private final LiveData<List<Part>> allParts;

    /** Текущая строка поиска; пустая строка — показ всех запчастей (см. {@link #searchResults}). */
    private final MutableLiveData<String> searchQuery = new MutableLiveData<>("");

    /** Список для RecyclerView: все запчасти при пустом запросе иначе результаты поиска по имени/артикулу. */
    private final LiveData<List<Part>> searchResults;

    /**
     * @param context контекст для инициализации репозитория; сохраняется не будет, используется application context
     */
    public PartsViewModel(@NonNull Context context) {
        Context app = context.getApplicationContext();
        this.db = AppDatabase.getInstance(app);
        this.repository = FixListRepository.getInstance(app);
        this.allParts = repository.getAllParts();
        this.searchResults = Transformations.switchMap(searchQuery, query -> {
            if (query == null || query.trim().isEmpty()) {
                return allParts;
            }
            return repository.searchParts(query.trim());
        });
    }

    /**
     * Все запчасти (как в репозитории / DAO).
     */
    @NonNull
    public LiveData<List<Part>> getAllParts() {
        return allParts;
    }

    /**
     * Задать строку поиска и вернуть {@link LiveData} с результатами (тот же экземпляр, что и поле {@link #searchResults}).
     */
    @NonNull
    public LiveData<List<Part>> searchParts(String query) {
        searchQuery.setValue(query != null ? query : "");
        return searchResults;
    }

    /**
     * Вставить запчасть на фоновом потоке; вернуть идентификатор строки.
     * Ожидание выполняется на вызывающем потоке — для вызова с UI лучше не блокировать надолго.
     */
    public long insertPart(@NonNull Part part) {
        Future<Long> future = diskIo.submit(() -> repository.insertPart(part));
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1L;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new RuntimeException(cause);
        }
    }

    /**
     * Обновить запчасть в фоне.
     */
    public void updatePart(@NonNull Part part) {
        diskIo.execute(() -> repository.updatePart(part));
    }

    /**
     * Удалить запчасть в фоне.
     */
    public void deletePart(@NonNull Part part) {
        diskIo.execute(() -> repository.deletePart(part));
    }

    /**
     * Одна запчасть по {@code id} (реактивно).
     */
    @NonNull
    public LiveData<Part> getPartById(int id) {
        return repository.getPartById(id);
    }

    /** История приходов и закупочных цен одной запчасти (новые сверху). */
    @NonNull
    public LiveData<List<StockReceipt>> getStockReceipts(int partId) {
        return db.stockReceiptDao().getByPart(partId);
    }

    /**
     * Вставить новую запчасть и (если указаны остаток и закупочная цена) сразу записать
     * начальный приход в {@code stock_receipts} в одной транзакции.
     */
    public void insertPartWithReceiptAsync(@NonNull Part part,
                                           @NonNull Runnable onSuccess,
                                           @NonNull Runnable onError) {
        final AccessUser author = AccessManager.current();
        diskIo.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    long newId = repository.insertPart(part);
                    part.setId((int) newId);
                    if (part.getQuantity() > 0 && part.getBuyPrice() > 0) {
                        StockReceipt receipt = buildReceipt(part, part.getQuantity(), part.getBuyPrice(), author);
                        db.stockReceiptDao().insert(receipt);
                    }
                });
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                mainHandler.post(onError);
            }
        });
    }

    /**
     * Обновить запчасть после поступления и записать приход в {@code stock_receipts}
     * в одной транзакции Room.
     */
    public void recordStockInAsync(@NonNull Part updatedPart,
                                   int deltaQty,
                                   double incomingBuyPrice,
                                   @NonNull Runnable onSuccess,
                                   @NonNull Runnable onError) {
        final AccessUser author = AccessManager.current();
        diskIo.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    updatedPart.setUpdatedAt(System.currentTimeMillis());
                    repository.updatePart(updatedPart);
                    if (deltaQty > 0) {
                        StockReceipt receipt = buildReceipt(updatedPart, deltaQty, incomingBuyPrice, author);
                        db.stockReceiptDao().insert(receipt);
                        if (updatedPart.getUuid() != null && !updatedPart.getUuid().isEmpty()) {
                            db.stockMovementDao().insert(new StockMovement(
                                    updatedPart.getUuid(), updatedPart.getId(), deltaQty,
                                    StockMovement.REASON_STOCK_IN, author.id, author.name));
                        }
                    }
                });
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                mainHandler.post(onError);
            }
        });
    }

    @NonNull
    private static StockReceipt buildReceipt(@NonNull Part part, int quantity, double buyPrice, @NonNull AccessUser author) {
        StockReceipt receipt = new StockReceipt();
        receipt.setPartId(part.getId());
        receipt.setPartUuid(part.getUuid());
        receipt.setPartName(part.getName());
        receipt.setQuantity(quantity);
        receipt.setBuyPrice(Math.max(0.0, buyPrice));
        receipt.setAvgBuyPriceAfter(Math.max(0.0, part.getBuyPrice()));
        receipt.setTimestamp(System.currentTimeMillis());
        receipt.setAuthorId(author.id);
        receipt.setAuthorName(author.name);
        return receipt;
    }

    // Handler для колбэков на главном потоке
    private final android.os.Handler mainHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());

    /**
     * Вставить запчасть асинхронно с колбэками на UI-потоке.
     */
    public void insertPartAsync(@NonNull Part part,
                                @NonNull Runnable onSuccess,
                                @NonNull Runnable onError) {
        diskIo.execute(() -> {
            try {
                repository.insertPart(part);
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                mainHandler.post(onError);
            }
        });
    }

    /**
     * Обновить запчасть асинхронно с колбэками на UI-потоке.
     */
    public void updatePartAsync(@NonNull Part part,
                                @NonNull Runnable onSuccess,
                                @NonNull Runnable onError) {
        final AccessUser author = AccessManager.current();
        diskIo.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    Part old = db.partDao().getPartByIdSync(part.getId());
                    part.setUpdatedAt(System.currentTimeMillis());
                    repository.updatePart(part);
                    if (old != null && part.getUuid() != null && !part.getUuid().isEmpty()) {
                        int delta = part.getQuantity() - old.getQuantity();
                        if (delta != 0) {
                            String reason = delta < 0 ? StockMovement.REASON_STOCK_OUT : StockMovement.REASON_MANUAL_EDIT;
                            db.stockMovementDao().insert(new StockMovement(
                                    part.getUuid(), part.getId(), delta, reason, author.id, author.name));
                        }
                    }
                });
                mainHandler.post(onSuccess);
            } catch (Exception e) {
                mainHandler.post(onError);
            }
        });
    }

    /**
     * Удалить запчасть асинхронно с колбэками на UI-потоке.
     */
    public void deletePartAsync(@NonNull Part part,
                                @NonNull Runnable onSuccess,
                                @NonNull Runnable onError) {
        diskIo.execute(() -> {
            try {
                db.runInTransaction(() -> {
                    if (part.getUuid() != null && !part.getUuid().isEmpty()) {
                        db.syncTombstoneDao().insert(new SyncTombstone(
                                SyncTombstone.TYPE_PART, part.getUuid(), System.currentTimeMillis()));
                    }
                    repository.deletePart(part);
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
