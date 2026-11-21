package hqr.o365.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import hqr.o365.config.EncryptedStringConverter;
import hqr.o365.config.SameOriginFilter;
import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.StepUpFilter;
import hqr.o365.config.VaultLockedException;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphInputValidator;
import hqr.o365.service.WxLoginApprovalService;

class SecurityHardeningTest {

    @Test
    void envelopeEncryptionUnlockAndPasswordRewrapLifecycle() {
        SecretCryptoService crypto = new SecretCryptoService();
        assertFalse(crypto.isUnlocked());

        // 1. Initialize DEK wrapped by initial admin password
        String wrappedV1 = crypto.initializeAndWrap("InitialAdmin#2026");
        assertTrue(crypto.isUnlocked());
        assertTrue(wrappedV1.startsWith(SecretCryptoService.DEK_PREFIX));

        String encrypted = crypto.encrypt("super-secret-client-value");
        assertTrue(crypto.isEncrypted(encrypted));
        assertNotEquals("super-secret-client-value", encrypted);
        assertEquals("super-secret-client-value", crypto.decrypt(encrypted));
        // Backward compatibility for legacy plaintext values
        assertEquals("legacy-plain", crypto.decrypt("legacy-plain"));

        // 2. Simulate container restart (vault locked)
        crypto.lock();
        assertFalse(crypto.isUnlocked());
        assertThrows(VaultLockedException.class, () -> crypto.decrypt(encrypted));

        // 3. Wrong password cannot unlock DEK
        assertThrows(IllegalStateException.class, () -> crypto.unlockWithPassword(wrappedV1, "WrongPassword#1"));
        assertFalse(crypto.isUnlocked());

        // 4. Correct password unlocks DEK and decrypts previously stored ciphertext
        crypto.unlockWithPassword(wrappedV1, "InitialAdmin#2026");
        assertTrue(crypto.isUnlocked());
        assertEquals("super-secret-client-value", crypto.decrypt(encrypted));

        // 5. Changing admin password atomically re-wraps DEK without re-encrypting data rows
        String wrappedV2 = crypto.rewrapDek(wrappedV1, "InitialAdmin#2026", "RotatedAdmin#2027");
        crypto.lock();
        assertThrows(IllegalStateException.class, () -> crypto.unlockWithPassword(wrappedV2, "InitialAdmin#2026"));
        crypto.unlockWithPassword(wrappedV2, "RotatedAdmin#2027");
        assertEquals("super-secret-client-value", crypto.decrypt(encrypted));
    }

    @Test
    void encryptedStringConverterRoundTripsAndPreservesLockedCiphertext() {
        SecretCryptoService crypto = new SecretCryptoService();
        crypto.initializeAndWrap("InitialAdmin#2026");
        EncryptedStringConverter converter = new EncryptedStringConverter();

        String ciphertext = converter.convertToDatabaseColumn("converter-secret");
        assertTrue(ciphertext.startsWith(SecretCryptoService.DATA_PREFIX));
        assertEquals("converter-secret", converter.convertToEntityAttribute(ciphertext));
        assertEquals(ciphertext, converter.convertToDatabaseColumn(ciphertext));

        crypto.lock();
        assertEquals(ciphertext, converter.convertToEntityAttribute(ciphertext));
    }

    @Test
    void envelopeEncryptionRefusesToReplaceAnActiveDek() {
        SecretCryptoService crypto = new SecretCryptoService();
        assertFalse(crypto.isUnlocked());
        crypto.initializeAndWrap("InitialAdmin#2026");
        assertThrows(IllegalStateException.class, () -> crypto.initializeAndWrap("AnotherAdmin#2026"));
        assertTrue(crypto.isUnlocked());
    }

