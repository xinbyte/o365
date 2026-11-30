package hqr.o365.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import hqr.o365.graph.GraphException;

class TenantAdminServiceTest {

    @Test
    void parsesAadOauthErrorAndStripsTraceId() {
        TenantAdminService service = new TenantAdminService();
        String payload = "{\"error\":\"invalid_client\",\"error_description\":\"AADSTS7000215: Invalid client secret provided. Trace ID: abc-123 Correlation ID: def-456\"}";
        String result = ReflectionTestUtils.invokeMethod(
                service,
                "credentialFailure",
                new GraphException(401, "AUTH_FAILED", payload));

        assertEquals("invalid_client: The client secret is invalid.", result);
        assertFalse(result.contains("Trace ID"));
        assertFalse(result.contains("Correlation ID"));
    }

    @Test
    void parsesNestedGraphErrorObject() {
        TenantAdminService service = new TenantAdminService();
        String payload = "{\"error\":{\"code\":\"Authorization_RequestDenied\",\"message\":\"Insufficient privileges to complete the operation.\"}}";
        String result = ReflectionTestUtils.invokeMethod(
                service,
                "credentialFailure",
                new GraphException(403, "FORBIDDEN", payload));

        assertTrue(result.startsWith("Authorization_RequestDenied:"));
        assertTrue(result.contains("Microsoft Graph denied the request"));
    }

    @Test
    void handlesPlainNonJsonErrorMessage() {
        TenantAdminService service = new TenantAdminService();
        String result = ReflectionTestUtils.invokeMethod(
                service,
                "credentialFailure",
                new GraphException(502, "UPSTREAM", "upstream gateway timeout"));

        assertEquals("upstream gateway timeout", result);
    }
}
