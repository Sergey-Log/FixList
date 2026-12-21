package com.fixlist.access;

import com.fixlist.data.database.entity.Employee;

import java.util.ArrayList;
import java.util.List;

/**
 * Правила входа и включения прав.
 * <ul>
 *   <li>Пока ни у одного сотрудника нет доступа в приложение, права не действуют: приложение работает
 *       как раньше от имени владельца. PIN владельца в этом режиме необязателен.</li>
 *   <li>Как только доступ выдан хотя бы одному сотруднику, для входа в профиль нужен PIN,
 *       а у владельца PIN должен быть задан (иначе любой выбрал бы «Владелец»).</li>
 *   <li>Если PIN владельца задан, он нужен для входа и смены профиля даже без сотрудников.
 *       Последний вошедший профиль запоминается в {@link SessionStore} до смены или блокировки.</li>
 * </ul>
 */
public final class AccessPolicy {

    /** Позиции вкладок в {@code ViewPager2} главного экрана. */
    public static final int TAB_WAREHOUSE = 0;
    public static final int TAB_ORDERS = 1;
    public static final int TAB_CLIENTS = 2;

    private AccessPolicy() {}

    /** Сотрудники, которым разрешён вход в приложение. */
    public static List<Employee> loginCandidates(List<Employee> employees) {
        List<Employee> result = new ArrayList<>();
        if (employees == null) return result;
        for (Employee e : employees) {
            if (e.isAppAccess()) result.add(e);
        }
        return result;
    }

    /** Действуют ли права: есть хотя бы один сотрудник с доступом в приложение. */
    public static boolean isEnforced(List<Employee> employees) {
        return !loginCandidates(employees).isEmpty();
    }

    /** Нужно ли показывать вход при запуске. */
    public static boolean isLoginRequired(boolean ownerHasPin, List<Employee> employees) {
        return ownerHasPin || isEnforced(employees);
    }

    /** Права действуют, а PIN владельца не задан: его нужно задать, прежде чем продолжить. */
    public static boolean needsOwnerPinSetup(boolean ownerHasPin, List<Employee> employees) {
        return isEnforced(employees) && !ownerHasPin;
    }

    /** Доступ сотруднику можно включить только при заданном PIN владельца. */
    public static boolean canEnableAppAccess(boolean ownerHasPin) {
        return ownerHasPin;
    }

    /** Убрать PIN владельца можно, пока нет сотрудников с доступом в приложение. */
    public static boolean canRemoveOwnerPin(List<Employee> employees) {
        return !isEnforced(employees);
    }

    /** Пользователь для сотрудника: права берутся из сохранённой маски. */
    public static AccessUser userFor(Employee e) {
        return AccessUser.employee(e.getId(), e.getName(), e.getPermissions());
    }

    /**
     * Восстанавливает пользователя по сохранённому id из {@link SessionStore}.
     * Возвращает null, если сессии нет, владелец обязан сначала задать PIN,
     * либо сотрудник удалён, лишён доступа или остался без PIN.
     */
    public static AccessUser resolveSession(int savedUserId, boolean ownerHasPin,
                                            List<Employee> employees, String ownerName) {
        if (savedUserId == SessionStore.NO_SESSION) return null;
        if (savedUserId == AccessUser.OWNER_ID) {
            if (needsOwnerPinSetup(ownerHasPin, employees)) return null;
            return AccessUser.owner(ownerName);
        }
        if (employees == null || savedUserId < 0) return null;
        for (Employee e : employees) {
            if (e != null && e.getId() == savedUserId) {
                if (e.isAppAccess() && EmployeePins.hasPin(e)) {
                    return userFor(e);
                }
                return null;
            }
        }
        return null;
    }

    /** Доступна ли вкладка главного экрана (0 = склад, 1 = заказы, 2 = клиенты) для пользователя. */
    public static boolean isTabAllowed(AccessUser user, int position) {
        if (user == null) return false;
        switch (position) {
            case TAB_WAREHOUSE: return user.can(Permission.STOCK_VIEW);
            case TAB_ORDERS:    return user.can(Permission.ORDERS_VIEW);
            case TAB_CLIENTS:   return user.can(Permission.CLIENTS_VIEW);
            default:            return false;
        }
    }

    /**
     * Доступна ли вкладка главного экрана с учётом прав пользователя и флага {@code useStock}
     * активного профиля бизнеса. При {@code useStock == false} вкладка «Склад» скрыта даже у владельца.
     */
    public static boolean isTabAllowed(AccessUser user, int position, boolean useStock) {
        if (position == TAB_WAREHOUSE && !useStock) return false;
        return isTabAllowed(user, position);
    }

    /**
     * Первая доступная вкладка для перехода: приоритет «Заказы», затем «Склад», затем «Клиенты».
     * Возвращает -1, если пользователю не открыт ни один раздел.
     */
    public static int firstAllowedTab(AccessUser user) {
        return firstAllowedTab(user, true);
    }

    /**
     * Первая доступная вкладка с учётом флага {@code useStock} активного профиля.
     * Возвращает -1, если пользователю не открыт ни один раздел.
     */
    public static int firstAllowedTab(AccessUser user, boolean useStock) {
        if (isTabAllowed(user, TAB_ORDERS, useStock)) return TAB_ORDERS;
        if (isTabAllowed(user, TAB_WAREHOUSE, useStock)) return TAB_WAREHOUSE;
        if (isTabAllowed(user, TAB_CLIENTS, useStock)) return TAB_CLIENTS;
        return -1;
    }

    /** Открыты ли пользователю все три вкладки (тогда можно свободно листать свайпом). */
    public static boolean allTabsAllowed(AccessUser user) {
        return allTabsAllowed(user, true);
    }

    /** Открыты ли все три вкладки с учётом флага {@code useStock} (если склад отключён, свайп запрещён). */
    public static boolean allTabsAllowed(AccessUser user, boolean useStock) {
        return isTabAllowed(user, TAB_WAREHOUSE, useStock)
                && isTabAllowed(user, TAB_ORDERS, useStock)
                && isTabAllowed(user, TAB_CLIENTS, useStock);
    }
}
