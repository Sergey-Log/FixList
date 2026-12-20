package com.fixlist.data.database.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Сущность Room: запчасть / деталь.
 * Таблица в базе данных с информацией о наименовании, артикуле, количестве и ценах.
 */
@Entity(tableName = "parts")
public class Part {

    /** Первичный ключ, генерируется автоматически при вставке. */
    @PrimaryKey(autoGenerate = true)
    private int id;

    /** Название запчасти. */
    private String name;

    /** Артикул (код / номер по каталогу). */
    private String article;

    /** Количество на складе. */
    private int quantity;

    /** Цена закупки (закупочная стоимость единицы). */
    private double buyPrice;

    /** Цена продажи (розничная цена единицы). */
    private double sellPrice;

    /** ✅ Путь к фото запчасти (локальный файл), может быть null. */
    private String photoPath;

    /** Местоположение / точка склада, где хранится запчасть (для нескольких точек бизнеса). */
    private String location;

    /** Глобальный UUID записи для синхронизации между устройствами. */
    private String uuid = java.util.UUID.randomUUID().toString();

    /** Время последнего изменения записи (мс). */
    private long updatedAt = System.currentTimeMillis();

    /** Конструктор по умолчанию — требуется для Room и рефлексии. */
    public Part() {
    }

    /** Конструктор-копия — создаёт независимый объект, не связанный с оригиналом. */
    public Part(Part source) {
        this.id = source.id;
        this.name = source.name;
        this.article = source.article;
        this.quantity = source.quantity;
        this.buyPrice = source.buyPrice;
        this.sellPrice = source.sellPrice;
        this.photoPath = source.photoPath;
        this.location = source.location;
        this.uuid = source.uuid;
        this.updatedAt = source.updatedAt;
    }

    /**
     * Конструктор со всеми полями, кроме {@code id}.
     * Идентификатор будет присвоен при сохранении в БД.
     */
    public Part(String name, String article, int quantity, double buyPrice, double sellPrice) {
        this.name = name;
        this.article = article;
        this.quantity = quantity;
        this.buyPrice = buyPrice;
        this.sellPrice = sellPrice;
        this.photoPath = null;
    }

    // --- Геттеры и сеттеры для всех полей ---

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getArticle() {
        return article;
    }

    public void setArticle(String article) {
        this.article = article;
    }

    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public double getBuyPrice() {
        return buyPrice;
    }

    public void setBuyPrice(double buyPrice) {
        this.buyPrice = buyPrice;
    }

    public double getSellPrice() {
        return sellPrice;
    }

    public void setSellPrice(double sellPrice) {
        this.sellPrice = sellPrice;
    }

    /** ✅ Геттер для пути к фото. */
    public String getPhotoPath() {
        return photoPath;
    }

    /** ✅ Сеттер для пути к фото. */
    public void setPhotoPath(String photoPath) {
        this.photoPath = photoPath;
    }

    /** Местоположение / точка склада. */
    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getUuid() { return uuid; }
    public void setUuid(String uuid) { this.uuid = uuid; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }

    /**
     * Прибыль с одной единицы: цена продажи минус цена закупки.
     *
     * @return {@code sellPrice - buyPrice}
     */
    public double getProfit() {
        return sellPrice - buyPrice;
    }
}