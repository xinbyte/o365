package hqr.o365.ctrl;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.dao.TaAppRptRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.dao.TaTenantMetricRepo;
import hqr.o365.domain.TaAppRpt;
import hqr.o365.domain.TaAuditEvent;
import hqr.o365.domain.TaJob;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.domain.TaTenantMetric;
import hqr.o365.graph.GraphException;
import hqr.o365.imports.V1TenantCsvParser;

@Component
public class ApiSupport {

    private static final String[] COLORS = { "blue", "teal", "amber", "plum", "slate" };

    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TaAppRptRepo reportRepo;
    @Autowired private TaTenantMetricRepo metricRepo;

    public Map<String, TaTenantMetric> metricMap() {
        Map<String, TaTenantMetric> map = new LinkedHashMap<String, TaTenantMetric>();
        for (TaTenantMetric m : metricRepo.findAll()) {
            map.put(m.getTenantId(), m);
        }
        return map;
    }

    public Map<String, Object> tenantDto(TaOfficeInfo tenant) {
        return tenantDto(tenant, metricRepo.findById(tenant.getTenantId()).orElse(null));
    }

    public Map<String, Object> tenantDto(TaOfficeInfo tenant, TaTenantMetric m) {
        boolean metricsAvailable = m != null;
        int admins = m == null ? 0 : m.getAdmins();
        int secretDays = m == null ? 0 : m.getSecretDays();
        boolean secretKnown = m != null && Boolean.TRUE.equals(m.getSecretKnown());
        String status = m == null ? "Unknown" : m.getStatus();
        boolean spoDown = m != null && "Unavailable".equalsIgnoreCase(String.valueOf(m.getSpo()));
        boolean spoNoSubscription = m != null && "NoSubscription".equalsIgnoreCase(String.valueOf(m.getSpo()));
        int score = metricsAvailable ? health(m, tenant, admins, secretDays, secretKnown, spoDown) : 0;
        List<String> tags = new ArrayList<String>();
        if (!metricsAvailable) {
            tags.add("Not synced");
        } else {
            if (admins == 0) tags.add("No admin");
            else if (admins == 1) tags.add("Single admin");
            if (!secretKnown) tags.add("Secret unknown");
            else if (m.getSecretEndDate() == null) tags.add("No secret");
            else if (secretDays < 0) tags.add("Secret expired");
            else if (secretDays < 30) tags.add("Secret expiring");
            if (spoDown) tags.add("SPO down");
            else if (spoNoSubscription) tags.add("No SPO subscription");
            if (m.getLicenseTotal() > 0 && m.getLicenseUsed() * 100 / m.getLicenseTotal() >= 90) tags.add("License exhausted");
            if (m.getDomainsTotal() > 0 && m.getDomainsVerified() < m.getDomainsTotal()) tags.add("Domain unverified");
            if (tags.isEmpty()) tags.add("Healthy");
        }
        String name = tenant.getRemarks() == null || tenant.getRemarks().isEmpty() ? "Tenant " + tenant.getSeqNo() : tenant.getRemarks();
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("id", String.valueOf(tenant.getSeqNo()));
        dto.put("name", name);
        dto.put("domain", domain(tenant, m));
        dto.put("tenantId", tenant.getTenantId());
        dto.put("adminEmail", tenant.getUserId());
        dto.put("appId", tenant.getAppId());
        dto.put("hasSecret", tenant.getSecretId() != null && !tenant.getSecretId().isEmpty());
        dto.put("selected", "是".equals(tenant.getSelected()));
        dto.put("archived", Boolean.TRUE.equals(tenant.getArchived()));
        dto.put("archivedAt", tenant.getArchivedAt());
        dto.put("health", score);
        dto.put("healthTone", score >= 85 ? "healthy" : score >= 60 ? "warning" : "critical");
        dto.put("metricsAvailable", metricsAvailable);
        dto.put("status", status);
        dto.put("users", m == null ? 0 : m.getUsers());
        dto.put("admins", admins);
        dto.put("licenseUsed", m == null ? 0 : m.getLicenseUsed());
        dto.put("licenseTotal", m == null ? 0 : m.getLicenseTotal());
        List<String> licenseUsageSkuIds = new ArrayList<String>();
        if (tenant.getLicenseUsageSkuIds() != null && !tenant.getLicenseUsageSkuIds().isEmpty()) {
            for (String skuId : tenant.getLicenseUsageSkuIds().split(",")) {
                String value = skuId.trim();
                if (!value.isEmpty()) licenseUsageSkuIds.add(value);
            }
        }
        dto.put("licenseUsageSkuIds", licenseUsageSkuIds);
        dto.put("domainsVerified", m == null ? 0 : m.getDomainsVerified());
        dto.put("domainsTotal", m == null ? 0 : m.getDomainsTotal());
        dto.put("secretDays", secretDays);
        dto.put("secretKnown", secretKnown);
        dto.put("secretEndDate", m == null ? null : m.getSecretEndDate());
        String lastSync = m == null ? "Never" : m.getLastSync();
        // Legacy rows used the literal "just now", which never ages. Do not keep
        // presenting it as a real timestamp; a new sync will replace it.
        if ("just now".equalsIgnoreCase(lastSync)) lastSync = "Unknown";
        dto.put("lastSync", lastSync);
        dto.put("tags", tags);
        dto.put("initials", initials(name));
        dto.put("color", COLORS[Math.abs(tenant.getSeqNo()) % COLORS.length]);
        return dto;
    }

