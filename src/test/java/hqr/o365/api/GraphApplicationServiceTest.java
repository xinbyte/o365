package hqr.o365.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Collections;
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
    private static final String CONFIGURED_APP_ID = "11111111-2222-3333-4444-555555555555";
    private static final String OTHER_APP_ID = "66666666-7777-8888-9999-000000000000";
    private static final String OBJ_ID = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
    private static final String KEY_ID = "ffffffff-1111-2222-3333-444444444444";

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
    @SuppressWarnings("unchecked")
    void createApplicationReturnsRootLevelInitialSecret() throws Exception {
        GraphApplicationService svc = new GraphApplicationService();
        GraphClient graph = mock(GraphClient.class);
        ReflectionTestUtils.setField(svc, "graph", graph);

        TaOfficeInfo tenant = new TaOfficeInfo();
        when(graph.post(eq(tenant), eq("/applications"), any()))
                .thenReturn(MAPPER.readTree("{\"id\":\"" + OBJ_ID + "\",\"appId\":\"" + OTHER_APP_ID + "\",\"displayName\":\"My App\"}"));
        when(graph.post(eq(tenant), eq("/applications/" + OBJ_ID + "/addPassword"), any()))
                .thenReturn(MAPPER.readTree("{\"keyId\":\"" + KEY_ID + "\",\"secretText\":\"s3cr3t-value\",\"endDateTime\":\"2099-12-31T06:30:23.9074306Z\"}"));

        Map<String, Object> result = svc.createApplication(tenant, Collections.singletonMap("displayName", "My App"));
        Map<String, Object> data = (Map<String, Object>) result.get("data");

        assertEquals(OBJ_ID, data.get("objectId"));
        assertEquals(OTHER_APP_ID, data.get("appId"));
        assertEquals("My App", data.get("displayName"));
        assertEquals(KEY_ID, data.get("keyId"));
        assertEquals("s3cr3t-value", data.get("secretText"));
        assertEquals("2099-12-31T06:30:23.9074306Z", data.get("endDateTime"));
    }

    @Test
    void deleteApplicationRejectsConfiguredTenantApplication() {
        GraphApplicationService svc = new GraphApplicationService();
        GraphClient graph = mock(GraphClient.class);
        ReflectionTestUtils.setField(svc, "graph", graph);

        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setAppId(CONFIGURED_APP_ID);

        GraphException ex = assertThrows(GraphException.class,
                () -> svc.deleteApplication(tenant, CONFIGURED_APP_ID));
        assertEquals(400, ex.getStatus());
        assertEquals("CONFIGURED_APP_PROTECTED", ex.getCode());
        verify(graph, never()).delete(any(), anyString());
    }

    @Test
    void deleteApplicationSecretRejectsConfiguredTenantApplication() {
        GraphApplicationService svc = new GraphApplicationService();
        GraphClient graph = mock(GraphClient.class);
        ReflectionTestUtils.setField(svc, "graph", graph);

        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setAppId(CONFIGURED_APP_ID);

        GraphException ex = assertThrows(GraphException.class,
                () -> svc.deleteApplicationSecret(tenant, CONFIGURED_APP_ID, KEY_ID));
        assertEquals(400, ex.getStatus());
        assertEquals("CONFIGURED_APP_PROTECTED", ex.getCode());
        verify(graph, never()).post(any(), anyString(), any());
    }

    @Test
    void deleteNonConfiguredApplicationDeletesViaGraph() throws Exception {
        GraphApplicationService svc = new GraphApplicationService();
        GraphClient graph = mock(GraphClient.class);
        GraphTokenService tokenService = mock(GraphTokenService.class);
        TaOfficeInfoRepo repo = mock(TaOfficeInfoRepo.class);

        ReflectionTestUtils.setField(svc, "graph", graph);
        ReflectionTestUtils.setField(svc, "tokenService", tokenService);
        ReflectionTestUtils.setField(svc, "tenantRepo", repo);

        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setAppId(CONFIGURED_APP_ID);

        when(graph.get(eq(tenant), eq("/applications"), anyMap(), anyBoolean()))
                .thenReturn(MAPPER.readTree("{\"value\":[{\"id\":\"" + OBJ_ID + "\",\"appId\":\"" + OTHER_APP_ID + "\"}]}"));

        svc.deleteApplication(tenant, OTHER_APP_ID);

        verify(graph).delete(tenant, "/applications/" + OBJ_ID);
    }
}
