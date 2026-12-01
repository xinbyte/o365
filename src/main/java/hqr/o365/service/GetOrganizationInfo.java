package hqr.o365.service;

import java.util.Collections;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;

import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;

/**
 * Resolves the default usageLocation for newly created tenant users.
 * Falls back to US when no custom setting or organization countryLetterCode is available.
 */
@Service
public class GetOrganizationInfo {
    private static final Logger log = LoggerFactory.getLogger(GetOrganizationInfo.class);
    private static final String DEFAULT_LOCATION = "US";

    @Autowired
    private TaMasterCdRepo tmc;

    @Autowired
    private GraphClient graphClient;

    public String getUsageLocation(TaOfficeInfo tenant) {
        String location = DEFAULT_LOCATION;

        Optional<TaMasterCd> opt = tmc.findById("CUSTOM_USAGE_LOCATION_IND");
        if (opt.isPresent()) {
            TaMasterCd config = opt.get();
            if ("Y".equals(config.getCd())) {
                Optional<TaMasterCd> opt2 = tmc.findById("DEFAULT_USAGE_LOCATION");
                if (opt2.isPresent() && opt2.get().getCd() != null && !opt2.get().getCd().trim().isEmpty()) {
                    location = opt2.get().getCd().trim();
                }
            } else if (tenant != null) {
                try {
                    JsonNode body = graphClient.get(
                            tenant,
                            "/organization",
                            Collections.singletonMap("$select", "countryLetterCode"),
                            false);
                    JsonNode values = body == null ? null : body.path("value");
                    if (values != null && values.isArray() && values.size() > 0) {
                        String code = values.get(0).path("countryLetterCode").asText("").trim();
                        if (!code.isEmpty()) {
                            location = code;
                        }
                    }
                } catch (Exception e) {
                    log.warn("Failed to get usageLocation; falling back to US");
                }
            }
        }
        log.debug("Resolved tenant usageLocation: {}", location);
        return location;
    }
}
