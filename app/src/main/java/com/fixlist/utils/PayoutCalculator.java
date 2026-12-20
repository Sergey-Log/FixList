package com.fixlist.utils;

import com.fixlist.data.database.model.OrderWithItems;

import java.util.HashMap;
import java.util.Map;

/**
 * Расчёт долей владельца и сотрудников от прибыли по заказам.
 * Гарантии:
 * - при отрицательной или нулевой прибыли выплаты не уходят в минус (0);
 * - фиксированные суммы не превышают доступную прибыль/пул;
 * - заказ без назначенных сотрудников целиком засчитывается в долю владельца.
 */
public class PayoutCalculator {

    public enum Mode { PERCENT, FIXED }

    /** Результат проверки корректности правил выплат. */
    public enum ValidationError {
        OK,
        INVALID_PERCENT,
        NEGATIVE_AMOUNT,
        WORKER_PERCENT_EXCEEDS_100
    }

    /** Настройка одной роли: режим + значение (процент либо фиксированная сумма в рублях). */
    public static class RoleConfig {
        public final Mode mode;
        public final int percent;
        public final double fixedAmount;

        public RoleConfig(Mode mode, int percent, double fixedAmount) {
            this.mode = mode != null ? mode : Mode.PERCENT;
            this.percent = percent;
            this.fixedAmount = fixedAmount;
        }

        public static RoleConfig percent(int percent) {
            return new RoleConfig(Mode.PERCENT, percent, 0);
        }

        public static RoleConfig fixed(double amount) {
            return new RoleConfig(Mode.FIXED, 0, amount);
        }
    }

    public final RoleConfig owner;
    public final RoleConfig receiver;
    public final RoleConfig executor;

    public PayoutCalculator(RoleConfig owner, RoleConfig receiver, RoleConfig executor) {
        this.owner = owner != null ? owner : RoleConfig.percent(0);
        this.receiver = receiver != null ? receiver : RoleConfig.percent(0);
        this.executor = executor != null ? executor : RoleConfig.percent(0);
    }

    /** Сохранена для обратной совместимости: все роли в режиме процента. */
    public PayoutCalculator(int ownerPercent, int receiverPercent, int executorPercent) {
        this(RoleConfig.percent(ownerPercent), RoleConfig.percent(receiverPercent), RoleConfig.percent(executorPercent));
    }

    /** Проверяет корректность правил выплат перед сохранением в настройках. */
    public static ValidationError validate(RoleConfig owner, RoleConfig receiver, RoleConfig executor) {
        RoleConfig[] roles = { owner, receiver, executor };
        for (RoleConfig r : roles) {
            if (r == null) continue;
            if (r.mode == Mode.PERCENT) {
                if (r.percent < 0 || r.percent > 100) return ValidationError.INVALID_PERCENT;
            } else {
                if (Double.isNaN(r.fixedAmount) || Double.isInfinite(r.fixedAmount) || r.fixedAmount < 0) {
                    return ValidationError.NEGATIVE_AMOUNT;
                }
            }
        }
        if (receiver != null && executor != null
                && receiver.mode == Mode.PERCENT && executor.mode == Mode.PERCENT
                && receiver.percent + executor.percent > 100) {
            return ValidationError.WORKER_PERCENT_EXCEEDS_100;
        }
        return ValidationError.OK;
    }

    private static int clampPercent(int percent) {
        return Math.max(0, Math.min(100, percent));
    }

