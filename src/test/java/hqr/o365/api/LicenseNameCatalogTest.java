package hqr.o365.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LicenseNameCatalogTest {

    @Test
    void resolvesOfficialNameAndFallback() {
        assertEquals("Microsoft 365 E3", LicenseNameCatalog.name("SPE_E3", "fallback"));
        assertEquals("Office 365 E3 for students", LicenseNameCatalog.name("ENTERPRISEPACK_STUDENT", "fallback"));
        assertEquals("fallback", LicenseNameCatalog.name("NOT_A_REAL_SKU", "fallback"));
        assertEquals("NOT_A_REAL_SKU", LicenseNameCatalog.name("NOT_A_REAL_SKU", null));
    }

    @Test
    void resolvesKnownSkuIdsWhenPartNumberIsMissing() {
        assertEquals("Office 365 E3 for students",
                LicenseNameCatalog.nameById("8fc2205d-4e51-4401-97f0-5c89ef1aafbb", ""));
        assertEquals("E3", LicenseNameCatalog.codeById("8fc2205d-4e51-4401-97f0-5c89ef1aafbb", ""));
    }

    @Test
    void keepsShortCodesForKnownFamilies() {
        assertEquals("E3", LicenseNameCatalog.code("ENTERPRISEPACK"));
        assertEquals("E5", LicenseNameCatalog.code("SPE_E5"));
        assertEquals("A3", LicenseNameCatalog.code("M365EDU_A3_STUDENT"));
        assertEquals("CUSTOM_SKU", LicenseNameCatalog.code("CUSTOM_SKU"));
    }
}
