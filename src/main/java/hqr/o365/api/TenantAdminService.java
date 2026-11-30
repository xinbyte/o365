package hqr.o365.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import hqr.o365.dao.TaAppRptRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.dao.TaTenantMetricRepo;
import hqr.o365.dao.TaUserSnapshotRepo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphTokenService;
import hqr.o365.service.SwitchConfig;

@Service
public class TenantAdminService {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TaTenantMetricRepo metricRepo;
    @Autowired private TaAppRptRepo reportRepo;
    @Autowired private TaUserSnapshotRepo snapshotRepo;
    @Autowired private GraphTokenService tokenService;
    @Autowired private GraphClient graph;
    @Autowired private SwitchConfig switchConfig;
    @Autowired private TenantDirectoryService directory;

    public Map<String, Object> validateCredentials(String tenantId, String appId, String secretId) {
        TaOfficeInfo probe = new TaOfficeInfo();
        probe.setTenantId(tenantId);
        probe.setAppId(appId);
        probe.setSecretId(secretId);
        return validate(probe);
    }

    public Map<String, Object> validateExisting(int seqNo, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        if (body != null && body.get("tenantId") != null) tenant.setTenantId(string(body.get("tenantId")));
        if (body != null && body.get("appId") != null) tenant.setAppId(string(body.get("appId")));
        if (body != null && body.get("secretId") != null && !string(body.get("secretId")).isEmpty()) {
            tenant.setSecretId(string(body.get("secretId")));
        }
        return validate(tenant);
    }

    public TaOfficeInfo create(Map<String, Object> body) {
        String name = string(body.get("name"));
        String tenantId = string(body.get("tenantId"));
        String appId = string(body.get("appId"));
        String secretId = string(body.get("secretId"));
        if (name.isEmpty() || tenantId.isEmpty() || appId.isEmpty() || secretId.isEmpty()) {
            throw new GraphException(400, "INVALID_TENANT", "name, tenantId, appId and secretId are required");
        }
        Map<String, Object> org = validateCredentials(tenantId, appId, secretId);
        String domain = string(body.get("domain"));
        if (domain.isEmpty()) domain = string(org.get("primaryDomain"));
        TaOfficeInfo tenant = new TaOfficeInfo();
        tenant.setRemarks(name);
        tenant.setTenantId(tenantId);
        tenant.setAppId(appId);
        tenant.setSecretId(secretId);
        tenant.setUserId(adminEmail(body, domain));
        tenant.setCreateDt(new Date());
        tenant.setLastUpdateDt(new Date());
        tenant.setLastUpdateId("api");
        tenant.setArchived(Boolean.FALSE);
        boolean selected = !hasUnarchivedTenant();
        tenant.setSelected(selected ? "是" : "否");
        tenant = tenantRepo.saveAndFlush(tenant);
        if (Boolean.TRUE.equals(body.get("activate")) || selected) {
            tenant.setSelected("是");
            switchConfig.updateConfig(tenant);
        }
        try {
            directory.refreshMetrics(tenant.getSeqNo());
        } catch (Exception ignored) {
            // the tenant is saved even if the first sync fails; the UI can retry
        }
        return tenant;
    }

    public TaOfficeInfo update(int seqNo, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        String oldTenantId = tenant.getTenantId();
        String oldAppId = tenant.getAppId();
        String oldSecret = tenant.getSecretId();

        String name = string(body.get("name"));
        String tenantId = string(body.get("tenantId"));
        String appId = string(body.get("appId"));
        String secretId = string(body.get("secretId"));
        if (!name.isEmpty()) tenant.setRemarks(name);
        if (!tenantId.isEmpty()) tenant.setTenantId(tenantId);
        if (!appId.isEmpty()) tenant.setAppId(appId);
        if (!secretId.isEmpty()) tenant.setSecretId(secretId);

        boolean credentialsChanged = !Objects.equals(oldTenantId, tenant.getTenantId())
                || !Objects.equals(oldAppId, tenant.getAppId())
                || !Objects.equals(oldSecret, tenant.getSecretId());
        if (credentialsChanged) validate(tenant);

        String domain = string(body.get("domain"));
        String adminEmail = string(body.get("adminEmail"));
        if (!adminEmail.isEmpty()) {
            tenant.setUserId(adminEmail);
        } else if (!domain.isEmpty()
                && (tenant.getUserId() == null || tenant.getUserId().trim().isEmpty())) {
            tenant.setUserId("admin@" + domain);
        }
        if (body.containsKey("licenseUsageSkuIds")) {
            tenant.setLicenseUsageSkuIds(joinValues(body.get("licenseUsageSkuIds")));
        }
        tenant.setLastUpdateDt(new Date());
        tenant.setLastUpdateId("api");
        tenant = tenantRepo.saveAndFlush(tenant);
        tokenService.invalidate(tenant);
        if (Boolean.TRUE.equals(body.get("activate"))) {
            tenant.setSelected("是");
            switchConfig.updateConfig(tenant);
        }
        return tenant;
    }

