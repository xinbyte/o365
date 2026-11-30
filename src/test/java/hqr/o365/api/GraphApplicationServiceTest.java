package hqr.o365.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphTokenService;

class GraphApplicationServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String APP_ID = "11111111-2222-3333-4444-555555555555";
    private static final String OBJ_ID = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

    @Test
    void secretFromAppPicksLatestCredentialEndDate() throws Exception {
        GraphApplicationService svc = new GraphApplicationService();
        String sooner = OffsetDateTime.now().plusDays(10).toString();
        String later = OffsetDateTime.now().plusDays(120).toString();
        JsonNode app = MAPPER.readTree("{\"passwordCredentials\":[{\"endDateTime\":\"" + sooner + "\"},{\"endDateTime\":\"" + later + "\"}]}");

        GraphApplicationService.SecretInfo info = svc.secretFromApp(app);
        assertTrue(info.known);
        assertTrue(info.days >= 118 && info.days <= 121);
        assertEquals(later, info.endDate);
    }

    @Test
    void secretFromAppHandlesMissingCredentials() throws Exception {
        GraphApplicationService svc = new GraphApplicationService();
        JsonNode app = MAPPER.readTree("{\"passwordCredentials\":[]}");

        GraphApplicationService.SecretInfo info = svc.secretFromApp(app);
        assertTrue(info.known);
        assertEquals(-1, info.days);
    }

    @Test
    void createApplicationRejectsBlankDisplayName() {
        GraphApplicationService svc = new GraphApplicationService();
        TaOfficeInfo tenant = new TaOfficeInfo();
        GraphException ex = assertThrows(GraphException.class,
                () -> svc.createApplication(tenant, Collections.singletonMap("displayName", "   ")));
        assertEquals(400, ex.getStatus());
        assertEquals("INVALID_APP_NAME", ex.getCode());
    }

    @Test
    void deleteConfiguredApplicationInvalidatesCachedToken() throws Exception {
        GraphApplicationService svc = new GraphApplicationService();
        GraphClient graph = mock(GraphClient.class);
        GraphTokenService tokenService = mock(GraphTokenService.class);
        TaOfficeInfoRepo repo = mock(TaOfficeInfoRepo.class);

        ReflectionTestUtils.setField(svc, "graph", graph);
        ReflectionTestUtils.setField(svc, "tokenService", tokenService);
        ReflectionTestUtils.setField(svc, "tenantRepo", repo);

        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setAppId(APP_ID);

        when(graph.get(eq(tenant), eq("/applications"), anyMap(), anyBoolean()))
                .thenReturn(MAPPER.readTree("{\"value\":[{\"id\":\"" + OBJ_ID + "\",\"appId\":\"" + APP_ID + "\"}]}"));

        svc.deleteApplication(tenant, APP_ID);

        verify(graph).delete(tenant, "/applications/" + OBJ_ID);
        verify(tokenService).invalidate(tenant);
        assertFalse(APP_ID.isEmpty());
    }
}
