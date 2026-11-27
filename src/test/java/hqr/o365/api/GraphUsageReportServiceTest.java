package hqr.o365.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;

class GraphUsageReportServiceTest {

    private GraphUsageReportService buildService(int tenantCount) {
        GraphUsageReportService service = new GraphUsageReportService();
        TaOfficeInfoRepo repo = mock(TaOfficeInfoRepo.class);
        GraphClient graph = mock(GraphClient.class);

        List<TaOfficeInfo> tenants = new ArrayList<TaOfficeInfo>();
        for (int i = 1; i <= tenantCount; i++) {
            TaOfficeInfo t = new TaOfficeInfo();
            t.setSeqNo(i);
            t.setTenantId("tenant-" + i);
            t.setArchived(false);
            tenants.add(t);
        }
        when(repo.findAll()).thenReturn(tenants);
        when(graph.getText(any(TaOfficeInfo.class), anyString(), any())).thenAnswer(inv -> {
            Thread.sleep(30);
            String path = inv.getArgument(1, String.class);
            if (path.contains("MailboxUsageDetail")) {
                return "User Principal Name,Storage Used (Byte),Prohibit Send/Receive Quota (Byte),Item Count\n"
                        + "u1@example.com,1024,4096,10\n";
            }
            if (path.contains("OneDriveUsageAccountDetail")) {
                return "Owner Principal Name,Storage Used (Byte),Storage Allocated (Byte),File Count,Active File Count\n"
                        + "u1@example.com,2048,8192,5,2\n";
            }
            return "Site URL,Storage Used (Byte),Storage Allocated (Byte),File Count,Active File Count\n"
                    + "https://contoso.sharepoint.com,4096,16384,8,4\n";
        });

        ReflectionTestUtils.setField(service, "tenantRepo", repo);
        ReflectionTestUtils.setField(service, "graph", graph);
        return service;
    }

    @Test
    @SuppressWarnings("unchecked")
    void portfolioWithSixActiveTenantsDoesNotDeadlockReportPool() {
        GraphUsageReportService service = buildService(6);
        try {
            Map<String, Object> result = Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), service::portfolio);
            assertNotNull(result);
            Map<String, Object> data = (Map<String, Object>) result.get("data");
            assertEquals(6, data.get("tenants"));
            Map<String, Object> mailbox = (Map<String, Object>) data.get("mailbox");
            assertEquals(Boolean.TRUE, mailbox.get("available"));
            assertEquals(6, mailbox.get("reports"));
            assertEquals(6L * 1024L, ((Number) mailbox.get("storageBytes")).longValue());
        } finally {
            service.shutdown();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void concurrentPortfolioCallsDoNotStarveOrDeadlock() {
        GraphUsageReportService service = buildService(6);
        ExecutorService callers = Executors.newFixedThreadPool(4);
        try {
            Assertions.assertTimeoutPreemptively(Duration.ofSeconds(8), () -> {
                List<CompletableFuture<Map<String, Object>>> calls = new ArrayList<CompletableFuture<Map<String, Object>>>();
                for (int i = 0; i < 4; i++) {
                    calls.add(CompletableFuture.supplyAsync(service::portfolio, callers));
                }
                for (CompletableFuture<Map<String, Object>> c : calls) {
                    Map<String, Object> data = (Map<String, Object>) c.join().get("data");
                    assertEquals(6, data.get("tenants"));
                }
            });
        } finally {
            callers.shutdownNow();
            service.shutdown();
        }
    }
}
