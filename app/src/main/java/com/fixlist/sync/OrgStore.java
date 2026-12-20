package com.fixlist.sync;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fixlist.access.AccessUser;
import com.fixlist.access.Permission;
import com.fixlist.data.database.entity.Employee;

import java.util.List;

/**
 * Локальное хранилище состояния организации (Этап B) в {@code fixlist_settings}.
 * Хранит: id организации, роль на этом устройстве (owner/employee/none),
 * название организации и синхронизированные права сотрудника (для второго телефона).
 */
public final class OrgStore {

    public static final String ROLE_NONE = "none";
    public static final String ROLE_OWNER = "owner";
    public static final String ROLE_EMPLOYEE = "employee";

    private static final String KEY_ORG_ID = "org_id";
    private static final String KEY_ORG_ROLE = "org_role";
    private static final String KEY_ORG_NAME = "org_name";
    private static final String KEY_EMP_UUID = "org_employee_uuid";
    private static final String KEY_EMP_NAME = "org_employee_name";
    private static final String KEY_PERMISSIONS = "org_permissions";
    private static final String KEY_ACTIVE = "org_active";

    private OrgStore() {}

    /** Текущее состояние членства устройства в организации. */
    public static final class Membership {
        @NonNull public final String orgId;
        @NonNull public final String role;
        @NonNull public final String orgName;
        @NonNull public final String employeeUuid;
        @NonNull public final String employeeName;
        public final int permissions;
        public final boolean active;

        public Membership(@NonNull String orgId, @NonNull String role, @NonNull String orgName,
                          @NonNull String employeeUuid, @NonNull String employeeName,
                          int permissions, boolean active) {
            this.orgId = orgId;
            this.role = role;
            this.orgName = orgName;
            this.employeeUuid = employeeUuid;
            this.employeeName = employeeName;
            this.permissions = Permission.normalize(permissions);
            this.active = active;
        }

        public boolean isInOrg() {
            return !orgId.isEmpty() && !ROLE_NONE.equals(role);
        }

        public boolean isOwner() {
            return isInOrg() && ROLE_OWNER.equals(role);
        }

        public boolean isCloudEmployee() {
            return isInOrg() && ROLE_EMPLOYEE.equals(role);
        }
    }

    @NonNull
    public static Membership load(@Nullable SharedPreferences prefs) {
        if (prefs == null) {
            return new Membership("", ROLE_NONE, "", "", "", 0, false);
        }
        try {
            String orgId = safeStr(prefs.getString(KEY_ORG_ID, ""));
            String role = safeStr(prefs.getString(KEY_ORG_ROLE, ROLE_NONE));
            if (orgId.isEmpty()) role = ROLE_NONE;
            String orgName = safeStr(prefs.getString(KEY_ORG_NAME, ""));
            String empUuid = safeStr(prefs.getString(KEY_EMP_UUID, ""));
            String empName = safeStr(prefs.getString(KEY_EMP_NAME, ""));
            int perms = prefs.getInt(KEY_PERMISSIONS, 0);
            boolean active = prefs.getBoolean(KEY_ACTIVE, true);
            return new Membership(orgId, role, orgName, empUuid, empName, perms, active);
        } catch (ClassCastException e) {
            return new Membership("", ROLE_NONE, "", "", "", 0, false);
        }
    }

    public static void saveOwner(@Nullable SharedPreferences prefs, @NonNull String orgId, @Nullable String orgName) {
        if (prefs == null) return;
        prefs.edit()
                .putString(KEY_ORG_ID, orgId.trim())
                .putString(KEY_ORG_ROLE, ROLE_OWNER)
                .putString(KEY_ORG_NAME, safeStr(orgName))
                .putString(KEY_EMP_UUID, "")
                .putString(KEY_EMP_NAME, "")
                .putInt(KEY_PERMISSIONS, Permission.all())
                .putBoolean(KEY_ACTIVE, true)
                .apply();
    }

    public static void saveEmployee(@Nullable SharedPreferences prefs, @NonNull String orgId,
                                    @Nullable String orgName, @NonNull String employeeUuid,
                                    @Nullable String employeeName, int permissions, boolean active) {
        if (prefs == null) return;
        prefs.edit()
                .putString(KEY_ORG_ID, orgId.trim())
                .putString(KEY_ORG_ROLE, ROLE_EMPLOYEE)
                .putString(KEY_ORG_NAME, safeStr(orgName))
                .putString(KEY_EMP_UUID, employeeUuid.trim())
                .putString(KEY_EMP_NAME, safeStr(employeeName))
                .putInt(KEY_PERMISSIONS, Permission.normalize(permissions))
                .putBoolean(KEY_ACTIVE, active)
                .apply();
    }

    public static void updateEmployeeRights(@Nullable SharedPreferences prefs, int permissions, boolean active,
                                            @Nullable String employeeName) {
        if (prefs == null) return;
        Membership current = load(prefs);
        if (!current.isCloudEmployee()) return;
        saveEmployee(prefs, current.orgId, current.orgName, current.employeeUuid,
                employeeName != null && !employeeName.trim().isEmpty() ? employeeName : current.employeeName,
                permissions, active);
    }

    public static void clear(@Nullable SharedPreferences prefs) {
        if (prefs == null) return;
        prefs.edit()
                .remove(KEY_ORG_ID)
                .remove(KEY_ORG_ROLE)
                .remove(KEY_ORG_NAME)
                .remove(KEY_EMP_UUID)
                .remove(KEY_EMP_NAME)
                .remove(KEY_PERMISSIONS)
                .remove(KEY_ACTIVE)
                .apply();
    }

    public static boolean isCloudEmployee(@Nullable SharedPreferences prefs) {
        return load(prefs).isCloudEmployee();
    }

    /**
     * Строит {@link AccessUser} для сотрудника, присоединившегося к организации со своего телефона.
     * Находит его локальный {@code Employee.id} по {@code employeeUuid} (нужно для автоподстановки
     * «Кто принял» и учёта выплат). Если владелец отключил доступ ({@code active == false}),
     * маска прав сбрасывается в 0 (интерфейс блокируется).
     */
    @Nullable
    public static AccessUser resolveCloudEmployeeUser(@Nullable SharedPreferences prefs,
                                                      @Nullable List<Employee> localEmployees) {
        Membership m = load(prefs);
        if (!m.isCloudEmployee()) return null;

        int localId = 0;
        String displayName = m.employeeName;
        if (localEmployees != null && !m.employeeUuid.isEmpty()) {
            for (Employee e : localEmployees) {
                if (e != null && m.employeeUuid.equals(e.getUuid())) {
                    localId = e.getId();
                    if (e.getName() != null && !e.getName().trim().isEmpty()) {
                        displayName = e.getName().trim();
                    }
                    break;
                }
            }
        }
        int effectiveMask = m.active ? m.permissions : 0;
        return AccessUser.employee(localId, displayName, effectiveMask);
    }

    @NonNull
    private static String safeStr(@Nullable String s) {
        return s != null ? s.trim() : "";
    }
}
