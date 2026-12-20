package com.fixlist.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.fixlist.access.AccessUser;
import com.fixlist.access.FakePrefs;
import com.fixlist.access.Permission;
import com.fixlist.data.database.entity.Employee;

import org.junit.Test;

import java.util.Collections;

public class OrgStoreAndInviteTest {

    @Test
    public void inviteCodeGeneratesValidFormattedCode() {
        String code = InviteCode.generate();
        assertEquals(InviteCode.CODE_LENGTH, code.length());
        assertTrue(InviteCode.isValid(code));
        String display = InviteCode.formatForDisplay(code);
        assertEquals(9, display.length());
        assertEquals('-', display.charAt(4));
        assertEquals(code, InviteCode.normalize(display.toLowerCase()));
    }

    @Test
    public void inviteCodeRejectsInvalidLengthAndAmbiguousChars() {
        assertFalse(InviteCode.isValid(""));
        assertFalse(InviteCode.isValid("ABCD"));
        assertFalse(InviteCode.isValid("ABCD-EFG0")); // '0' запрещён
        assertFalse(InviteCode.isValid("ABCD-EFGO")); // 'O' запрещён
        assertFalse(InviteCode.isValid("ABCD-EFG1")); // '1' запрещён
        assertTrue(InviteCode.isValid("  k7m9 - p4x2 "));
    }

    @Test
    public void inviteExpiryCheck() {
        assertTrue(InviteCode.isExpired(1000L, 1001L));
        assertFalse(InviteCode.isExpired(1000L, 1000L));
        assertTrue(InviteCode.isExpired(0L, 100L));
    }

    @Test
    public void orgStoreSavesOwnerAndEmployeeAndClears() {
        FakePrefs prefs = new FakePrefs();
        assertFalse(OrgStore.load(prefs).isInOrg());

        OrgStore.saveOwner(prefs, "uid-owner", "Сервис Про");
        OrgStore.Membership owner = OrgStore.load(prefs);
        assertTrue(owner.isInOrg());
        assertTrue(owner.isOwner());
        assertFalse(owner.isCloudEmployee());
        assertEquals("uid-owner", owner.orgId);
        assertEquals("Сервис Про", owner.orgName);

        int mask = Permission.ORDERS_VIEW.mask() | Permission.ORDERS_CREATE.mask();
        OrgStore.saveEmployee(prefs, "uid-owner", "Сервис Про", "emp-uuid-1", "Анна", mask, true);
        OrgStore.Membership emp = OrgStore.load(prefs);
        assertTrue(emp.isCloudEmployee());
        assertFalse(emp.isOwner());
        assertEquals("emp-uuid-1", emp.employeeUuid);
        assertEquals(Permission.normalize(mask), emp.permissions);
        assertTrue(emp.active);

        OrgStore.clear(prefs);
        assertFalse(OrgStore.load(prefs).isInOrg());
    }

    @Test
    public void resolveCloudEmployeeMatchesLocalEmployeeAndRespectsActiveFlag() {
        FakePrefs prefs = new FakePrefs();
        assertNull(OrgStore.resolveCloudEmployeeUser(prefs, Collections.emptyList()));

        int mask = Permission.ORDERS_VIEW.mask() | Permission.STOCK_VIEW.mask();
        OrgStore.saveEmployee(prefs, "org-1", "Сервис", "emp-u1", "Анна", mask, true);

        Employee local = new Employee("Анна Петрова", Employee.ROLE_EMPLOYEE);
        local.setId(7);
        local.setUuid("emp-u1");

        AccessUser user = OrgStore.resolveCloudEmployeeUser(prefs, Collections.singletonList(local));
        assertNotNull(user);
        assertFalse(user.owner);
        assertEquals(7, user.id);
        assertEquals("Анна Петрова", user.name);
        assertTrue(user.can(Permission.ORDERS_VIEW));
        assertTrue(user.can(Permission.STOCK_VIEW));
        assertFalse(user.can(Permission.CASH_VIEW));

        // Владелец отозвал доступ (active = false) -> все права обнуляются
        OrgStore.updateEmployeeRights(prefs, mask, false, null);
        AccessUser revoked = OrgStore.resolveCloudEmployeeUser(prefs, Collections.singletonList(local));
        assertNotNull(revoked);
        assertFalse(revoked.can(Permission.ORDERS_VIEW));
        assertFalse(revoked.can(Permission.STOCK_VIEW));
    }
}
