package hqr.o365.ctrl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import hqr.o365.api.AuditService;
import hqr.o365.api.GraphUsageReportService;
import hqr.o365.api.JobService;
import hqr.o365.api.TenantAdminService;
import hqr.o365.dao.TaAppRptRepo;
import hqr.o365.dao.TaAuditEventRepo;
import hqr.o365.dao.TaJobRepo;
import hqr.o365.dao.TaNotificationReadRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.dao.TaTenantMetricDailyRepo;
import hqr.o365.domain.TaAppRpt;
import hqr.o365.domain.TaAuditEvent;
import hqr.o365.domain.TaJob;
import hqr.o365.domain.TaNotificationRead;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.domain.TaTenantMetric;
import hqr.o365.domain.TaTenantMetricDaily;
import hqr.o365.graph.GraphException;

@RestController
@RequestMapping("/api/v1")
public class ApiOperationsController {

    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TaTenantMetricDailyRepo metricDailyRepo;
    @Autowired private TaAppRptRepo reportRepo;
    @Autowired private TaAuditEventRepo auditRepo;
    @Autowired private TaJobRepo jobRepo;
    @Autowired private TaNotificationReadRepo notificationReadRepo;
    @Autowired private TenantAdminService tenantAdmin;
    @Autowired private GraphUsageReportService usageReports;
    @Autowired private JobService jobService;
    @Autowired private AuditService audit;
    @Autowired private ApiSupport support;

    @GetMapping("/notifications")
    public Map<String, Object> notifications() {
        List<Map<String, Object>> rows = notificationRows();
        int unread = 0;
        for (Map<String, Object> row : rows) if (!Boolean.TRUE.equals(row.get("read"))) unread++;
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        meta.put("unread", unread);
        return support.envelope(rows, meta);
    }

    @PostMapping("/notifications/read")
    public Map<String, Object> readNotifications(@RequestBody Map<String, Object> body) {
        Object raw = body.get("ids");
        if (raw instanceof List) {
            for (Object id : (List<?>) raw) markNotificationRead(support.string(id));
        }
        return notifications();
    }

    @PostMapping("/notifications/read-all")
    public Map<String, Object> readAllNotifications() {
        for (Map<String, Object> row : notificationRows()) markNotificationRead(support.string(row.get("id")));
        return notifications();
    }

    private void markNotificationRead(String id) {
        if (id == null || id.isEmpty()) return;
        if (notificationReadRepo.existsById(id)) return;
        TaNotificationRead read = new TaNotificationRead();
        read.setId(id);
        read.setReadAt(new Date());
        notificationReadRepo.save(read);
    }