    public TaOfficeInfo updateLicenseScope(int seqNo, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        if (body != null && body.containsKey("licenseUsageSkuIds")) {
            tenant.setLicenseUsageSkuIds(joinValues(body.get("licenseUsageSkuIds")));
        }
        tenant.setLastUpdateDt(new Date());
        tenant.setLastUpdateId("api");
        return tenantRepo.saveAndFlush(tenant);
    }

    @Transactional
    public void delete(int seqNo) {
        TaOfficeInfo tenant = tenant(seqNo);
        boolean selected = "是".equals(tenant.getSelected());
        tenantRepo.delete(tenant);
        Optional<hqr.o365.domain.TaTenantMetric> metric = metricRepo.findById(tenant.getTenantId());
        if (metric.isPresent()) metricRepo.delete(metric.get());
        reportRepo.deleteByTenantId(tenant.getTenantId());
        snapshotRepo.deleteByTenantId(tenant.getTenantId());
        tokenService.invalidate(tenant);
        tenantRepo.flush();
        if (selected) {
            for (TaOfficeInfo next : tenantRepo.findAll()) {
                if (!Boolean.TRUE.equals(next.getArchived())) {
                    next.setSelected("是");
                    next.setLastUpdateDt(new Date());
                    next.setLastUpdateId("api");
                    switchConfig.updateConfig(next);
                    break;
                }
            }
        }
    }

    @Transactional
    public TaOfficeInfo archive(int seqNo) {
        TaOfficeInfo tenant = tenant(seqNo);
        if (Boolean.TRUE.equals(tenant.getArchived())) return tenant;
        boolean hasOtherActive = false;
        for (TaOfficeInfo candidate : tenantRepo.findAll()) {
            if (candidate.getSeqNo() != seqNo && !Boolean.TRUE.equals(candidate.getArchived())) {
                hasOtherActive = true;
                break;
            }
        }
        if (!hasOtherActive) {
            throw new GraphException(400, "INVALID_LAST_ACTIVE_TENANT",
                    "At least one active tenant is required. Add or restore another tenant first.");
        }
        boolean wasSelected = "是".equals(tenant.getSelected());
        tenant.setArchived(Boolean.TRUE);
        tenant.setArchivedAt(new Date());
        tenant.setSelected("否");
        tenant.setLastUpdateDt(new Date());
        tenant.setLastUpdateId("api");
        tenant = tenantRepo.saveAndFlush(tenant);
        if (wasSelected) {
            for (TaOfficeInfo next : tenantRepo.findAll()) {
                if (!Boolean.TRUE.equals(next.getArchived())) {
                    next.setSelected("是");
                    next.setLastUpdateDt(new Date());
                    next.setLastUpdateId("api");
                    switchConfig.updateConfig(next);
                    break;
                }
            }
        }
        return tenant;
    }

    @Transactional
    public TaOfficeInfo unarchive(int seqNo) {
        TaOfficeInfo tenant = tenant(seqNo);
        if (!Boolean.TRUE.equals(tenant.getArchived())) return tenant;
        tenant.setArchived(Boolean.FALSE);
        tenant.setArchivedAt(null);
        tenant.setLastUpdateDt(new Date());
        tenant.setLastUpdateId("api");
        return tenantRepo.saveAndFlush(tenant);
    }

