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
}
