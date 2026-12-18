package com.fixlist.access;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.fixlist.data.database.entity.Employee;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SessionStoreTest {

    private Employee active;
    private Employee withoutAccess;
    private Employee withoutPin;

    @Before
    public void setUp() {
        active = new Employee("Анна", Employee.ROLE_EMPLOYEE);
        active.setId(5);
        active.setAppAccess(true);
        active.setPermissions(Permission.ORDERS_VIEW.mask() | Permission.ORDERS_CREATE.mask());
        EmployeePins.setPin(active, "4821");

        withoutAccess = new Employee("Пётр", Employee.ROLE_EMPLOYEE);
        withoutAccess.setId(6);
        withoutAccess.setAppAccess(false);
        EmployeePins.setPin(withoutAccess, "1111");

        withoutPin = new Employee("Олег", Employee.ROLE_EMPLOYEE);
        withoutPin.setId(7);
        withoutPin.setAppAccess(true);
    }

    private static List<Employee> list(Employee... items) {
        List<Employee> result = new ArrayList<>();
        Collections.addAll(result, items);
        return result;
    }

    @Test
    public void saveLoadAndClearSession() {
        FakePrefs prefs = new FakePrefs();
        assertEquals(SessionStore.NO_SESSION, SessionStore.getSavedUserId(prefs));

        SessionStore.save(prefs, AccessUser.owner("Владелец"));
        assertEquals(AccessUser.OWNER_ID, SessionStore.getSavedUserId(prefs));

        SessionStore.save(prefs, AccessPolicy.userFor(active));
        assertEquals(5, SessionStore.getSavedUserId(prefs));

        SessionStore.clear(prefs);
        assertEquals(SessionStore.NO_SESSION, SessionStore.getSavedUserId(prefs));

        SessionStore.save(prefs, AccessUser.owner("Владелец"));
        SessionStore.save(prefs, null);
        assertEquals(SessionStore.NO_SESSION, SessionStore.getSavedUserId(prefs));
    }

    @Test
    public void corruptedSessionPrefDoesNotCrash() {
        FakePrefs prefs = new FakePrefs();
        prefs.data.put("access_session_user_id", "bad_value");
        assertEquals(SessionStore.NO_SESSION, SessionStore.getSavedUserId(prefs));
        assertEquals(SessionStore.NO_SESSION, SessionStore.getSavedUserId(null));
    }

    @Test
    public void resolveSessionReturnsNullWhenNoSession() {
        assertNull(AccessPolicy.resolveSession(SessionStore.NO_SESSION, true, list(active), "Владелец"));
    }

    @Test
    public void resolveSessionRestoresOwnerWhenValid() {
        AccessUser restored = AccessPolicy.resolveSession(AccessUser.OWNER_ID, true, list(active), "Владелец");
        assertNotNull(restored);
        assertTrue(restored.owner);
        assertEquals(AccessUser.OWNER_ID, restored.id);
        assertEquals("Владелец", restored.name);
    }

    @Test
    public void resolveSessionRejectsOwnerWhenPinSetupIsRequired() {
        assertNull(AccessPolicy.resolveSession(AccessUser.OWNER_ID, false, list(active), "Владелец"));
    }

    @Test
    public void resolveSessionRestoresActiveEmployeeWithPin() {
        AccessUser restored = AccessPolicy.resolveSession(5, true, list(active, withoutAccess, withoutPin), "Владелец");
        assertNotNull(restored);
        assertFalse(restored.owner);
        assertEquals(5, restored.id);
        assertEquals("Анна", restored.name);
        assertTrue(restored.can(Permission.ORDERS_CREATE));
        assertFalse(restored.can(Permission.CASH_VIEW));
    }

    @Test
    public void resolveSessionRejectsEmployeeWithoutAccessOrPinOrMissing() {
        List<Employee> employees = list(active, withoutAccess, withoutPin);
        assertNull(AccessPolicy.resolveSession(6, true, employees, "Владелец"));
        assertNull(AccessPolicy.resolveSession(7, true, employees, "Владелец"));
        assertNull(AccessPolicy.resolveSession(99, true, employees, "Владелец"));
        assertNull(AccessPolicy.resolveSession(5, true, null, "Владелец"));
    }
}
