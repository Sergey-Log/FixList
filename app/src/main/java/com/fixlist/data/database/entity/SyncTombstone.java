package com.fixlist.data.database.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Пометка об удалении записи для двусторонней синхронизации между устройствами (Этап B).
 * Живые таблицы БД всегда содержат только актуальные записи, поэтому удалённые объекты
 * не мешают локальным отчётам, поиску и расчёту кассы.
 */
@Entity(tableName = "sync_tombstones")
public class SyncTombstone {

    public static final String TYPE_PART = "part";
    public static final String TYPE_CLIENT = "client";
    public static final String TYPE_EMPLOYEE = "employee";
    public static final String TYPE_ORDER = "order";
    public static final String TYPE_CASH = "cash";
    public static final String TYPE_TEMPLATE = "template";

    @PrimaryKey(autoGenerate = true)
    private int id;

    @NonNull
    private String entityType = "";

    @NonNull
    private String entityUuid = "";

    private long deletedAt;

    public SyncTombstone() {}

    public SyncTombstone(@NonNull String entityType, @NonNull String entityUuid, long deletedAt) {
        this.entityType = entityType;
        this.entityUuid = entityUuid;
        this.deletedAt = deletedAt;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    @NonNull
    public String getEntityType() { return entityType; }
    public void setEntityType(@NonNull String entityType) { this.entityType = entityType; }

    @NonNull
    public String getEntityUuid() { return entityUuid; }
    public void setEntityUuid(@NonNull String entityUuid) { this.entityUuid = entityUuid; }

    public long getDeletedAt() { return deletedAt; }
    public void setDeletedAt(long deletedAt) { this.deletedAt = deletedAt; }
}
