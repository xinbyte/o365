package hqr.o365.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.dao.TaAppRptRepo;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaAppRpt;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphTokenService;

class ScanAppStatusServiceForOneTest {

    @Test
    void tokenFailureDoesNotDeleteExistingTenantReport() {
        ScanAppStatusServiceForOne service = new ScanAppStatusServiceForOne();
        TaOfficeInfoRepo toi = mock(TaOfficeInfoRepo.class);
        TaAppRptRepo tar = mock(TaAppRptRepo.class);
        GraphTokenService graphTokenService = mock(GraphTokenService.class);
        GraphClient graphClient = mock(GraphClient.class);
        TaMasterCdRepo tmc = mock(TaMasterCdRepo.class);
        SecretCryptoService crypto = mock(SecretCryptoService.class);

        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setSeqNo(1);
        tenant.setTenantId("t-1");
        tenant.setAppId("a-1");
        tenant.setSecretId("s-1");
        tenant.setRemarks("demo");

        when(crypto.isUnlocked()).thenReturn(true);
        when(toi.findById(1)).thenReturn(Optional.of(tenant));
        when(graphTokenService.getToken(tenant)).thenThrow(new GraphException(401, "TENANT_TOKEN_FAILED", "bad secret"));

        ReflectionTestUtils.setField(service, "toi", toi);
        ReflectionTestUtils.setField(service, "tar", tar);
        ReflectionTestUtils.setField(service, "graphTokenService", graphTokenService);
        ReflectionTestUtils.setField(service, "graphClient", graphClient);
        ReflectionTestUtils.setField(service, "tmc", tmc);
        ReflectionTestUtils.setField(service, "crypto", crypto);

        GraphException ex = assertThrows(GraphException.class, () -> service.execute("1"));
        assertEquals(401, ex.getStatus());
        assertEquals("TENANT_TOKEN_FAILED", ex.getCode());
        verify(tar, never()).deleteByTenantId(anyString());
        verify(tar, never()).saveAndFlush(any(TaAppRpt.class));
    }
}
