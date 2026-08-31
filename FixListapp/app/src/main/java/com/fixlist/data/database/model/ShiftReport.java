package com.fixlist.data.model;

import com.fixlist.data.database.entity.Order;
import java.util.ArrayList;
import java.util.List;

public class ShiftReport {

    private long startTime;
    private long endTime;
    private List<Order> newOrders;      // Добавленные заказы
    private List<Order> completedOrders; // Завершённые заказы
    private List<Order> modifiedOrders;  // Изменённые заказы
    private double totalRevenue;         // Общая выручка
    private int totalOrders;             // Всего заказов

    public ShiftReport() {
        this.newOrders = new ArrayList<>();
        this.completedOrders = new ArrayList<>();
        this.modifiedOrders = new ArrayList<>();
    }

    // Getters and Setters
    public long getStartTime() { return startTime; }
    public void setStartTime(long startTime) { this.startTime = startTime; }

    public long getEndTime() { return endTime; }
    public void setEndTime(long endTime) { this.endTime = endTime; }

    public List<Order> getNewOrders() { return newOrders; }
    public void setNewOrders(List<Order> newOrders) { this.newOrders = newOrders; }

    public List<Order> getCompletedOrders() { return completedOrders; }
    public void setCompletedOrders(List<Order> completedOrders) { this.completedOrders = completedOrders; }

    public List<Order> getModifiedOrders() { return modifiedOrders; }
    public void setModifiedOrders(List<Order> modifiedOrders) { this.modifiedOrders = modifiedOrders; }

    public double getTotalRevenue() { return totalRevenue; }
    public void setTotalRevenue(double totalRevenue) { this.totalRevenue = totalRevenue; }

    public int getTotalOrders() { return totalOrders; }
    public void setTotalOrders(int totalOrders) { this.totalOrders = totalOrders; }

    public String generateSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("📊 ОТЧЁТ ПО СМЕНЕ\n\n");
        sb.append("Период: ").append(formatTime(startTime)).append(" - ").append(formatTime(endTime)).append("\n\n");
        sb.append("📈 СТАТИСТИКА:\n");
        sb.append("• Всего заказов: ").append(totalOrders).append("\n");
        sb.append("• Новых заказов: ").append(newOrders.size()).append("\n");
        sb.append("• Завершённых: ").append(completedOrders.size()).append("\n");
        sb.append("• Изменений: ").append(modifiedOrders.size()).append("\n");
        sb.append("💰 Выручка: ").append(String.format("%.0f ₽", totalRevenue)).append("\n");
        return sb.toString();
    }

    private String formatTime(long timestamp) {
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault());
        return sdf.format(new java.util.Date(timestamp));
    }
}