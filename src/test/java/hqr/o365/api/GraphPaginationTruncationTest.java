package hqr.o365.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphTokenService;

class GraphPaginationTruncationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void graphClientMarksTruncatedWhenNextLinkRemainsAfterMaxPages() throws Exception {
        GraphClient client = spy(new GraphClient(mock(GraphTokenService.class)));
        ReflectionTestUtils.setField(client, "graphBaseUrl", "https://graph.microsoft.com/v1.0");
        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setTenantId("t-1");

        JsonNode page1 = MAPPER.readTree("{\"value\":[{\"id\":\"1\"}],\"@odata.nextLink\":\"https://graph.microsoft.com/v1.0/domains?$skiptoken=p2\"}");
        JsonNode page2 = MAPPER.readTree("{\"value\":[{\"id\":\"2\"}],\"@odata.nextLink\":\"https://graph.microsoft.com/v1.0/domains?$skiptoken=p3\"}");
        JsonNode page3 = MAPPER.readTree("{\"value\":[{\"id\":\"3\"}]}");

        doReturn(page1).when(client).getUrl(eq(tenant), eq("https://graph.microsoft.com/v1.0/domains"), eq(false));
        doReturn(page2).when(client).getUrl(eq(tenant), eq("https://graph.microsoft.com/v1.0/domains?$skiptoken=p2"), eq(false));
        doReturn(page3).when(client).getUrl(eq(tenant), eq("https://graph.microsoft.com/v1.0/domains?$skiptoken=p3"), eq(false));

        GraphClient.PageResult truncated = client.getAllPagesResult(tenant, "/domains", null, false, 2);
        assertEquals(2, truncated.getItems().size());
        assertTrue(truncated.isTruncated());

        GraphClient.PageResult complete = client.getAllPagesResult(tenant, "/domains", null, false, 3);
        assertEquals(3, complete.getItems().size());
        assertFalse(complete.isTruncated());
    }

    @Test
    @SuppressWarnings("unchecked")
    void domainsAndLicensesExposeTruncatedMetaFlag() throws Exception {
        GraphTenantDirectoryService svc = new GraphTenantDirectoryService();
        TaOfficeInfoRepo tenantRepo = mock(TaOfficeInfoRepo.class);
        TaMasterCdRepo masterRepo = mock(TaMasterCdRepo.class);
        GraphClient graph = mock(GraphClient.class);

        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setSeqNo(1);
        tenant.setTenantId("t-1");
        tenant.setRemarks("demo");

        when(tenantRepo.findById(1)).thenReturn(Optional.of(tenant));
        when(masterRepo.findById(anyString())).thenReturn(Optional.empty());

        JsonNode dom = MAPPER.readTree("{\"id\":\"example.com\",\"isVerified\":true,\"isDefault\":true}");
        when(graph.getAllPagesResult(eq(tenant), eq("/domains"), anyMap(), anyBoolean(), anyInt()))
                .thenReturn(new GraphClient.PageResult(Collections.singletonList(dom), true));
        when(graph.get(eq(tenant), anyString(), any(), anyBoolean()))
                .thenReturn(MAPPER.readTree("{\"value\":[]}"));

        JsonNode sku = MAPPER.readTree("{\"skuId\":\"sku-1\",\"skuPartNumber\":\"ENTERPRISEPACK\",\"capabilityStatus\":\"Enabled\",\"consumedUnits\":1,\"prepaidUnits\":{\"enabled\":5}}");
        when(graph.getAllPagesResult(eq(tenant), eq("/subscribedSkus"), anyMap(), anyBoolean(), anyInt()))
                .thenReturn(new GraphClient.PageResult(Collections.singletonList(sku), true));

        ReflectionTestUtils.setField(svc, "tenantRepo", tenantRepo);
        ReflectionTestUtils.setField(svc, "masterRepo", masterRepo);
        ReflectionTestUtils.setField(svc, "graph", graph);
        ReflectionTestUtils.setField(svc, "cloudflareInspector", new CloudflareDomainInspector());

        try {
            Map<String, Object> domainsRes = svc.domains(1);
            Map<String, Object> domainsMeta = (Map<String, Object>) domainsRes.get("meta");
            assertEquals(Boolean.TRUE, domainsMeta.get("truncated"));

            Map<String, Object> licRes = svc.licenses(1);
            Map<String, Object> licMeta = (Map<String, Object>) licRes.get("meta");
            assertEquals(Boolean.TRUE, licMeta.get("truncated"));
        } finally {
            svc.shutdown();
        }
    }

    @Test
    void cloudflareCacheEnforcesCapacityBound() {
        CloudflareDomainInspector inspector = new CloudflareDomainInspector();
        long now = System.currentTimeMillis();
        for (int i = 0; i < 600; i++) {
            inspector.cacheZone("zone-" + i + ".example", now + 300_000L, now);
        }
        assertTrue(inspector.cacheSize() <= 512, "cloudflareCache exceeded max size: " + inspector.cacheSize());
    }

    @Test
    void cloudflareCacheEnforcesCapacityBoundConcurrently() {
        CloudflareDomainInspector inspector = new CloudflareDomainInspector();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            long now = System.currentTimeMillis();
            List<CompletableFuture<Void>> futures = new ArrayList<CompletableFuture<Void>>();
            for (int t = 0; t < 8; t++) {
                final int threadId = t;
                futures.add(CompletableFuture.runAsync(() -> {
                    for (int i = 0; i < 200; i++) {
                        inspector.cacheZone("t" + threadId + "-z" + i + ".example", now + 300_000L, now);
                        assertTrue(inspector.cacheSize() <= 512, "Exceeded cap under concurrency: " + inspector.cacheSize());
                    }
                }, pool));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
            assertTrue(inspector.cacheSize() <= 512, "Final size exceeded cap: " + inspector.cacheSize());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void deleteUserRetriesOn403UsingConfiguredZeroDelay() {
        GraphTenantDirectoryService svc = new GraphTenantDirectoryService();
        TaOfficeInfoRepo tenantRepo = mock(TaOfficeInfoRepo.class);
        TaMasterCdRepo masterRepo = mock(TaMasterCdRepo.class);
        GraphClient graph = mock(GraphClient.class);
        when(masterRepo.findById(anyString())).thenReturn(Optional.empty());

        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setSeqNo(1);
        tenant.setTenantId("t-1");
        when(tenantRepo.findById(1)).thenReturn(Optional.of(tenant));

        doThrow(new GraphException(403, "FORBIDDEN", "propagation delay"))
                .doNothing()
                .when(graph).delete(tenant, "/users/user-1");

        ReflectionTestUtils.setField(svc, "tenantRepo", tenantRepo);
        ReflectionTestUtils.setField(svc, "masterRepo", masterRepo);
        ReflectionTestUtils.setField(svc, "graph", graph);
        svc.setDeleteUserRetryDelayMs(0L);

        try {
            svc.deleteUser(1, "user-1");
            verify(graph, times(2)).delete(tenant, "/users/user-1");
        } finally {
            svc.shutdown();
        }
    }
}
