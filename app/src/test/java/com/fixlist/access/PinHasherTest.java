package com.fixlist.access;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PinHasherTest {

    @Test
    public void pinMustBeFourToSixDigits() {
        assertTrue(PinHasher.isValidPin("1234"));
        assertTrue(PinHasher.isValidPin("123456"));
        assertTrue(PinHasher.isValidPin("0000"));
        assertFalse(PinHasher.isValidPin("123"));
        assertFalse(PinHasher.isValidPin("1234567"));
        assertFalse(PinHasher.isValidPin("12a4"));
        assertFalse(PinHasher.isValidPin("12 4"));
        assertFalse(PinHasher.isValidPin(""));
        assertFalse(PinHasher.isValidPin(null));
        assertFalse(PinHasher.isValidPin("١٢٣٤"));   // арабские цифры не принимаются
    }

    @Test
    public void correctPinVerifiesAndWrongPinDoesNot() {
        String salt = PinHasher.newSalt();
        String hash = PinHasher.hash("4821", salt);
        assertTrue(PinHasher.verify("4821", hash, salt));
        assertFalse(PinHasher.verify("4822", hash, salt));
        assertFalse(PinHasher.verify("", hash, salt));
        assertFalse(PinHasher.verify("48210", hash, salt));
    }

    @Test
    public void plainPinIsNeverPartOfTheStoredValue() {
        String salt = PinHasher.newSalt();
        String hash = PinHasher.hash("4821", salt);
        assertFalse(hash.contains("4821"));
        assertFalse(salt.contains("4821"));
        assertTrue(hash.startsWith("pbkdf2$20000$"));
    }

    @Test
    public void saltIsRandomSoSamePinGivesDifferentHashes() {
        String s1 = PinHasher.newSalt();
        String s2 = PinHasher.newSalt();
        assertFalse(s1.equals(s2));
        assertEquals(32, s1.length());   // 16 байт в hex
        assertFalse(PinHasher.hash("4821", s1).equals(PinHasher.hash("4821", s2)));
    }

    @Test
    public void sameSaltAndPinGiveSameHash() {
        String salt = PinHasher.newSalt();
        assertEquals(PinHasher.hash("4821", salt), PinHasher.hash("4821", salt));
    }

    @Test
    public void hashWithOtherSaltDoesNotVerify() {
        String salt = PinHasher.newSalt();
        String hash = PinHasher.hash("4821", salt);
        assertFalse(PinHasher.verify("4821", hash, PinHasher.newSalt()));
    }

    @Test
    public void corruptedStoredDataIsRejectedWithoutExceptions() {
        String salt = PinHasher.newSalt();
        String hash = PinHasher.hash("4821", salt);
        assertFalse(PinHasher.verify("4821", null, salt));
        assertFalse(PinHasher.verify("4821", hash, null));
        assertFalse(PinHasher.verify(null, hash, salt));
        assertFalse(PinHasher.verify("4821", "мусор", salt));
        assertFalse(PinHasher.verify("4821", "md5$1$abcd", salt));
        assertFalse(PinHasher.verify("4821", "pbkdf2$x$abcd", salt));
        assertFalse(PinHasher.verify("4821", "pbkdf2$0$abcd", salt));
        assertFalse(PinHasher.verify("4821", "pbkdf2$20000$zz", salt));
        assertFalse(PinHasher.verify("4821", hash, "xyz"));
        assertFalse(PinHasher.verify("4821", hash, "abc"));   // нечётная длина hex
    }

    @Test
    public void iterationCountIsReadFromTheStoredHash() {
        String salt = PinHasher.newSalt();
        String hash = PinHasher.hash("4821", salt);
        String[] parts = hash.split("\\$");
        assertEquals(3, parts.length);
        // хэш, записанный с другим числом итераций, с этим PIN не совпадёт
        assertFalse(PinHasher.verify("4821", "pbkdf2$1$" + parts[2], salt));
    }
}
