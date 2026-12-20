package com.fixlist.data.database.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

import java.util.UUID;

/**
 * Запись движения остатка склада (дельта) для корректного слияния остатков
 * между несколькими устройствами (Этап B). Каждое списание, возврат, приход
 * или ручная правка остатка получает уникальный {@code uuid}, благодаря чему
 * при синхронизации каждое движение применяется ровно один раз.
 */
@Entity(tableName = "stock_movements")
public class StockMovement {

    public static final String REASON_ORDER_DEDUCT = "order_deduct";
    public static final String REASON_ORDER_RETURN = "order_return";
    public static final String REASON_STOCK_IN = "stock_in";
    public static final String REASON_STOCK_OUT = "stock_out";
    public static final String REASON_MANUAL_EDIT = "manual_edit";

    @PrimaryKey(autoGenerate = true)
    private int id;

    @NonNull
    private String uuid = UUID.randomUUID().toString();

    @NonNull
    private String partUuid = "";

    private int partId;
    private int delta;
    private String reason;
    private long timestamp;
    private int authorId;
    private String authorName;

    public StockMovement() {
        this.timestamp = System.currentTimeMillis();
    }

    public StockMovement(@NonNull String partUuid, int partId, int delta, String reason,
                         int authorId, String authorName) {
        this();
        this.partUuid = partUuid;
        this.partId = partId;
        this.delta = delta;
        this.reason = reason;
        this.authorId = authorId;
        this.authorName = authorName;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    @NonNull
    public String getUuid() { return uuid; }
    public void setUuid(@NonNull String uuid) { this.uuid = uuid; }

    @NonNull
    public String getPartUuid() { return partUuid; }
    public void setPartUuid(@NonNull String partUuid) { this.partUuid = partUuid; }

    public int getPartId() { return partId; }
    public void setPartId(int partId) { this.partId = partId; }

    public int getDelta() { return delta; }
    public void setDelta(int delta) { this.delta = delta; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public int getAuthorId() { return authorId; }
    public void setAuthorId(int authorId) { this.authorId = authorId; }

    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }
}
