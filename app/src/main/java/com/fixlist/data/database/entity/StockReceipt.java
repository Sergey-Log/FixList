package com.fixlist.data.database.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Приход запчасти на склад: одна запись на каждое поступление.
 * Образует историю закупочных цен: видно, по какой цене и когда закупалась запчасть,
 * и как менялась средневзвешенная закупочная цена после каждого прихода.
 * Название запчасти хранится копией, чтобы запись читалась и после удаления запчасти.
 */
@Entity(tableName = "stock_receipts")
public class StockReceipt {

    @PrimaryKey(autoGenerate = true)
    private int id;

    private int partId;
    private String partName;
    private int quantity;            // сколько поступило
    private double buyPrice;         // закупочная цена единицы в этом приходе
    private double avgBuyPriceAfter; // средневзвешенная закупочная цена после прихода
    private long timestamp;
    private int authorId;            // 0 = владелец или автор не определён
    private String authorName;

    public StockReceipt() {
        this.timestamp = System.currentTimeMillis();
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public int getPartId() { return partId; }
    public void setPartId(int partId) { this.partId = partId; }

    public String getPartName() { return partName; }
    public void setPartName(String partName) { this.partName = partName; }

    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public double getBuyPrice() { return buyPrice; }
    public void setBuyPrice(double buyPrice) { this.buyPrice = buyPrice; }

    public double getAvgBuyPriceAfter() { return avgBuyPriceAfter; }
    public void setAvgBuyPriceAfter(double avgBuyPriceAfter) { this.avgBuyPriceAfter = avgBuyPriceAfter; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public int getAuthorId() { return authorId; }
    public void setAuthorId(int authorId) { this.authorId = authorId; }

    public String getAuthorName() { return authorName; }
    public void setAuthorName(String authorName) { this.authorName = authorName; }
}
