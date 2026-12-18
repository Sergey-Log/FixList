package com.fixlist.access;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

public class PermissionTest {

    @Test
    public void elevenPermissionsWithUniqueBits() {
        assertEquals(11, Permission.values().length);
        Set<Integer> masks = new HashSet<>();
        for (Permission p : Permission.values()) {
            assertEquals(1, Integer.bitCount(p.mask()));
            assertTrue(masks.add(p.mask()));
        }
    }

    @Test
    public void allContainsEveryPermission() {
        int all = Permission.all();
        assertEquals(11, Integer.bitCount(all));
        for (Permission p : Permission.values()) assertTrue(Permission.has(all, p));
    }

    @Test
    public void editRightsRequireTheirViewRight() {
        assertEquals(Permission.ORDERS_VIEW, Permission.ORDERS_CREATE.requires());
        assertEquals(Permission.ORDERS_VIEW, Permission.ORDERS_EDIT.requires());
        assertEquals(Permission.STOCK_VIEW, Permission.STOCK_EDIT.requires());
        assertEquals(Permission.CASH_VIEW, Permission.CASH_EDIT.requires());
        assertEquals(Permission.CLIENTS_VIEW, Permission.CLIENTS_EDIT.requires());
        assertNull(Permission.REPORTS.requires());
        assertNull(Permission.PAYOUTS_VIEW.requires());
    }

    @Test
    public void normalizeAddsMissingViewAndDropsUnknownBits() {
        int mask = Permission.normalize(Permission.STOCK_EDIT.mask());
        assertTrue(Permission.has(mask, Permission.STOCK_VIEW));
        assertTrue(Permission.has(mask, Permission.STOCK_EDIT));
        assertEquals(Permission.all(), Permission.normalize(-1));
        assertEquals(0, Permission.normalize(0));
        assertEquals(0, Permission.normalize(1 << 20));
    }

    @Test
    public void grantAlsoGrantsWhatTheRightNeeds() {
        int mask = Permission.grant(0, Permission.CASH_EDIT);
        assertTrue(Permission.has(mask, Permission.CASH_VIEW));
        assertTrue(Permission.has(mask, Permission.CASH_EDIT));
        assertFalse(Permission.has(mask, Permission.STOCK_VIEW));
    }

    @Test
    public void revokingViewRevokesDependentEditRights() {
        int mask = Permission.grant(0, Permission.ORDERS_EDIT);
        mask = Permission.grant(mask, Permission.ORDERS_CREATE);
        mask = Permission.revoke(mask, Permission.ORDERS_VIEW);
        assertEquals(0, mask);
    }

    @Test
    public void revokingEditKeepsView() {
        int mask = Permission.grant(0, Permission.CLIENTS_EDIT);
        mask = Permission.revoke(mask, Permission.CLIENTS_EDIT);
        assertTrue(Permission.has(mask, Permission.CLIENTS_VIEW));
        assertFalse(Permission.has(mask, Permission.CLIENTS_EDIT));
    }

    @Test
    public void independentRightsDoNotAffectEachOther() {
        int mask = Permission.grant(0, Permission.REPORTS);
        mask = Permission.grant(mask, Permission.PAYOUTS_VIEW);
        mask = Permission.revoke(mask, Permission.REPORTS);
        assertTrue(Permission.has(mask, Permission.PAYOUTS_VIEW));
        assertFalse(Permission.has(mask, Permission.REPORTS));
    }

    @Test
    public void templatesAreConsistentAndDirectorHasEverything() {
        for (PermissionTemplate t : PermissionTemplate.values()) {
            assertEquals(Permission.normalize(t.mask()), t.mask());
        }
        assertEquals(Permission.all(), PermissionTemplate.DIRECTOR.mask());
        assertTrue(Permission.has(PermissionTemplate.RECEIVER.mask(), Permission.ORDERS_CREATE));
        assertFalse(Permission.has(PermissionTemplate.EXECUTOR.mask(), Permission.ORDERS_CREATE));
        assertTrue(Permission.has(PermissionTemplate.EXECUTOR.mask(), Permission.ORDERS_EDIT));
        assertTrue(Permission.has(PermissionTemplate.MANAGER.mask(), Permission.STOCK_EDIT));
        assertFalse(Permission.has(PermissionTemplate.MANAGER.mask(), Permission.ORDERS_EDIT));
        assertFalse(Permission.has(PermissionTemplate.RECEIVER.mask(), Permission.PAYOUTS_VIEW));
    }

    @Test
    public void newAccessDefaultIsOrdersAndClients() {
        int mask = PermissionTemplate.defaultForNewAccess();
        assertTrue(Permission.has(mask, Permission.ORDERS_VIEW));
        assertTrue(Permission.has(mask, Permission.ORDERS_CREATE));
        assertTrue(Permission.has(mask, Permission.ORDERS_EDIT));
        assertTrue(Permission.has(mask, Permission.CLIENTS_VIEW));
        assertFalse(Permission.has(mask, Permission.PAYOUTS_VIEW));
        assertFalse(Permission.has(mask, Permission.CASH_VIEW));
    }
}
