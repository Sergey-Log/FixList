package com.fixlist.access;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.fixlist.data.database.entity.Employee;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class AccessPolicyTest {

    private Employee withAccess;
    private Employee withoutAccess;

    @Before
    public void setUp() {
        AccessManager.reset();
        withAccess = new Employee("Анна", Employee.ROLE_EMPLOYEE);
        withAccess.setId(1);
        withAccess.setAppAccess(true);
        withAccess.setPermissions(Permission.ORDERS_VIEW.mask());
        withoutAccess = new Employee("Пётр", Employee.ROLE_EMPLOYEE);
        withoutAccess.setId(2);
    }

    private static List<Employee> list(Employee... e) {
        List<Employee> l = new ArrayList<>();
        Collections.addAll(l, e);
        return l;
    }

    @Test
    public void rightsAreNotEnforcedWithoutEmployeesWithAppAccess() {
        assertFalse(AccessPolicy.isEnforced(null));
        assertFalse(AccessPolicy.isEnforced(list()));
        assertFalse(AccessPolicy.isEnforced(list(withoutAccess)));
        assertTrue(AccessPolicy.isEnforced(list(withoutAccess, withAccess)));
    }

    @Test
    public void loginCandidatesAreOnlyEmployeesWithAppAccess() {
        List<Employee> c = AccessPolicy.loginCandidates(list(withoutAccess, withAccess));
        assertEquals(1, c.size());
        assertEquals("Анна", c.get(0).getName());
        assertTrue(AccessPolicy.loginCandidates(null).isEmpty());
    }

    @Test
    public void loginIsRequiredWhenOwnerHasPinOrEmployeesHaveAccess() {
        assertFalse(AccessPolicy.isLoginRequired(false, list(withoutAccess)));
        assertTrue(AccessPolicy.isLoginRequired(true, list()));
        assertTrue(AccessPolicy.isLoginRequired(false, list(withAccess)));
        assertTrue(AccessPolicy.isLoginRequired(true, list(withAccess)));
    }

    @Test
    public void ownerPinMustBeSetOnceRightsAreEnforced() {
        assertTrue(AccessPolicy.needsOwnerPinSetup(false, list(withAccess)));
        assertFalse(AccessPolicy.needsOwnerPinSetup(true, list(withAccess)));
        assertFalse(AccessPolicy.needsOwnerPinSetup(false, list(withoutAccess)));
    }

    @Test
    public void accessCanBeEnabledOnlyWithOwnerPin() {
        assertFalse(AccessPolicy.canEnableAppAccess(false));
        assertTrue(AccessPolicy.canEnableAppAccess(true));
    }

    @Test
    public void ownerPinCanBeRemovedOnlyWhileNobodyHasAppAccess() {
        assertTrue(AccessPolicy.canRemoveOwnerPin(list(withoutAccess)));
        assertFalse(AccessPolicy.canRemoveOwnerPin(list(withAccess)));
    }

    @Test
    public void employeeUserTakesRightsFromStoredMask() {
        AccessUser u = AccessPolicy.userFor(withAccess);
        assertEquals(1, u.id);
        assertFalse(u.owner);
        assertTrue(u.can(Permission.ORDERS_VIEW));
        assertFalse(u.can(Permission.ORDERS_EDIT));
        assertFalse(u.can(Permission.PAYOUTS_VIEW));
        assertFalse(u.canManageAccess());
    }

    @Test
    public void storedMaskWithEditButNoViewIsRepaired() {
        withAccess.setPermissions(Permission.STOCK_EDIT.mask());
        assertTrue(AccessPolicy.userFor(withAccess).can(Permission.STOCK_VIEW));
    }

    @Test
    public void ownerCanEverythingAndManagesAccess() {
        AccessUser owner = AccessUser.owner("Владелец");
        for (Permission p : Permission.values()) assertTrue(owner.can(p));
        assertTrue(owner.canManageAccess());
        assertEquals(AccessUser.OWNER_ID, owner.id);
    }

    @Test
    public void accessManagerStartsAsOwnerNotLoggedInAndTracksCurrentUser() {
        assertTrue(AccessManager.isOwner());
        assertFalse(AccessManager.isLoggedIn());
        assertTrue(AccessManager.can(Permission.CASH_EDIT));

        AccessManager.setCurrent(AccessPolicy.userFor(withAccess));
        assertTrue(AccessManager.isLoggedIn());
        assertFalse(AccessManager.isOwner());
        assertTrue(AccessManager.can(Permission.ORDERS_VIEW));
        assertFalse(AccessManager.can(Permission.CASH_EDIT));
        assertEquals("Анна", AccessManager.current().name);

        AccessManager.reset();
        assertTrue(AccessManager.isOwner());
        assertFalse(AccessManager.isLoggedIn());
        assertNull(AccessManager.current().name);
    }

    @Test
    public void tabPermissionsMatchViewRightsAndPriority() {
        AccessUser owner = AccessUser.owner("Владелец");
        assertTrue(AccessPolicy.allTabsAllowed(owner));
        assertEquals(AccessPolicy.TAB_ORDERS, AccessPolicy.firstAllowedTab(owner));

        AccessUser stockOnly = AccessUser.employee(1, "Склад", Permission.STOCK_VIEW.mask());
        assertFalse(AccessPolicy.allTabsAllowed(stockOnly));
        assertTrue(AccessPolicy.isTabAllowed(stockOnly, AccessPolicy.TAB_WAREHOUSE));
        assertFalse(AccessPolicy.isTabAllowed(stockOnly, AccessPolicy.TAB_ORDERS));
        assertFalse(AccessPolicy.isTabAllowed(stockOnly, AccessPolicy.TAB_CLIENTS));
        assertEquals(AccessPolicy.TAB_WAREHOUSE, AccessPolicy.firstAllowedTab(stockOnly));

        AccessUser clientsOnly = AccessUser.employee(2, "Клиенты", Permission.CLIENTS_VIEW.mask());
        assertEquals(AccessPolicy.TAB_CLIENTS, AccessPolicy.firstAllowedTab(clientsOnly));

        AccessUser noTabs = AccessUser.employee(3, "Пустой", Permission.REPORTS.mask());
        assertEquals(-1, AccessPolicy.firstAllowedTab(noTabs));
        assertFalse(AccessPolicy.isTabAllowed(null, AccessPolicy.TAB_ORDERS));
        assertEquals(-1, AccessPolicy.firstAllowedTab(null));
    }

    @Test
    public void disabledStockHidesWarehouseTabEvenForOwner() {
        AccessUser owner = AccessUser.owner("Владелец");
        assertFalse(AccessPolicy.isTabAllowed(owner, AccessPolicy.TAB_WAREHOUSE, false));
        assertTrue(AccessPolicy.isTabAllowed(owner, AccessPolicy.TAB_ORDERS, false));
        assertTrue(AccessPolicy.isTabAllowed(owner, AccessPolicy.TAB_CLIENTS, false));
        assertFalse(AccessPolicy.allTabsAllowed(owner, false));
        assertEquals(AccessPolicy.TAB_ORDERS, AccessPolicy.firstAllowedTab(owner, false));

        AccessUser stockOnly = AccessUser.employee(1, "Склад", Permission.STOCK_VIEW.mask());
        assertFalse(AccessPolicy.isTabAllowed(stockOnly, AccessPolicy.TAB_WAREHOUSE, false));
        assertEquals(-1, AccessPolicy.firstAllowedTab(stockOnly, false));

        AccessUser stockAndClients = AccessUser.employee(
                2, "Кладовщик", Permission.STOCK_VIEW.mask() | Permission.CLIENTS_VIEW.mask());
        assertEquals(AccessPolicy.TAB_CLIENTS, AccessPolicy.firstAllowedTab(stockAndClients, false));
        assertEquals(AccessPolicy.TAB_WAREHOUSE, AccessPolicy.firstAllowedTab(stockAndClients, true));
    }
}
