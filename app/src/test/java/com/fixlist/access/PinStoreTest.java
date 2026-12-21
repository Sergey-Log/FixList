package com.fixlist.access;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.fixlist.data.database.entity.Employee;

import org.junit.Test;

public class PinStoreTest {

    @Test
    public void ownerPinIsStoredOnlyAsSaltedHash() {
        FakePrefs p = new FakePrefs();
        assertFalse(OwnerPinStore.hasPin(p));
        assertTrue(OwnerPinStore.setPin(p, "4821"));
        assertTrue(OwnerPinStore.hasPin(p));
        for (Object v : p.data.values()) assertFalse(String.valueOf(v).contains("4821"));
        assertTrue(OwnerPinStore.verify(p, "4821"));
        assertFalse(OwnerPinStore.verify(p, "1234"));
    }

    @Test
    public void invalidOwnerPinIsRejectedAndChangesNothing() {
        FakePrefs p = new FakePrefs();
        assertFalse(OwnerPinStore.setPin(p, "12"));
        assertFalse(OwnerPinStore.setPin(p, "abcd"));
        assertFalse(OwnerPinStore.hasPin(p));
        OwnerPinStore.setPin(p, "4821");
        assertFalse(OwnerPinStore.setPin(p, "x"));
        assertTrue(OwnerPinStore.verify(p, "4821"));
    }

    @Test
    public void changingOwnerPinReplacesTheOldOne() {
        FakePrefs p = new FakePrefs();
        OwnerPinStore.setPin(p, "4821");
        OwnerPinStore.setPin(p, "7777");
        assertFalse(OwnerPinStore.verify(p, "4821"));
        assertTrue(OwnerPinStore.verify(p, "7777"));
    }

    @Test
    public void clearingOwnerPinRemovesIt() {
        FakePrefs p = new FakePrefs();
        OwnerPinStore.setPin(p, "4821");
        OwnerPinStore.clear(p);
        assertFalse(OwnerPinStore.hasPin(p));
        assertFalse(OwnerPinStore.verify(p, "4821"));
    }

    @Test
    public void corruptedPrefsDoNotCrash() {
        FakePrefs p = new FakePrefs();
        p.data.put("owner_pin_hash", 42);
        p.data.put("owner_pin_salt", 42);
        assertFalse(OwnerPinStore.hasPin(p));
        assertFalse(OwnerPinStore.verify(p, "4821"));
    }

    @Test
    public void employeePinRoundTrip() {
        Employee e = new Employee("Анна", Employee.ROLE_EMPLOYEE);
        assertFalse(EmployeePins.hasPin(e));
        assertFalse(EmployeePins.verify(e, "4821"));
        assertTrue(EmployeePins.setPin(e, "4821"));
        assertTrue(EmployeePins.hasPin(e));
        assertTrue(EmployeePins.verify(e, "4821"));
        assertFalse(EmployeePins.verify(e, "0000"));
        assertFalse(e.getPinHash().contains("4821"));
    }

    @Test
    public void employeeInvalidPinIsRejected() {
        Employee e = new Employee("Анна", Employee.ROLE_EMPLOYEE);
        assertFalse(EmployeePins.setPin(e, "12"));
        assertNull(e.getPinHash());
        assertNull(e.getPinSalt());
    }

    @Test
    public void employeePinCanBeResetAndCleared() {
        Employee e = new Employee("Анна", Employee.ROLE_EMPLOYEE);
        EmployeePins.setPin(e, "4821");
        String firstSalt = e.getPinSalt();
        EmployeePins.setPin(e, "1111");
        assertFalse(firstSalt.equals(e.getPinSalt()));
        assertFalse(EmployeePins.verify(e, "4821"));
        assertTrue(EmployeePins.verify(e, "1111"));
        EmployeePins.clear(e);
        assertFalse(EmployeePins.hasPin(e));
        assertFalse(EmployeePins.verify(e, "1111"));
    }

    @Test
    public void storedMaskDefaultsToNothing() {
        Employee e = new Employee("Анна", Employee.ROLE_EMPLOYEE);
        assertEquals(0, e.getPermissions());
        assertFalse(e.isAppAccess());
    }

    @Test
    public void ownerPinHashAndSaltCanBeReadAndRestoredOnAnotherDevice() {
        FakePrefs phoneA = new FakePrefs();
        assertNull(OwnerPinStore.getHash(phoneA));
        assertNull(OwnerPinStore.getSalt(phoneA));
        assertTrue(OwnerPinStore.setPin(phoneA, "5930"));

        String hash = OwnerPinStore.getHash(phoneA);
        String salt = OwnerPinStore.getSalt(phoneA);
        assertTrue(hash != null && !hash.isEmpty());
        assertTrue(salt != null && !salt.isEmpty());
        assertFalse(hash.contains("5930"));

        FakePrefs phoneB = new FakePrefs();
        assertTrue(OwnerPinStore.restoreHash(phoneB, hash, salt));
        assertTrue(OwnerPinStore.hasPin(phoneB));
        assertTrue(OwnerPinStore.verify(phoneB, "5930"));
        assertFalse(OwnerPinStore.verify(phoneB, "0000"));

        // Пустые значения не затирают существующий PIN
        assertFalse(OwnerPinStore.restoreHash(phoneB, null, salt));
        assertFalse(OwnerPinStore.restoreHash(phoneB, hash, "   "));
        assertTrue(OwnerPinStore.verify(phoneB, "5930"));
    }
}