    private static double nonNegative(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value <= 0.0) return 0.0;
        return value;
    }

    /** Доля владельца от прибыли по одному заказу (не бывает отрицательной и не превышает прибыль). */
    public double ownerShare(double profit) {
        double safeProfit = nonNegative(profit);
        if (safeProfit == 0.0) return 0.0;
        if (owner.mode == Mode.FIXED) {
            return Math.min(nonNegative(owner.fixedAmount), safeProfit);
        }
        return safeProfit * clampPercent(owner.percent) / 100.0;
    }

    /** Рабочая доля (всё, что не ушло владельцу) — от прибыли с услуги по одному заказу, >= 0. */
    public double workerPool(double profit) {
        double safeProfit = nonNegative(profit);
        return Math.max(0.0, safeProfit - ownerShare(safeProfit));
    }

    /**
     * Считает суммы принявшего и исполнителя от рабочей доли с учётом их режимов.
     * Суммы никогда не бывают отрицательными и при фиксированных выплатах не превышают пул.
     */
    public double[] splitPool(double pool) {
        double safePool = nonNegative(pool);
        if (safePool == 0.0) return new double[]{0.0, 0.0};

        boolean receiverFixed = receiver.mode == Mode.FIXED;
        boolean executorFixed = executor.mode == Mode.FIXED;

        if (receiverFixed && !executorFixed) {
            double receiverAmt = Math.min(nonNegative(receiver.fixedAmount), safePool);
            double executorAmt = Math.max(0.0, safePool - receiverAmt) * clampPercent(executor.percent) / 100.0;
            return new double[]{receiverAmt, executorAmt};
        } else if (executorFixed && !receiverFixed) {
            double executorAmt = Math.min(nonNegative(executor.fixedAmount), safePool);
            double receiverAmt = Math.max(0.0, safePool - executorAmt) * clampPercent(receiver.percent) / 100.0;
            return new double[]{receiverAmt, executorAmt};
        } else if (receiverFixed && executorFixed) {
            double receiverAmt = Math.min(nonNegative(receiver.fixedAmount), safePool);
            double executorAmt = Math.min(nonNegative(executor.fixedAmount), Math.max(0.0, safePool - receiverAmt));
            return new double[]{receiverAmt, executorAmt};
        } else {
            return new double[]{
                    safePool * clampPercent(receiver.percent) / 100.0,
                    safePool * clampPercent(executor.percent) / 100.0
            };
        }
    }

    /**
     * Считает суммарные выплаты по каждому сотруднику (id -> сумма) и общую долю владельца
     * для переданного списка заказов (с учётом запчастей). Если у заказа вручную
     * скорректированы начисления принявшему/исполнителю (receivedPayoutOverride /
     * completedPayoutOverride), используются эти значения вместо расчёта по формуле.
     */
    public Result calculate(Iterable<OrderWithItems> orders) {
        Map<Integer, Double> employeeTotals = new HashMap<>();
        double ownerTotal = 0;

        if (orders == null) return new Result(employeeTotals, 0);

        for (OrderWithItems owi : orders) {
            if (owi == null || owi.order == null) continue;
            double total = owi.getProfit();
            Integer receivedBy = owi.order.getReceivedByEmployeeId();
            Integer completedBy = owi.order.getCompletedByEmployeeId();

            if (receivedBy == null && completedBy == null) {
                // Сотрудники не назначены — вся положительная прибыль по заказу остаётся владельцу.
                ownerTotal += nonNegative(total);
                continue;
            }

            ownerTotal += ownerShare(total);

            Double receivedOverride = owi.order.getReceivedPayoutOverride();
            Double completedOverride = owi.order.getCompletedPayoutOverride();

            if (receivedOverride != null || completedOverride != null) {
                double pool = workerPool(total);
                if (receivedBy != null && completedBy != null && receivedBy.equals(completedBy)) {
                    double amount = receivedOverride != null ? nonNegative(receivedOverride) : pool;
                    addTo(employeeTotals, receivedBy, amount);
                } else {
                    double[] defaults = calculateDefaultSplit(receivedBy, completedBy, pool);
                    if (receivedBy != null) {
                        addTo(employeeTotals, receivedBy,
                                receivedOverride != null ? nonNegative(receivedOverride) : defaults[0]);
                    }
                    if (completedBy != null) {
                        addTo(employeeTotals, completedBy,
                                completedOverride != null ? nonNegative(completedOverride) : defaults[1]);
                    }
                }
                continue;
            }

            double pool = workerPool(total);

            if (receivedBy != null && completedBy != null && !receivedBy.equals(completedBy)) {
                double[] amounts = splitPool(pool);
                addTo(employeeTotals, receivedBy, amounts[0]);
                addTo(employeeTotals, completedBy, amounts[1]);
            } else if (receivedBy != null && receivedBy.equals(completedBy)) {
                // Один и тот же человек сделал всё сам — забирает всю рабочую долю целиком
                addTo(employeeTotals, receivedBy, pool);
            } else {
                boolean isReceiver = receivedBy != null;
                int sole = isReceiver ? receivedBy : completedBy;
                RoleConfig role = isReceiver ? receiver : executor;
                double amount = role.mode == Mode.FIXED
                        ? Math.min(nonNegative(role.fixedAmount), pool) : pool;
                addTo(employeeTotals, sole, amount);
            }
        }

        return new Result(employeeTotals, ownerTotal);
    }

    /**
     * Расчёт по умолчанию (без ручных корректировок) для одного заказа: сколько получил бы
     * принявший и исполнитель от рабочей доли {@code pool}.
     * Результат: {receivedByAmount, completedByAmount}.
     */
    public double[] calculateDefaultSplit(Integer receivedBy, Integer completedBy, double pool) {
        double safePool = nonNegative(pool);
        if (receivedBy != null && completedBy != null && !receivedBy.equals(completedBy)) {
            return splitPool(safePool);
        } else if (receivedBy != null && receivedBy.equals(completedBy)) {
            return new double[]{safePool, safePool};
        } else if (receivedBy != null) {
            double amount = receiver.mode == Mode.FIXED
                    ? Math.min(nonNegative(receiver.fixedAmount), safePool) : safePool;
            return new double[]{amount, 0};
        } else if (completedBy != null) {
            double amount = executor.mode == Mode.FIXED
                    ? Math.min(nonNegative(executor.fixedAmount), safePool) : safePool;
            return new double[]{0, amount};
        }
        return new double[]{0, 0};
    }

    /** Удобный расчёт по умолчанию для одного заказа (рабочая доля считается из его прибыли). */
    public double[] calculateDefaultSplitForOrder(OrderWithItems owi) {
        if (owi == null || owi.order == null) return new double[]{0, 0};
        double pool = workerPool(owi.getProfit());
        return calculateDefaultSplit(owi.order.getReceivedByEmployeeId(), owi.order.getCompletedByEmployeeId(), pool);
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