    private List<Map<String, Object>> notificationRows() {
        Map<String, String> tenantNames = support.tenantNameMap();
        Map<String, TaTenantMetric> metrics = support.metricMap();
        Set<String> readIds = new HashSet<String>();
        for (TaNotificationRead read : notificationReadRepo.findAll()) readIds.add(read.getId());
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (Boolean.TRUE.equals(tenant.getArchived())) continue;
            Map<String, Object> dto = support.tenantDto(tenant, metrics.get(tenant.getTenantId()));
            boolean metricsAvailable = !Boolean.FALSE.equals(dto.get("metricsAvailable"));
            List<String> tags = new ArrayList<String>();
            String severity = "info";
            if (!metricsAvailable) {
                tags.add("Not synced");
            } else {
                for (Object tagObject : (List<?>) dto.get("tags")) {
                    String tag = String.valueOf(tagObject);
                    if ("No SPO subscription".equals(tag)) continue;
                    tags.add(tag);
                    if (tag.contains("No admin") || tag.contains("Secret expired") || tag.contains("SPO down")) severity = "critical";
                    else if (tag.contains("Single admin") || tag.contains("Secret expiring")
                            || tag.contains("Domain unverified") || tag.contains("License exhausted")) {
                        if (!"critical".equals(severity)) severity = "warning";
                    }
                }
            }
            if (tags.isEmpty() || (tags.size() == 1 && "Healthy".equals(tags.get(0)))) continue;
            String id = "tenant:" + dto.get("id");
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", id);
            row.put("severity", severity);
            row.put("title", tags.get(0));
            row.put("detail", String.join(" · ", tags));
            row.put("tenantId", dto.get("id"));
            row.put("tenant", dto.get("name"));
            row.put("time", dto.get("lastSync"));
            row.put("href", "/tenants/" + dto.get("id"));
            row.put("read", readIds.contains(id));
            rows.add(row);
        }
        for (TaAuditEvent event : auditRepo.findTop1000ByOrderByCreatedAtDesc()) {
            if (!"failed".equalsIgnoreCase(event.getResult())) continue;
            String id = "audit:" + event.getId();
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", id);
            row.put("severity", "warning");
            row.put("title", "Operation failed: " + event.getAction());
            row.put("detail", event.getDetail());
            row.put("tenantId", event.getTenantId());
            row.put("tenant", support.resolveTenantName(event.getTenantId(), tenantNames));
            row.put("time", event.getCreatedAt());
            row.put("href", "/operations");
            row.put("read", readIds.contains(id));
            rows.add(row);
        }
        for (TaJob job : jobRepo.findTop100ByOrderByCreatedAtDesc()) {
            if (!"FAILED".equalsIgnoreCase(job.getStatus()) && !"PARTIAL".equalsIgnoreCase(job.getStatus())) continue;
            String id = "job:" + job.getId();
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", id);
            row.put("severity", "FAILED".equalsIgnoreCase(job.getStatus()) ? "critical" : "warning");
            row.put("title", "Job " + job.getStatus().toLowerCase() + ": " + job.getType());
            row.put("detail", job.getResult());
            row.put("tenantId", job.getTenantId());
            row.put("tenant", support.resolveTenantName(job.getTenantId(), tenantNames));
            row.put("time", job.getFinishedAt() == null ? job.getCreatedAt() : job.getFinishedAt());
            row.put("href", "/operations");
            row.put("read", readIds.contains(id));
            rows.add(row);
        }
        rows.sort((a, b) -> Integer.compare(severityRank(String.valueOf(b.get("severity"))), severityRank(String.valueOf(a.get("severity")))));
        return rows;
    }

    private int severityRank(String severity) {
        if ("critical".equals(severity)) return 3;
        if ("warning".equals(severity)) return 2;
        return 1;
    }

    @GetMapping("/audit")
    public Map<String, Object> audit(@RequestParam(required = false) String tenantId,
                                     @RequestParam(required = false) String actor,
                                     @RequestParam(required = false) String action,
                                     @RequestParam(required = false) String target,
                                     @RequestParam(defaultValue = "1") int page,
                                     @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Map<String, String> tenantNames = support.tenantNameMap();
        boolean hasTextFilter = (actor != null && !actor.isEmpty())
                || (action != null && !action.isEmpty())
                || (target != null && !target.isEmpty());
        List<Map<String, Object>> rows;
        long total;
        if (!hasTextFilter) {
            PageRequest pageable = PageRequest.of(safePage - 1, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
            Page<TaAuditEvent> dbPage = (tenantId != null && !tenantId.isEmpty())
                    ? auditRepo.findByTenantIdOrderByCreatedAtDesc(tenantId, pageable)
                    : auditRepo.findAllByOrderByCreatedAtDesc(pageable);
            total = dbPage.getTotalElements();
            rows = new ArrayList<Map<String, Object>>(dbPage.getNumberOfElements());
            for (TaAuditEvent event : dbPage.getContent()) {
                rows.add(support.auditRow(event, tenantNames));
            }
        } else {
            List<Map<String, Object>> filtered = new ArrayList<Map<String, Object>>();
            for (TaAuditEvent event : auditRepo.findTop1000ByOrderByCreatedAtDesc()) {
                if (tenantId != null && !tenantId.isEmpty() && !tenantId.equals(event.getTenantId())) continue;
                if (actor != null && !actor.isEmpty() && !support.contains(event.getActor(), actor)) continue;
                if (action != null && !action.isEmpty() && !support.contains(event.getAction(), action)) continue;
                if (target != null && !target.isEmpty() && !support.contains(event.getTarget(), target)) continue;
                filtered.add(support.auditRow(event, tenantNames));
            }
            total = filtered.size();
            int from = Math.min((int) total, (safePage - 1) * safeSize);
            int to = Math.min((int) total, from + safeSize);
            rows = from >= total
                    ? new ArrayList<Map<String, Object>>()
                    : new ArrayList<Map<String, Object>>(filtered.subList(from, to));
        }
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", total);
        meta.put("page", safePage);
        meta.put("size", safeSize);
        return support.envelope(rows, meta);
    }

    @PostMapping("/reports/run")
    public Map<String, Object> runReport(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        if (body != null && body.get("seqNos") != null) payload.put("seqNos", body.get("seqNos"));
        TaJob job = jobService.submit("report.health", "", payload);
        audit.success(null, "report.run", "tenant.health", job.getId());
        return Collections.singletonMap("data", support.jobDto(job));
    }

    @GetMapping(value = "/reports/runs/{seqNo}/download", produces = "text/csv")
    public ResponseEntity<String> downloadReport(@PathVariable int seqNo) {
        Optional<TaAppRpt> opt = reportRepo.findById(seqNo);
        if (!opt.isPresent()) return ResponseEntity.status(404).body("Report not found");
        TaAppRpt report = opt.get();
        StringBuilder csv = new StringBuilder();
        csv.append("tenantId,appId,remarks,reportDate,totalUser,totalGlobalAdmin,enableGlobalAdmin,disableGlobalAdmin,spo\n");
        csv.append(support.csv(report.getTenantId())).append(',')
                .append(support.csv(support.mask(report.getAppId()))).append(',')
                .append(support.csv(report.getRemarks())).append(',')
                .append(support.csv(String.valueOf(report.getRptDt()))).append(',')
                .append(support.csv(report.getTotalUser())).append(',')
                .append(support.csv(report.getTotalGlobalAdmin())).append(',')
                .append(support.csv(report.getEnableGlobalAdmin())).append(',')
                .append(support.csv(report.getDisableGloablAdmin())).append(',')
                .append(support.csv(report.getSpo())).append('\n');
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=tenant-health-" + seqNo + ".csv")
                .body(csv.toString());
    }

    @GetMapping("/tenants/{seqNo}/usage")
    public Map<String, Object> tenantUsage(@PathVariable int seqNo) {
        return usageReports.summary(seqNo);
    }

    @GetMapping(value = "/tenants/{seqNo}/usage/{type}/csv", produces = "text/csv")
    public ResponseEntity<String> tenantUsageCsv(@PathVariable int seqNo, @PathVariable String type) {
        String normalized = type == null ? "" : type.toLowerCase();
        String csv = usageReports.csv(seqNo, normalized);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=o365-" + normalized + "-usage.csv")
                .header("Cache-Control", "no-store")
                .body(csv);
    }

    @GetMapping(value = "/reports/export/{type}", produces = "text/csv")
    public ResponseEntity<String> exportReport(@PathVariable String type) {
        String normalized = type == null ? "" : type.toLowerCase();
        StringBuilder csv = new StringBuilder();
        Set<String> activeIds = support.activeTenantIds();
        if ("license".equals(normalized)) {
            csv.append("tenant,tenantId,date,assigned,total,utilizationPercent\n");
            Map<String, String> names = support.tenantNamesByGraphId();
            for (TaTenantMetricDaily row : metricDailyRepo.findAllByOrderBySnapshotDateAsc()) {
                if (!activeIds.contains(row.getTenantId())) continue;
                int utilization = row.getLicenseTotal() == 0 ? 0 : Math.round(row.getLicenseUsed() * 100f / row.getLicenseTotal());
                csv.append(support.csv(names.get(row.getTenantId()))).append(',')
                        .append(support.csv(row.getTenantId())).append(',')
                        .append(support.csv(row.getSnapshotDate())).append(',')
                        .append(row.getLicenseUsed()).append(',')
                        .append(row.getLicenseTotal()).append(',')
                        .append(utilization).append('\n');
            }
        } else if ("users".equals(normalized)) {
            csv.append("tenant,tenantId,date,users,admins,domainsVerified,domainsTotal\n");
            Map<String, String> names = support.tenantNamesByGraphId();
            for (TaTenantMetricDaily row : metricDailyRepo.findAllByOrderBySnapshotDateAsc()) {
                if (!activeIds.contains(row.getTenantId())) continue;
                csv.append(support.csv(names.get(row.getTenantId()))).append(',')
                        .append(support.csv(row.getTenantId())).append(',')
                        .append(support.csv(row.getSnapshotDate())).append(',')
                        .append(row.getUsers()).append(',')
                        .append(row.getAdmins()).append(',')
                        .append(row.getDomainsVerified()).append(',')
                        .append(row.getDomainsTotal()).append('\n');
            }
        } else if ("audit".equals(normalized)) {
            csv.append("time,actor,tenantId,tenant,action,target,result,detail\n");
            for (TaAuditEvent event : auditRepo.findTop1000ByOrderByCreatedAtDesc()) {
                csv.append(support.csv(String.valueOf(event.getCreatedAt()))).append(',')
                        .append(support.csv(event.getActor())).append(',')
                        .append(support.csv(event.getTenantId())).append(',')
                        .append(support.csv(support.tenantName(event.getTenantId()))).append(',')
                        .append(support.csv(event.getAction())).append(',')
                        .append(support.csv(event.getTarget())).append(',')
                        .append(support.csv(event.getResult())).append(',')
                        .append(support.csv(event.getDetail())).append('\n');
            }
        } else {
            return ResponseEntity.status(404).header("Content-Disposition", "attachment; filename=o365-report.txt").body("Unsupported report type: " + normalized);
        }
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=o365-" + normalized + "-report.csv")
                .header("Cache-Control", "no-store")
                .body(csv.toString());
    }


    @GetMapping("/reports")
    public Map<String, Object> reports() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaAppRpt report : reportRepo.findAll()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("seqNo", report.getSeqNo());
            row.put("tenantId", report.getTenantId());
            row.put("appId", support.mask(report.getAppId()));
            row.put("remarks", report.getRemarks());
            row.put("rptDt", report.getRptDt());
            row.put("totalUser", report.getTotalUser());
            row.put("totalGlobalAdmin", report.getTotalGlobalAdmin());
            row.put("enableGlobalAdmin", report.getEnableGlobalAdmin());
            row.put("disableGlobalAdmin", report.getDisableGloablAdmin());
            row.put("spo", report.getSpo());
            row.put("status", "Succeeded");
            row.put("runType", "tenant.health");
            rows.add(row);
        }
        rows.sort(Comparator.comparing(row -> String.valueOf(row.get("rptDt")), Comparator.reverseOrder()));
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        return support.envelope(rows, meta);
    }
}
