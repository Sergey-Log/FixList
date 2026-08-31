package com.fixlist.utils;

import com.fixlist.data.database.model.OrderWithItems;

import java.util.HashMap;
import java.util.Map;

/**
 * Расчёт распределения денег по заказу между владельцем, принявшим и исполнителем.
 * Считается от ПРИБЫЛИ с услуги (выручка минус себестоимость запчастей), а не от полной
 * суммы заказа — иначе владелец и сотрудники делили бы между собой ещё и деньги,
 * которые ушли на закупку запчастей.
 *
 * Правила:
 * - Владелец получает ownerPercent % от прибыли.
 * - Остаток («рабочая доля») делится между принявшим и исполнителем:
 *   если это один и тот же человек — он получает всю рабочую долю целиком;
 *   если разные — receiverPercent % и executorPercent % от рабочей доли соответственно
 *   (проценты берутся от рабочей доли, а не друг от друга).
 * - Если сотрудники не указаны у заказа — он не участвует в расчёте выплат.
 * - Каждая роль может работать либо в режиме процента (PERCENT), либо фиксированной
 *   суммы (FIXED). Фиксированная сумма применяется вместо доли от пула/прибыли —
 *   например, «принял, но не смог сделать» — получает фикс независимо от суммы прибыли.
 * - Если у принявшего и исполнителя разные режимы (один — фикс, другой — %), процент
 *   считается не от всего пула, а от остатка после вычета фиксированной суммы: например,
 *   принявший — 100 ₽ фикс, исполнитель — 100% ⇒ исполнитель получает 100% от «пул минус
 *   100 ₽», а не от всего пула (иначе выплаты суммарно превысили бы рабочую долю).
 *   Если роль указана единственной (второй не задан) и её режим PERCENT — как и раньше,
 *   она забирает всю рабочую долю целиком; если её режим FIXED — она получает только
 *   фиксированную сумму (остаток пула никому не начисляется).
 */
public class PayoutCalculator {

    public enum Mode { PERCENT, FIXED }

    /** Настройка одной роли: режим + значение (процент либо фиксированная сумма в рублях). */
    public static class RoleConfig {
        public final Mode mode;
        public final int percent;
        public final double fixedAmount;

        public RoleConfig(Mode mode, int percent, double fixedAmount) {
            this.mode = mode;
            this.percent = percent;
            this.fixedAmount = fixedAmount;
        }

        public static RoleConfig percent(int percent) {
            return new RoleConfig(Mode.PERCENT, percent, 0);
        }
    }

    public final RoleConfig owner;
    public final RoleConfig receiver;
    public final RoleConfig executor;

    public PayoutCalculator(RoleConfig owner, RoleConfig receiver, RoleConfig executor) {
        this.owner = owner;
        this.receiver = receiver;
        this.executor = executor;
    }

    /** Сохранена для обратной совместимости: все роли в режиме процента. */
    public PayoutCalculator(int ownerPercent, int receiverPercent, int executorPercent) {
        this(RoleConfig.percent(ownerPercent), RoleConfig.percent(receiverPercent), RoleConfig.percent(executorPercent));
    }

    /** Доля владельца от прибыли по одному заказу. */
    public double ownerShare(double profit) {
        return owner.mode == Mode.FIXED ? owner.fixedAmount : profit * owner.percent / 100.0;
    }

    /** Рабочая доля (всё, что не ушло владельцу) — от прибыли с услуги по одному заказу. */
    public double workerPool(double profit) {
        return profit - ownerShare(profit);
    }

    /**
     * Считает суммы принявшего и исполнителя от рабочей доли с учётом их режимов.
     * Если одна роль в режиме фиксированной суммы, а другая — в процентах, процент
     * считается не от всего пула, а от остатка после вычета фиксированной суммы
     * (например: принявший — 100 ₽ фикс, исполнитель — 100% ⇒ исполнитель получает
     * 100% от «пул минус 100 ₽», а не от всего пула — иначе выплаты уйдут в минус).
     * Если обе роли в процентах — как раньше, каждая считается от полного пула.
     */
    public double[] splitPool(double pool) {
        boolean receiverFixed = receiver.mode == Mode.FIXED;
        boolean executorFixed = executor.mode == Mode.FIXED;

        if (receiverFixed && !executorFixed) {
            double receiverAmt = receiver.fixedAmount;
            double executorAmt = (pool - receiverAmt) * executor.percent / 100.0;
            return new double[]{receiverAmt, executorAmt};
        } else if (executorFixed && !receiverFixed) {
            double executorAmt = executor.fixedAmount;
            double receiverAmt = (pool - executorAmt) * receiver.percent / 100.0;
            return new double[]{receiverAmt, executorAmt};
        } else if (receiverFixed && executorFixed) {
            return new double[]{receiver.fixedAmount, executor.fixedAmount};
        } else {
            return new double[]{pool * receiver.percent / 100.0, pool * executor.percent / 100.0};
        }
    }

    /**
     * Считает суммарные выплаты по каждому сотруднику (id -> сумма) и общую долю владельца
     * для переданного списка заказов (с учётом запчастей).
     */
    public Result calculate(Iterable<OrderWithItems> orders) {
        Map<Integer, Double> employeeTotals = new HashMap<>();
        double ownerTotal = 0;

        for (OrderWithItems owi : orders) {
            if (owi == null || owi.order == null) continue;
            double total = owi.getProfit();
            Integer receivedBy = owi.order.getReceivedByEmployeeId();
            Integer completedBy = owi.order.getCompletedByEmployeeId();

            if (receivedBy == null && completedBy == null) {
                continue; // сотрудники не указаны — заказ не участвует в расчёте
            }

            ownerTotal += ownerShare(total);
            double pool = workerPool(total);

            if (receivedBy != null && completedBy != null && !receivedBy.equals(completedBy)) {
                double[] amounts = splitPool(pool);
                addTo(employeeTotals, receivedBy, amounts[0]);
                addTo(employeeTotals, completedBy, amounts[1]);
            } else if (receivedBy != null && receivedBy.equals(completedBy)) {
                // Один и тот же человек сделал всё сам — забирает всю рабочую долю целиком
                addTo(employeeTotals, receivedBy, pool);
            } else {
                // Указана только одна роль: по умолчанию (%) — забирает весь пул,
                // в режиме фиксированной суммы — только фиксированную сумму своей роли
                boolean isReceiver = receivedBy != null;
                int sole = isReceiver ? receivedBy : completedBy;
                RoleConfig role = isReceiver ? receiver : executor;
                double amount = role.mode == Mode.FIXED ? role.fixedAmount : pool;
                addTo(employeeTotals, sole, amount);
            }
        }

        return new Result(employeeTotals, ownerTotal);
    }

    private void addTo(Map<Integer, Double> map, int employeeId, double amount) {
        map.merge(employeeId, amount, Double::sum);
    }

    public static class Result {
        public final Map<Integer, Double> employeeTotals;
        public final double ownerTotal;

        public Result(Map<Integer, Double> employeeTotals, double ownerTotal) {
            this.employeeTotals = employeeTotals;
            this.ownerTotal = ownerTotal;
        }
    }
}
