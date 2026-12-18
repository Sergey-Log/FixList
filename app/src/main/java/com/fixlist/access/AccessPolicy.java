package com.fixlist.access;

import com.fixlist.data.database.entity.Employee;

import java.util.ArrayList;
import java.util.List;

/**
 * Правила входа и включения прав.
 * <ul>
 *   <li>Пока ни у одного сотрудника нет доступа в приложение, права не действуют: приложение работает
 *       как раньше от имени владельца. PIN владельца в этом режиме необязателен.</li>
 *   <li>Как только доступ выдан хотя бы одному сотруднику, при запуске нужно выбрать пользователя
 *       и ввести PIN, а у владельца PIN должен быть задан (иначе любой выбрал бы «Владелец»).</li>
 *   <li>Если PIN владельца задан, он спрашивается при запуске и тогда, когда сотрудников нет.</li>
 * </ul>
 */
public final class AccessPolicy {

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
}
