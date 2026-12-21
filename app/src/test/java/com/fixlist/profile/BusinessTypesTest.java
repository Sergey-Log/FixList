package com.fixlist.profile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BusinessTypesTest {

    @Test
    public void supportedKeysStayAsIs() {
        assertEquals("mobile_repair", BusinessTypes.normalize("mobile_repair"));
        assertEquals("auto_service", BusinessTypes.normalize("auto_service"));
    }

    @Test
    public void removedTypesBecomeRepair() {
        assertEquals("mobile_repair", BusinessTypes.normalize("laundry"));
        assertEquals("mobile_repair", BusinessTypes.normalize("tailoring"));
        assertEquals("mobile_repair", BusinessTypes.normalize("electrical"));
        assertEquals("mobile_repair", BusinessTypes.normalize("plumbing"));
    }

    @Test
    public void emptyAndGarbageBecomeRepair() {
        assertEquals("mobile_repair", BusinessTypes.normalize(null));
        assertEquals("mobile_repair", BusinessTypes.normalize(""));
        assertEquals("mobile_repair", BusinessTypes.normalize("   "));
        assertEquals("mobile_repair", BusinessTypes.normalize("что-то странное"));
    }

    @Test
    public void surroundingSpacesAreIgnored() {
        assertEquals("auto_service", BusinessTypes.normalize("  auto_service "));
    }

    @Test
    public void isSupportedOnlyForTwoKeys() {
        assertTrue(BusinessTypes.isSupported("mobile_repair"));
        assertTrue(BusinessTypes.isSupported("auto_service"));
        assertFalse(BusinessTypes.isSupported("laundry"));
        assertFalse(BusinessTypes.isSupported(null));
    }

    @Test
    public void customIdsAreRecognizedAndPreservedByNormalize() {
        String id = BusinessTypes.newCustomId();
        assertTrue(id.startsWith("c_"));
        assertEquals(10, id.length());
        assertTrue(BusinessTypes.isCustomId(id));
        assertFalse(BusinessTypes.isBuiltin(id));
        assertTrue(BusinessTypes.isValidId(id));
        assertTrue(BusinessTypes.isSupported(id));
        assertEquals(id, BusinessTypes.normalize(id));
        assertEquals(id, BusinessTypes.normalize("  " + id + "  "));

        String another = BusinessTypes.newCustomId();
        assertFalse(id.equals(another));
    }

    @Test
    public void invalidCustomIdsAreRejected() {
        assertFalse(BusinessTypes.isCustomId(null));
        assertFalse(BusinessTypes.isCustomId(""));
        assertFalse(BusinessTypes.isCustomId("c_"));
        assertFalse(BusinessTypes.isCustomId("c_ABCDEF12"));
        assertFalse(BusinessTypes.isCustomId("c_abc-123"));
        assertFalse(BusinessTypes.isCustomId("c_12345678901234567")); // > 16 символов
        assertFalse(BusinessTypes.isCustomId("u_12345678"));
        assertEquals("mobile_repair", BusinessTypes.normalize("c_"));
        assertEquals("mobile_repair", BusinessTypes.normalize("c_BAD!"));
    }

    @Test
    public void isBuiltinOnlyForBuiltins() {
        assertTrue(BusinessTypes.isBuiltin("mobile_repair"));
        assertTrue(BusinessTypes.isBuiltin("auto_service"));
        assertFalse(BusinessTypes.isBuiltin("c_ab12cd34"));
        assertFalse(BusinessTypes.isBuiltin("laundry"));
        assertFalse(BusinessTypes.isBuiltin(null));
    }
}
