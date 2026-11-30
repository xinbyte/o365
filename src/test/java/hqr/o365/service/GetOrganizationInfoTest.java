package hqr.o365.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphException;

class GetOrganizationInfoTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void usesCustomUsageLocationWhenEnabled() {
        TaMasterCdRepo repo = mock(TaMasterCdRepo.class);
        GraphClient graph = mock(GraphClient.class);

        TaMasterCd ind = new TaMasterCd();
        ind.setKeyTy("CUSTOM_USAGE_LOCATION_IND");
        ind.setCd("Y");
        TaMasterCd loc = new TaMasterCd();
        loc.setKeyTy("DEFAULT_USAGE_LOCATION");
        loc.setCd("SG");

        when(repo.findById("CUSTOM_USAGE_LOCATION_IND")).thenReturn(Optional.of(ind));
        when(repo.findById("DEFAULT_USAGE_LOCATION")).thenReturn(Optional.of(loc));

        GetOrganizationInfo service = new GetOrganizationInfo();
        ReflectionTestUtils.setField(service, "tmc", repo);
        ReflectionTestUtils.setField(service, "graphClient", graph);

        assertEquals("SG", service.getUsageLocation(new TaOfficeInfo()));
        verify(graph, never()).get(any(), eq("/organization"), anyMap(), anyBoolean());
    }

    @Test
    void queriesOrganizationCountryLetterCodeViaGraphClient() throws Exception {
        TaMasterCdRepo repo = mock(TaMasterCdRepo.class);
        GraphClient graph = mock(GraphClient.class);
        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setSeqNo(1);

        TaMasterCd ind = new TaMasterCd();
        ind.setKeyTy("CUSTOM_USAGE_LOCATION_IND");
        ind.setCd("N");
        when(repo.findById("CUSTOM_USAGE_LOCATION_IND")).thenReturn(Optional.of(ind));
        when(graph.get(eq(tenant), eq("/organization"), anyMap(), eq(false)))
                .thenReturn(mapper.readTree("{\"value\":[{\"countryLetterCode\":\"JP\"}]}"));

        GetOrganizationInfo service = new GetOrganizationInfo();
        ReflectionTestUtils.setField(service, "tmc", repo);
        ReflectionTestUtils.setField(service, "graphClient", graph);

        assertEquals("JP", service.getUsageLocation(tenant));
    }

    @Test
    void fallsBackToUsWhenGraphCallFails() {
        TaMasterCdRepo repo = mock(TaMasterCdRepo.class);
        GraphClient graph = mock(GraphClient.class);
        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setSeqNo(2);

        TaMasterCd ind = new TaMasterCd();
        ind.setKeyTy("CUSTOM_USAGE_LOCATION_IND");
        ind.setCd("N");
        when(repo.findById("CUSTOM_USAGE_LOCATION_IND")).thenReturn(Optional.of(ind));
        when(graph.get(eq(tenant), eq("/organization"), anyMap(), eq(false)))
                .thenThrow(new GraphException(500, "GRAPH_ERROR", "boom"));

        GetOrganizationInfo service = new GetOrganizationInfo();
        ReflectionTestUtils.setField(service, "tmc", repo);
        ReflectionTestUtils.setField(service, "graphClient", graph);

        assertEquals("US", service.getUsageLocation(tenant));
    }
}