    @Test
    void graphInputValidatorRejectsPathTraversalAndInjection() {
        assertEquals("62e90394-69f5-4237-9190-012177145e10",
                GraphInputValidator.validateTenantId("62e90394-69f5-4237-9190-012177145e10"));
        assertEquals("contoso.onmicrosoft.com",
                GraphInputValidator.validateTenantId("contoso.onmicrosoft.com"));
        assertThrows(GraphException.class, () -> GraphInputValidator.validateTenantId("../evil"));
        assertThrows(GraphException.class, () -> GraphInputValidator.validateTenantId("foo@attacker.com"));
        assertThrows(GraphException.class, () -> GraphInputValidator.validateDomain("evil.com/../../users"));
        assertThrows(GraphException.class, () -> GraphInputValidator.validatePathSegment("../admin", "userId"));
        assertThrows(GraphException.class, () -> GraphInputValidator.validatePathSegment("user?filter=1", "userId"));
        assertEquals("62e90394-69f5-4237-9190-012177145e10",
                GraphInputValidator.validateUuid("62e90394-69f5-4237-9190-012177145e10", "roleId"));
        assertThrows(GraphException.class, () -> GraphInputValidator.validateUuid("not-a-uuid", "roleId"));
        assertEquals("/users/$count", GraphInputValidator.validateGraphPath("/users/$count"));
        assertThrows(GraphException.class, () -> GraphInputValidator.validateGraphPath("/users/../applications"));
        assertThrows(GraphException.class, () -> GraphInputValidator.validateGraphPath("/users?x=1"));
    }

    @Test
    void sameOriginFilterEnforcesSchemeHostAndPort() throws Exception {
        SameOriginFilter filter = new SameOriginFilter();

        MockHttpServletRequest okReq = new MockHttpServletRequest("POST", "/api/v1/tenants/1/users");
        okReq.setScheme("https");
        okReq.setServerName("admin.example.com");
        okReq.setServerPort(443);
        okReq.addHeader("Origin", "https://admin.example.com");
        MockHttpServletResponse okResp = new MockHttpServletResponse();
        filter.doFilter(okReq, okResp, new MockFilterChain());
        assertEquals(200, okResp.getStatus());

        MockHttpServletRequest schemeReq = new MockHttpServletRequest("POST", "/api/v1/tenants/1/users");
        schemeReq.setScheme("https");
        schemeReq.setServerName("admin.example.com");
        schemeReq.setServerPort(443);
        schemeReq.addHeader("Origin", "http://admin.example.com");
        MockHttpServletResponse schemeResp = new MockHttpServletResponse();
        filter.doFilter(schemeReq, schemeResp, new MockFilterChain());
        assertEquals(403, schemeResp.getStatus());

        MockHttpServletRequest portReq = new MockHttpServletRequest("POST", "/api/v1/tenants/1/users");
        portReq.setScheme("http");
        portReq.setServerName("localhost");
        portReq.setServerPort(9527);
        portReq.addHeader("Origin", "http://localhost:8080");
        MockHttpServletResponse portResp = new MockHttpServletResponse();
        filter.doFilter(portReq, portResp, new MockFilterChain());
        assertEquals(403, portResp.getStatus());

        MockHttpServletRequest xfhReq = new MockHttpServletRequest("POST", "/api/v1/tenants/1/users");
        xfhReq.setScheme("http");
        xfhReq.setServerName("localhost");
        xfhReq.setServerPort(9527);
        xfhReq.addHeader("X-Forwarded-Host", "evil.example.com");
        xfhReq.addHeader("Origin", "http://evil.example.com:9527");
        MockHttpServletResponse xfhResp = new MockHttpServletResponse();
        filter.doFilter(xfhReq, xfhResp, new MockFilterChain());
        assertEquals(403, xfhResp.getStatus());
    }

    @Test
    void stepUpFilterBlocksJobRetryWithoutRecentReauth() throws Exception {
        StepUpFilter filter = new StepUpFilter();
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/jobs/job-123/retry");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, new MockFilterChain());
        assertEquals(403, resp.getStatus());
        assertTrue(resp.getContentAsString().contains("STEP_UP_REQUIRED"));
    }

    @Test
    void stepUpFilterBlocksV1ImportWithoutRecentReauth() throws Exception {
        StepUpFilter filter = new StepUpFilter();
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/tenants/import/v1");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        filter.doFilter(req, resp, new MockFilterChain());
        assertEquals(403, resp.getStatus());
        assertTrue(resp.getContentAsString().contains("STEP_UP_REQUIRED"));
    }

    @Test
    void wxLoginApprovalIsolatesConcurrentChallenges() {
        WxLoginApprovalService service = new WxLoginApprovalService();
        WxLoginApprovalService.PendingApproval c1 = service.createChallenge("admin1", "10.0.0.1");
        WxLoginApprovalService.PendingApproval c2 = service.createChallenge("admin2", "10.0.0.2");
        assertFalse(service.resolveReply("Y"));
        assertTrue(service.resolveReply("Y " + c2.getCode()));
        assertTrue(service.awaitDecision(c2, 1));
        assertTrue(service.resolveReply("N " + c1.getCode()));
        assertFalse(service.awaitDecision(c1, 1));
    }
}