    private int health(TaTenantMetric m, TaOfficeInfo tenant, int admins, int secretDays, boolean secretKnown, boolean spoDown) {
        int score = 0;
        score += admins >= 2 ? 25 : admins == 1 ? 12 : 0;
        score += !secretKnown ? 10 : secretDays < 0 ? 0 : secretDays < 7 ? 6 : secretDays < 30 ? 14 : 20;
        score += spoDown ? 0 : 15;
        int used = m == null ? 0 : m.getLicenseUsed();
        int total = m == null ? 0 : m.getLicenseTotal();
        if (total == 0) {
            score += 10;
        } else {
            int utilization = used * 100 / total;
            score += utilization >= 95 ? 7 : utilization >= 85 ? 12 : 15;
        }
        int verified = m == null ? 0 : m.getDomainsVerified();
        int domains = m == null ? 0 : m.getDomainsTotal();
        score += domains == 0 ? 10 : verified * 10 / domains;
        score += tenant.getAppId() != null && tenant.getSecretId() != null ? 10 : 0;
        score += 5;
        return Math.min(100, score);
    }

    private String domain(TaOfficeInfo tenant, TaTenantMetric metric) {
        if (metric != null && metric.getPrimaryDomain() != null && !metric.getPrimaryDomain().trim().isEmpty()) {
            return metric.getPrimaryDomain();
        }
        String userId = tenant.getUserId();
        if (userId != null && userId.contains("@")) return userId.substring(userId.indexOf('@') + 1);
        String tenantId = tenant.getTenantId();
        return tenantId != null && tenantId.length() > 8 ? tenantId.substring(0, 8) + ".onmicrosoft.com" : "unknown.onmicrosoft.com";
    }