    private boolean hasUnarchivedTenant() {
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (!Boolean.TRUE.equals(tenant.getArchived())) return true;
        }
        return false;
    }

    private Map<String, Object> validate(TaOfficeInfo tenant) {
        try {
            tokenService.getToken(tenant);
            Map<String, String> query = new LinkedHashMap<String, String>();
            query.put("$select", "id,displayName,verifiedDomains");
            JsonNode org = graph.get(tenant, "/organization", query, false);
            JsonNode first = org.path("value").path(0);
            if (first.isMissingNode() || first.isEmpty()) {
                throw new GraphException(502, "GRAPH_ORG_MISSING", "Microsoft Graph returned no organization for this tenant");
            }
            String primaryDomain = "";
            for (JsonNode domain : first.path("verifiedDomains")) {
                if (domain.path("isDefault").asBoolean(false)) {
                    primaryDomain = domain.path("name").asText("");
                    break;
                }
            }
            if (primaryDomain.isEmpty() && first.path("verifiedDomains").size() > 0) {
                primaryDomain = first.path("verifiedDomains").path(0).path("name").asText("");
            }
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("tenantId", tenant.getTenantId());
            data.put("displayName", first.path("displayName").asText(""));
            data.put("primaryDomain", primaryDomain);
            data.put("organizationId", first.path("id").asText(""));
            return data;
        } catch (GraphException ex) {
            // Keep the actionable Microsoft identity/Graph reason while
            // preventing raw trace/correlation headers from being surfaced.
            throw new GraphException(400, "INVALID_TENANT_CREDENTIALS", credentialFailure(ex));
        }
    }

    private String credentialFailure(GraphException ex) {
        String raw = ex.getMessage() == null ? "" : ex.getMessage();
        String errorCode = "";
        String description = raw;
        JsonNode object = null;
        try {
            if (!raw.isEmpty()) {
                object = JSON.readTree(raw);
            }
        } catch (Exception ignored) {
            // Not a JSON error payload; use the raw message below.
        }
        if (object != null && object.isObject()) {
            JsonNode nested = object.get("error");
            if (nested != null && nested.isObject()) {
                errorCode = nested.path("code").asText("");
                description = nested.path("message").asText("");
            } else {
                errorCode = object.hasNonNull("error") ? object.get("error").asText("") : "";
                description = object.hasNonNull("error_description") ? object.get("error_description").asText("") : "";
            }
        }
        if (description == null) description = "";
        description = description.replaceAll("(?is)\\s*Trace ID:.*$", "")
                .replaceAll("(?is)\\s*Correlation ID:.*$", "")
                .trim();
        if (description.length() > 500) description = description.substring(0, 500) + "…";

        String aadsts = "";
        Matcher matcher = Pattern.compile("AADSTS\\d+", Pattern.CASE_INSENSITIVE).matcher(description);
        if (matcher.find()) aadsts = matcher.group().toUpperCase();

        String reason;
        if ("AADSTS7000215".equals(aadsts)) {
            reason = "The client secret is invalid.";
        } else if ("AADSTS7000222".equals(aadsts)) {
            reason = "The client secret has expired.";
        } else if ("AADSTS700016".equals(aadsts)) {
            reason = "The application ID was not found in this tenant.";
        } else if ("AADSTS90002".equals(aadsts)) {
            reason = "The tenant ID or tenant domain was not found.";
        } else if ("AADSTS7000218".equals(aadsts)) {
            reason = "The application is not configured for client credentials.";
        } else if ("AADSTS7000112".equals(aadsts)) {
            reason = "The application is disabled.";
        } else if ("AADSTS65001".equals(aadsts)) {
            reason = "Application permissions have not been granted admin consent.";
        } else if (ex.getStatus() == 403) {
            reason = "The credentials were accepted, but Microsoft Graph denied the request. Check the required application permissions and admin consent.";
        } else if (ex.getStatus() == 404) {
            reason = "Microsoft Graph could not find the tenant resource. Check the tenant ID.";
        } else if (!description.isEmpty()) {
            reason = description;
        } else if (!errorCode.isEmpty()) {
            reason = "Microsoft returned " + errorCode + ".";
        } else {
            reason = "Microsoft rejected the tenant credentials.";
        }
        if (!errorCode.isEmpty() && !description.toLowerCase().contains(errorCode.toLowerCase())) {
            reason = errorCode + ": " + reason;
        }
        return reason;
    }

    private TaOfficeInfo tenant(int seqNo) {
        Optional<TaOfficeInfo> opt = tenantRepo.findById(seqNo);
        if (!opt.isPresent()) throw new GraphException(404, "TENANT_NOT_FOUND", "Tenant not found");
        return opt.get();
    }

    private String adminEmail(Map<String, Object> body, String domain) {
        String adminEmail = string(body.get("adminEmail"));
        if (!adminEmail.isEmpty()) return adminEmail;
        return domain.isEmpty() ? "" : "admin@" + domain;
    }

    private String string(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String joinValues(Object value) {
        if (value == null) return "";
        List<String> values = new ArrayList<String>();
        if (value instanceof Iterable) {
            for (Object item : (Iterable<?>) value) {
                String text = string(item).trim();
                if (!text.isEmpty()) values.add(text);
            }
        } else {
            for (String item : string(value).split(",")) {
                String text = item.trim();
                if (!text.isEmpty()) values.add(text);
            }
        }
        return String.join(",", values);
    }
}
