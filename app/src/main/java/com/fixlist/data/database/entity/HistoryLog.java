package com.fixlist.data.database.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Сущность: запись истории изменений (добавление / редактирование / удаление
 * запчастей и клиентов). Используется для экрана «История изменений».
 */
@Entity(tableName = "history_log")
public class HistoryLog {

    public static final String ACTION_ADD = "add";
    public static final String ACTION_EDIT = "edit";
    public static final String ACTION_DELETE = "delete";
    public static final String ACTION_STATUS_CHANGE = "status_change";

    /** К какому разделу относится запись: "part", "client", "cash" или "order". */
    public static final String CATEGORY_PART = "part";
    public static final String CATEGORY_CLIENT = "client";
    public static final String CATEGORY_CASH = "cash";
    public static final String CATEGORY_ORDER = "order";

    @PrimaryKey(autoGenerate = true)
    private int id;

    private String category;   // part / client
    private String action;     // add / edit / delete
    private String description; // например, "Tecno spark 20 pro"
    private long timestamp;

    /** Кто выполнил действие: id сотрудника (0 = владелец или автор не определён). */
    private int authorId;
    /** Имя автора на момент действия; null у записей, сделанных до появления учёта авторов. */
    private String authorName;
    /** Глобальный UUID события журнала для объединения между устройствами. */
    private String uuid = java.util.UUID.randomUUID().toString();

    public HistoryLog() {
        this.timestamp = System.currentTimeMillis();
    }

    public HistoryLog(String category, String action, String description) {
        this();
        this.category = category;
        this.action = action;
        this.description = description;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public int getAuthorId() { return authorId; }
    public void setAuthorId(int authorId) { this.authorId = authorId; }

    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }
}