    private String initials(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) return "T";
        String[] parts = trimmed.split("\\s+");
        String result = parts[0].substring(0, 1);
        if (parts.length > 1 && !parts[1].isEmpty()) result += parts[1].substring(0, 1);
        return result.toUpperCase();
    }

    public List<Map<String, Object>> reportsFor(String tenantId) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaAppRpt report : reportRepo.findByTenantIdOrderByRptDtDesc(tenantId)) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("seqNo", report.getSeqNo());
            row.put("rptDt", report.getRptDt());
            row.put("totalUser", report.getTotalUser());
            row.put("totalGlobalAdmin", report.getTotalGlobalAdmin());
            row.put("enableGlobalAdmin", report.getEnableGlobalAdmin());
            row.put("spo", report.getSpo());
            rows.add(row);
        }
        return rows;
    }

    public Map<String, Object> envelope(List<Map<String, Object>> rows, Map<String, Object> meta) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", rows);
        body.put("meta", meta);
        return body;
    }

    public Map<String, Object> error(String code, String message) {
        Map<String, Object> error = new LinkedHashMap<String, Object>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", null);
        body.put("error", error);
        return body;
    }

    public String csv(String value) {
        if (value == null) return "";
        String safe = value;
        if (!safe.isEmpty()) {
            char first = safe.charAt(0);
            String trimmed = safe.trim();
            char tFirst = trimmed.isEmpty() ? first : trimmed.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r' || first == '\n' || tFirst == '=' || tFirst == '+' || tFirst == '-' || tFirst == '@') {
                safe = "'" + safe;
            }
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    public boolean contains(String value, String needle) {
        return value != null && needle != null && value.toLowerCase().contains(needle.toLowerCase());
    }

    public Map<String, Object> auditRow(TaAuditEvent event, Map<String, String> tenantNames) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", String.valueOf(event.getId()));
        row.put("tenantId", event.getTenantId());
        row.put("tenant", resolveTenantName(event.getTenantId(), tenantNames));
        row.put("actor", event.getActor());
        row.put("action", event.getAction());
        row.put("target", event.getTarget());
        row.put("result", event.getResult());
        row.put("detail", event.getDetail());
        row.put("createdAt", event.getCreatedAt());
        return row;
    }

    public Map<String, String> tenantNameMap() {
        Map<String, String> map = new LinkedHashMap<String, String>();
        for (TaOfficeInfo t : tenantRepo.findAll()) {
            String name = t.getRemarks();
            String resolved = name == null || name.isEmpty() ? "Tenant " + t.getSeqNo() : name;
            map.put(String.valueOf(t.getSeqNo()), resolved);
            if (t.getTenantId() != null && !t.getTenantId().isEmpty()) {
                map.putIfAbsent(t.getTenantId(), resolved);
            }
        }
        return map;
    }

    public String resolveTenantName(String tenantId, Map<String, String> tenantNames) {
        if (tenantId == null || tenantId.isEmpty()) return "—";
        return tenantNames.getOrDefault(tenantId, tenantId);
    }

    public String tenantName(String tenantId) {
        if (tenantId == null || tenantId.isEmpty()) return "—";
        try {
            Optional<TaOfficeInfo> opt = tenantRepo.findById(Integer.parseInt(tenantId));
            if (opt.isPresent()) {
                String name = opt.get().getRemarks();
                return name == null || name.isEmpty() ? "Tenant " + tenantId : name;
            }
        } catch (NumberFormatException ignored) {
            // legacy or non-numeric tenant id
        }
        return tenantId;
    }

    public String string(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    public String mask(String value) {
        if (value == null || value.length() < 8) return "*****";
        return value.substring(0, 8) + "…";
    }


    public Map<String, String> tenantNamesByGraphId() {
        Map<String, String> names = new LinkedHashMap<String, String>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            String name = tenant.getRemarks() == null || tenant.getRemarks().isEmpty()
                    ? "Tenant " + tenant.getSeqNo() : tenant.getRemarks();
            names.put(tenant.getTenantId(), name);
        }
        return names;
    }

    public boolean settingsSensitive(String key) {
        return SecretCryptoService.isSensitiveSettingKey(key);
    }


    public boolean currentUserIsAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }

    public String currentUsername() {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        return current == null ? "" : current.getName();
    }

    public Map<String, Object> jobDto(TaJob job) {
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("id", job.getId());
        dto.put("type", job.getType());
        dto.put("tenantId", job.getTenantId());
        dto.put("status", job.getStatus());
        dto.put("progress", job.getProgress());
        dto.put("total", job.getTotal());
        dto.put("succeeded", job.getSucceeded());
        dto.put("failed", job.getFailed());
        dto.put("result", job.getResult());
        dto.put("error", job.getError());
        dto.put("createdAt", job.getCreatedAt());
        dto.put("startedAt", job.getStartedAt());
        dto.put("finishedAt", job.getFinishedAt());
        return dto;
    }


    public byte[] readV1ImportFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new GraphException(400, "INVALID_V1_IMPORT", "Select an O365 v1 export_app_info.csv file");
        }
        if (file.getSize() > V1TenantCsvParser.MAX_BYTES) {
            throw new GraphException(400, "INVALID_V1_IMPORT", "The CSV file exceeds the 2 MB limit");
        }
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new GraphException(400, "INVALID_V1_IMPORT", "Unable to read the uploaded CSV file");
        }
    }

    public Set<String> activeTenantIds() {
        Set<String> ids = new HashSet<String>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (!Boolean.TRUE.equals(tenant.getArchived())) ids.add(tenant.getTenantId());
        }
        return ids;
    }
}
