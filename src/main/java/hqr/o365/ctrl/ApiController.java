package hqr.o365.ctrl;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import hqr.o365.api.AuditService;
import hqr.o365.api.GraphUsageReportService;
import hqr.o365.api.JobService;
import hqr.o365.api.TenantAdminService;
import hqr.o365.api.TenantDirectoryService;
import hqr.o365.api.V1TenantImportService;
import hqr.o365.config.RateLimitService;
import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaAppRptRepo;
import hqr.o365.dao.TaAuditEventRepo;
import hqr.o365.dao.TaInviteInfoRepo;
import hqr.o365.dao.TaJobRepo;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaNotificationReadRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.dao.TaTenantMetricDailyRepo;
import hqr.o365.dao.TaTenantMetricRepo;
import hqr.o365.dao.TaUserRepo;
import hqr.o365.domain.TaAppRpt;
import hqr.o365.domain.TaAuditEvent;
import hqr.o365.domain.TaInviteInfo;
import hqr.o365.domain.TaJob;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaNotificationRead;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.domain.TaTenantMetric;
import hqr.o365.domain.TaTenantMetricDaily;
import hqr.o365.domain.TaUser;
import hqr.o365.graph.GraphException;
import hqr.o365.imports.V1TenantCsvParser;
import hqr.o365.service.ResetSystemInfo;
import hqr.o365.service.SwitchConfig;
import hqr.o365.service.UpdateSystemInfo;

@RestController
@RequestMapping("/api/v1")
public class ApiController {

    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TaTenantMetricRepo metricRepo;
    @Autowired private TaTenantMetricDailyRepo metricDailyRepo;
    @Autowired private TaAppRptRepo reportRepo;
    @Autowired private TaAuditEventRepo auditRepo;
    @Autowired private TaJobRepo jobRepo;
    @Autowired private TaInviteInfoRepo inviteRepo;
    @Autowired private TaNotificationReadRepo notificationReadRepo;
    @Autowired private TaMasterCdRepo masterRepo;
    @Autowired private TaUserRepo userRepo;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private RateLimitService rateLimitService;
    @Autowired private SecretCryptoService crypto;
    @Autowired private SwitchConfig switchConfig;
    @Autowired private TenantDirectoryService directory;
    @Autowired private TenantAdminService tenantAdmin;
    @Autowired private V1TenantImportService v1TenantImport;
    @Autowired private AuditService audit;
    @Autowired private JobService jobService;
    @Autowired private GraphUsageReportService usageReports;
    @Autowired private UpdateSystemInfo updateSystemInfo;
    @Autowired private ResetSystemInfo resetSystemInfo;
    @Autowired private AuthenticationManager authenticationManager;

    private static final String[] COLORS = {"#0F6CBD", "#8764B8", "#C50F1F", "#038387", "#107C10", "#F7630C"};

    @GetMapping("/tenants")
    public Map<String, Object> tenants(@RequestParam(defaultValue = "false") boolean includeArchived) {
        Map<String, TaTenantMetric> metrics = metricMap();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (!includeArchived && Boolean.TRUE.equals(tenant.getArchived())) continue;
            rows.add(tenantDto(tenant, metrics.get(tenant.getTenantId())));
        }
        rows.sort(Comparator.comparingInt(row -> Integer.parseInt(String.valueOf(row.get("id")))));
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        return envelope(rows, meta);
    }

    @PostMapping("/tenants")
    public Map<String, Object> createTenant(@RequestBody Map<String, Object> body) {
        TaOfficeInfo created = tenantAdmin.create(body);
        audit.success(String.valueOf(created.getSeqNo()), "tenant.create", created.getRemarks(), "Tenant created and initial sync attempted");
        return Collections.singletonMap("data", tenantDto(created));
    }

    @PostMapping(value = "/tenants/import/v1/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> previewV1Import(@RequestParam("file") MultipartFile file) {
        if (!rateLimitService.allow("v1-import-preview:" + currentUsername(), 20, 10 * 60 * 1000L)) {
            throw new GraphException(429, "RATE_LIMITED", "Too many preview attempts. Try again later.");
        }
        return Collections.singletonMap("data", v1TenantImport.preview(readV1ImportFile(file)));
    }

    @PostMapping(value = "/tenants/import/v1", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> importV1(@RequestParam("file") MultipartFile file) {
        if (!rateLimitService.allow("v1-import:" + currentUsername(), 5, 10 * 60 * 1000L)) {
            throw new GraphException(429, "RATE_LIMITED", "Too many import attempts. Try again later.");
        }
        Map<String, Object> result = v1TenantImport.apply(readV1ImportFile(file));
        audit.success(null, "tenant.import.v1", "O365 v1 export",
                "created=" + result.get("created") + " skipped=" + result.get("skipped")
                        + " invalid=" + result.get("invalid"));
        return Collections.singletonMap("data", result);
    }

    @PostMapping("/tenants/validate")
    public Map<String, Object> validateCredentials(@RequestBody Map<String, Object> body) {
        return Collections.singletonMap("data", tenantAdmin.validateCredentials(
                string(body.get("tenantId")), string(body.get("appId")), string(body.get("secretId"))));
    }

    @PostMapping("/tenants/{seqNo}/validate")
    public Map<String, Object> validateTenant(@PathVariable int seqNo, @RequestBody(required = false) Map<String, Object> body) {
        return Collections.singletonMap("data", tenantAdmin.validateExisting(seqNo, body));
    }

    @PatchMapping("/tenants/{seqNo}")
    public Map<String, Object> updateTenant(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        TaOfficeInfo updated = tenantAdmin.update(seqNo, body);
        String detail = body.containsKey("licenseUsageSkuIds")
                ? "License usage scope updated" : "Tenant configuration updated";
        audit.success(String.valueOf(seqNo), "tenant.update", updated.getRemarks(), detail);
        return Collections.singletonMap("data", tenantDto(updated));
    }

    @PatchMapping("/tenants/{seqNo}/license-scope")
    public Map<String, Object> updateLicenseScope(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        TaOfficeInfo updated = tenantAdmin.updateLicenseScope(seqNo, body);
        audit.success(String.valueOf(seqNo), "tenant.update", updated.getRemarks(), "License usage scope updated");
        return Collections.singletonMap("data", tenantDto(updated));
    }

    @DeleteMapping("/tenants/{seqNo}")
    public Map<String, Object> deleteTenant(@PathVariable int seqNo) {
        Optional<TaOfficeInfo> existing = tenantRepo.findById(seqNo);
        String name = existing.isPresent() ? existing.get().getRemarks() : "Tenant " + seqNo;
        tenantAdmin.delete(seqNo);
        audit.success(String.valueOf(seqNo), "tenant.delete", name, "Tenant configuration deleted");
        return Collections.singletonMap("data", Collections.singletonMap("deleted", true));
    }

    @GetMapping("/tenants/{seqNo}")
    public ResponseEntity<Map<String, Object>> tenant(@PathVariable int seqNo) {
        Optional<TaOfficeInfo> opt = tenantRepo.findById(seqNo);
        if (!opt.isPresent()) return ResponseEntity.status(404).body(error("TENANT_NOT_FOUND", "Tenant not found"));
        Map<String, Object> dto = tenantDto(opt.get());
        dto.put("reports", reportsFor(opt.get().getTenantId()));
        return ResponseEntity.ok(Collections.singletonMap("data", dto));
    }

    @PostMapping("/tenants/{seqNo}/secret/reveal")
    public ResponseEntity<Map<String, Object>> revealSecret(@PathVariable int seqNo,
                                                             @RequestBody Map<String, Object> body) {
        Optional<TaOfficeInfo> opt = tenantRepo.findById(seqNo);
        if (!opt.isPresent()) return ResponseEntity.status(404).body(error("TENANT_NOT_FOUND", "Tenant not found"));
        TaOfficeInfo tenant = opt.get();
        if (tenant.getSecretId() == null || tenant.getSecretId().isEmpty()) {
            return ResponseEntity.status(404).body(error("SECRET_NOT_FOUND", "No stored client secret for this tenant"));
        }
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null || current instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.status(401).body(error("UNAUTHORIZED", "Authentication required"));
        }
        String password = string(body.get("password"));
        if (password.isEmpty()) {
            return ResponseEntity.status(400).body(error("INVALID_REQUEST", "password is required"));
        }
        if (!rateLimitService.allow("reveal-secret:" + current.getName(), 5, 5 * 60 * 1000L)) {
            return ResponseEntity.status(429).body(error("RATE_LIMITED", "Too many secret reveal attempts. Try again later."));
        }
        TaUser dbUser = userRepo.findByUserId(current.getName());
        if (dbUser == null || !Boolean.TRUE.equals(dbUser.getEnabled()) || dbUser.getPasswd() == null
                || !passwordEncoder.matches(password, dbUser.getPasswd())) {
            audit.failure(String.valueOf(seqNo), "tenant.secret.reveal", tenant.getRemarks(), "Re-authentication failed");
            return ResponseEntity.status(401).body(error("REAUTH_FAILED", "Current administrator password is incorrect"));
        }
        String secret;
        try {
            secret = crypto.decrypt(tenant.getSecretId());
        } catch (RuntimeException ex) {
            audit.failure(String.valueOf(seqNo), "tenant.secret.reveal", tenant.getRemarks(), "Secret decryption failed");
            throw ex;
        }
        audit.success(String.valueOf(seqNo), "tenant.secret.reveal", tenant.getRemarks(), "Stored client secret revealed");
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("secret", secret);
        data.put("tenantId", tenant.getTenantId());
        data.put("appId", tenant.getAppId());
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(Collections.singletonMap("data", data));
    }

    @GetMapping("/tenants/{seqNo}/metrics/history")
    public ResponseEntity<Map<String, Object>> tenantHistory(@PathVariable int seqNo,
                                                              @RequestParam(defaultValue = "30") int days) {
        Optional<TaOfficeInfo> opt = tenantRepo.findById(seqNo);
        if (!opt.isPresent()) return ResponseEntity.status(404).body(error("TENANT_NOT_FOUND", "Tenant not found"));
        int safeDays = Math.min(90, Math.max(1, days));
        String from = LocalDate.now().minusDays(safeDays - 1L).toString();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaTenantMetricDaily row : metricDailyRepo.findByTenantIdAndSnapshotDateGreaterThanEqualOrderBySnapshotDateAsc(opt.get().getTenantId(), from)) {
            rows.add(historyDto(row));
        }
        return ResponseEntity.ok(envelope(rows, Collections.<String, Object>singletonMap("total", rows.size())));
    }

    @GetMapping("/overview/history")
    public Map<String, Object> overviewHistory(@RequestParam(defaultValue = "30") int days) {
        int safeDays = Math.min(90, Math.max(1, days));
        String from = LocalDate.now().minusDays(safeDays - 1L).toString();
        Set<String> activeTenantIds = activeTenantIds();
        Map<String, int[]> aggregate = new LinkedHashMap<String, int[]>();
        for (TaTenantMetricDaily row : metricDailyRepo.findBySnapshotDateGreaterThanEqualOrderBySnapshotDateAsc(from)) {
            if (!activeTenantIds.contains(row.getTenantId())) continue;
            int[] values = aggregate.get(row.getSnapshotDate());
            if (values == null) {
                values = new int[4];
                aggregate.put(row.getSnapshotDate(), values);
            }
            values[0] += row.getUsers();
            values[1] += row.getAdmins();
            values[2] += row.getLicenseUsed();
            values[3] += row.getLicenseTotal();
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, int[]> entry : aggregate.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("date", entry.getKey());
            row.put("users", entry.getValue()[0]);
            row.put("admins", entry.getValue()[1]);
            row.put("licenseUsed", entry.getValue()[2]);
            row.put("licenseTotal", entry.getValue()[3]);
            rows.add(row);
        }
        return envelope(rows, Collections.<String, Object>singletonMap("total", rows.size()));
    }

    private Map<String, Object> jobDto(TaJob job) {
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

    private Map<String, Object> historyDto(TaTenantMetricDaily row) {
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("date", row.getSnapshotDate());
        dto.put("users", row.getUsers());
        dto.put("admins", row.getAdmins());
        dto.put("licenseUsed", row.getLicenseUsed());
        dto.put("licenseTotal", row.getLicenseTotal());
        dto.put("domainsVerified", row.getDomainsVerified());
        dto.put("domainsTotal", row.getDomainsTotal());
        return dto;
    }

    @PostMapping("/tenants/{seqNo}/activate")
    public ResponseEntity<Map<String, Object>> activate(@PathVariable int seqNo) {
        Optional<TaOfficeInfo> opt = tenantRepo.findById(seqNo);
        if (!opt.isPresent()) return ResponseEntity.status(404).body(error("TENANT_NOT_FOUND", "Tenant not found"));
        TaOfficeInfo tenant = opt.get();
        if (Boolean.TRUE.equals(tenant.getArchived())) {
            throw new GraphException(400, "INVALID_TENANT_ARCHIVED", "Archived tenants cannot be activated. Unarchive it first.");
        }
        tenant.setSelected("是");
        boolean ok = switchConfig.updateConfig(tenant);
        if (ok) audit.success(String.valueOf(seqNo), "tenant.activate", tenant.getRemarks(), "Active tenant changed");
        return ResponseEntity.ok(Collections.singletonMap("data", Collections.singletonMap("ok", ok)));
    }

    @PostMapping("/tenants/{seqNo}/archive")
    public Map<String, Object> archiveTenant(@PathVariable int seqNo) {
        TaOfficeInfo tenant = tenantAdmin.archive(seqNo);
        audit.success(String.valueOf(seqNo), "tenant.archive", tenant.getRemarks(), "Tenant archived");
        return Collections.singletonMap("data", tenantDto(tenant));
    }

    @PostMapping("/tenants/{seqNo}/unarchive")
    public Map<String, Object> unarchiveTenant(@PathVariable int seqNo) {
        TaOfficeInfo tenant = tenantAdmin.unarchive(seqNo);
        audit.success(String.valueOf(seqNo), "tenant.unarchive", tenant.getRemarks(), "Tenant restored from archive");
        return Collections.singletonMap("data", tenantDto(tenant));
    }

    @GetMapping("/tenants/{seqNo}/users")
    public Map<String, Object> users(@PathVariable int seqNo,
                                     @RequestParam(defaultValue = "1") int page,
                                     @RequestParam(defaultValue = "50") int size,
                                     @RequestParam(required = false) String q,
                                     @RequestParam(required = false) String status,
                                     @RequestParam(required = false) String role,
                                     @RequestParam(required = false) String license) {
        return directory.users(seqNo, page, size, q, status, role, license);
    }

    @PostMapping("/tenants/{seqNo}/users")
    public Map<String, Object> createUser(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = directory.createUser(seqNo, body);
        String target = string(body.get("upn"));
        audit.success(String.valueOf(seqNo), "user.create", target, "User created");
        return result;
    }

    @PatchMapping("/tenants/{seqNo}/users/{userId}")
    public Map<String, Object> updateUser(@PathVariable int seqNo, @PathVariable String userId,
                                          @RequestBody Map<String, Object> body) {
        if (body.containsKey("role") && !currentUserIsAdmin()) {
            throw new GraphException(403, "ROLE_FORBIDDEN", "Only administrators can change directory roles");
        }
        Map<String, Object> result = directory.updateUser(seqNo, userId, body);
        String detail;
        if (body.containsKey("role")) {
            detail = "Role set to " + string(body.get("role"));
        } else if (body.containsKey("status")) {
            detail = "Status set to " + string(body.get("status"));
        } else {
            detail = "Profile updated";
        }
        audit.success(String.valueOf(seqNo), "user.update", userId, detail);
        return result;
    }

    @DeleteMapping("/tenants/{seqNo}/users/{userId}")
    public Map<String, Object> deleteUser(@PathVariable int seqNo, @PathVariable String userId) {
        directory.deleteUser(seqNo, userId);
        audit.success(String.valueOf(seqNo), "user.delete", userId, "User deleted");
        return Collections.singletonMap("data", Collections.singletonMap("deleted", true));
    }

    @PostMapping("/tenants/sync-all")
    public Map<String, Object> syncAllTenants() {
        if (!rateLimitService.allow("tenant-sync-all:" + currentUsername(), 3, 10 * 60 * 1000L)) {
            throw new GraphException(429, "RATE_LIMITED", "Too many sync requests. Try again later.");
        }
        TaJob job = jobService.submit("tenant.sync", "", new LinkedHashMap<String, Object>());
        audit.success(null, "tenant.sync.all", "Microsoft Graph", job.getId());
        return Collections.singletonMap("data", jobDto(job));
    }

    @PostMapping("/tenants/{seqNo}/sync")
    public Map<String, Object> sync(@PathVariable int seqNo) {
        Map<String, Object> result = directory.refreshMetrics(seqNo);
        audit.success(String.valueOf(seqNo), "tenant.sync", "Microsoft Graph", "Metrics refreshed");
        return result;
    }

    @PostMapping("/tenants/{seqNo}/jobs")
    public Map<String, Object> submitJob(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        String type = string(body.get("type"));
        Map<String, Object> payload = new LinkedHashMap<String, Object>(body);
        payload.remove("type");
        TaJob job = jobService.submit(type, String.valueOf(seqNo), payload);
        audit.success(String.valueOf(seqNo), "job.submit", type, job.getId());
        return Collections.singletonMap("data", jobDto(job));
    }

    @GetMapping("/jobs")
    public Map<String, Object> jobs(@RequestParam(required = false) String tenantId,
                                    @RequestParam(required = false) String status,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "50") int size) {
        List<TaJob> all = tenantId == null || tenantId.isEmpty()
                ? jobRepo.findTop100ByOrderByCreatedAtDesc()
                : jobRepo.findByTenantIdOrderByCreatedAtDesc(tenantId);
        List<Map<String, Object>> filtered = new ArrayList<Map<String, Object>>();
        for (TaJob job : all) {
            if (status != null && !status.isEmpty() && !status.equalsIgnoreCase(job.getStatus())) continue;
            filtered.add(jobDto(job));
        }
        int safeSize = Math.min(100, Math.max(1, size));
        int safePage = Math.max(1, page);
        int total = filtered.size();
        int from = Math.min(total, (safePage - 1) * safeSize);
        int to = Math.min(total, from + safeSize);
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", total);
        meta.put("page", safePage);
        meta.put("size", safeSize);
        return envelope(from >= total ? new ArrayList<Map<String, Object>>() : new ArrayList<Map<String, Object>>(filtered.subList(from, to)), meta);
    }

    @DeleteMapping("/jobs/{id}")
    public ResponseEntity<Map<String, Object>> deleteJob(@PathVariable String id) {
        Optional<TaJob> existing = jobRepo.findById(id);
        if (!existing.isPresent()) return ResponseEntity.status(404).body(error("JOB_NOT_FOUND", "Job not found"));
        if (!jobService.isTerminal(existing.get().getStatus())) {
            return ResponseEntity.status(409).body(error("JOB_ACTIVE", "Cancel the job before deleting it"));
        }
        jobRepo.deleteById(id);
        return ResponseEntity.ok(Collections.singletonMap("data", Collections.singletonMap("deleted", true)));
    }

    @GetMapping("/jobs/{id}")
    public ResponseEntity<Map<String, Object>> job(@PathVariable String id) {
        Optional<TaJob> job = jobRepo.findById(id);
        if (!job.isPresent()) return ResponseEntity.status(404).body(error("JOB_NOT_FOUND", "Job not found"));
        return ResponseEntity.ok(Collections.singletonMap("data", jobDto(job.get())));
    }

    @PostMapping("/jobs/{id}/cancel")
    public ResponseEntity<Map<String, Object>> cancelJob(@PathVariable String id) {
        if (!jobRepo.existsById(id)) return ResponseEntity.status(404).body(error("JOB_NOT_FOUND", "Job not found"));
        boolean ok = jobService.cancel(id);
        audit.success(null, "job.cancel", id, String.valueOf(ok));
        return ResponseEntity.ok(Collections.singletonMap("data", Collections.singletonMap("ok", ok)));
    }

    @PostMapping("/jobs/{id}/retry")
    public ResponseEntity<Map<String, Object>> retryJob(@PathVariable String id) {
        Optional<TaJob> existing = jobRepo.findById(id);
        if (!existing.isPresent()) return ResponseEntity.status(404).body(error("JOB_NOT_FOUND", "Job not found"));
        if (!jobService.isTerminal(existing.get().getStatus())) {
            return ResponseEntity.status(409).body(error("JOB_ACTIVE", "Only finished jobs can be retried"));
        }
        TaJob job = jobService.retry(id);
        if (job == null) return ResponseEntity.status(404).body(error("JOB_NOT_FOUND", "Job not found"));
        audit.success(job.getTenantId(), "job.retry", id, job.getId());
        return ResponseEntity.ok(Collections.singletonMap("data", jobDto(job)));
    }

    @GetMapping(value = "/jobs/{id}/result", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> jobResult(@PathVariable String id) {
        Optional<TaJob> job = jobRepo.findById(id);
        if (!job.isPresent()) return ResponseEntity.status(404).body("Job not found");
        TaJob value = job.get();
        String result = "status=" + value.getStatus() + "\nprogress=" + value.getProgress()
                + "\nsucceeded=" + value.getSucceeded() + "\nfailed=" + value.getFailed()
                + "\nerror=" + (value.getError() == null ? "" : value.getError());
        return ResponseEntity.ok(result);
    }

    @GetMapping("/tenants/{seqNo}/licenses")
    public Map<String, Object> licenses(@PathVariable int seqNo) {
        return directory.licenses(seqNo);
    }

    @PostMapping("/tenants/{seqNo}/licenses/assign")
    public Map<String, Object> assignLicense(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = directory.assignLicense(seqNo, body);
        audit.success(String.valueOf(seqNo), "license.assign", string(body.get("userId")),
                "add=" + string(body.get("add")) + " remove=" + string(body.get("remove")));
        return result;
    }

    @GetMapping("/tenants/{seqNo}/domains")
    public Map<String, Object> domains(@PathVariable int seqNo) {
        return directory.domains(seqNo);
    }

    @PostMapping("/tenants/{seqNo}/domains")
    public Map<String, Object> addDomain(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        String domain = string(body.get("domain"));
        Map<String, Object> result = directory.addDomain(seqNo, domain);
        audit.success(String.valueOf(seqNo), "domain.add", domain, "Domain added");
        return result;
    }

    @PostMapping("/tenants/{seqNo}/domains/{domain}/verify")
    public Map<String, Object> verifyDomain(@PathVariable int seqNo, @PathVariable String domain) {
        Map<String, Object> result = directory.verifyDomain(seqNo, domain);
        audit.success(String.valueOf(seqNo), "domain.verify", domain, "Domain verification requested");
        return result;
    }

    @DeleteMapping("/tenants/{seqNo}/domains/{domain}")
    public Map<String, Object> deleteDomain(@PathVariable int seqNo, @PathVariable String domain) {
        directory.deleteDomain(seqNo, domain);
        audit.success(String.valueOf(seqNo), "domain.delete", domain, "Domain force-delete requested");
        return Collections.singletonMap("data", Collections.singletonMap("deleted", true));
    }

    @GetMapping("/tenants/{seqNo}/applications")
    public Map<String, Object> applications(@PathVariable int seqNo) {
        return directory.applications(seqNo);
    }

    @PostMapping("/tenants/{seqNo}/applications")
    public Map<String, Object> createApplication(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        Map<String, Object> result = directory.createApplication(seqNo, body);
        audit.success(String.valueOf(seqNo), "application.create", string(body.get("displayName")), "Application created with initial secret");
        return result;
    }

    @DeleteMapping("/tenants/{seqNo}/applications/{appId}")
    public Map<String, Object> deleteApplication(@PathVariable int seqNo, @PathVariable String appId) {
        directory.deleteApplication(seqNo, appId);
        audit.success(String.valueOf(seqNo), "application.delete", appId, "Application deleted");
        return Collections.singletonMap("data", Collections.singletonMap("deleted", true));
    }

    @DeleteMapping("/tenants/{seqNo}/applications/{appId}/secrets/{keyId}")
    public Map<String, Object> deleteApplicationSecret(@PathVariable int seqNo, @PathVariable String appId,
                                                       @PathVariable String keyId) {
        directory.deleteApplicationSecret(seqNo, appId, keyId);
        audit.success(String.valueOf(seqNo), "application.secret.delete", appId, "Credential " + keyId + " deleted");
        return Collections.singletonMap("data", Collections.singletonMap("deleted", true));
    }

    @PostMapping("/tenants/{seqNo}/applications/{appId}/add-secret")
    public Map<String, Object> addSecret(@PathVariable int seqNo, @PathVariable String appId,
                                         @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> result = directory.addSecret(seqNo, appId, body == null ? Collections.<String, Object>emptyMap() : body);
        audit.success(String.valueOf(seqNo), "application.add-secret", appId, "Additional client secret created");
        return result;
    }

    @PostMapping("/tenants/{seqNo}/applications/{appId}/rotate-secret")
    public Map<String, Object> rotateSecret(@PathVariable int seqNo, @PathVariable String appId) {
        Map<String, Object> result = directory.rotateSecret(seqNo, appId);
        audit.success(String.valueOf(seqNo), "application.rotate-secret", appId, "Client secret rotated");
        return result;
    }

    @GetMapping("/tenants/{seqNo}/invitations")
    public Map<String, Object> invitations(@PathVariable int seqNo) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaInviteInfo invite : inviteRepo.findBySeqNoOrderByStartDtDesc(seqNo)) {
            rows.add(inviteDto(invite));
        }
        return envelope(rows, Collections.<String, Object>singletonMap("total", rows.size()));
    }

    @PostMapping("/tenants/{seqNo}/invitations")
    public Map<String, Object> createInvitations(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        int count = 1;
        try {
            count = Math.min(100, Math.max(1, Integer.parseInt(string(body.get("count")))));
        } catch (NumberFormatException ignored) {
            count = 1;
        }
        Object rawLicenses = body.get("licenses");
        String licenses = "";
        if (rawLicenses instanceof List) {
            StringBuilder builder = new StringBuilder();
            for (Object item : (List<?>) rawLicenses) {
                if (builder.length() > 0) builder.append(',');
                builder.append(string(item));
            }
            licenses = builder.toString();
        } else {
            licenses = string(rawLicenses);
        }
        String licensesCn = licenseNames(licenses);
        Date start = parseDate(string(body.get("startDt")));
        Date end = parseDate(string(body.get("endDt")));
        String suffix = string(body.get("suffix"));
        List<Map<String, Object>> created = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < count; i++) {
            TaInviteInfo invite = new TaInviteInfo();
            invite.setInviteId(UUID.randomUUID().toString());
            invite.setLicenses(licenses);
            invite.setLicensesCn(licensesCn);
            invite.setStartDt(start);
            invite.setEndDt(end);
            invite.setInviteStatus("1");
            invite.setSeqNo(seqNo);
            invite.setSuffix(suffix);
            inviteRepo.saveAndFlush(invite);
            created.add(inviteDto(invite));
        }
        audit.success(String.valueOf(seqNo), "invitation.create", licenses, count + " invitation code(s)");
        return envelope(created, Collections.<String, Object>singletonMap("total", created.size()));
    }

    @PostMapping("/tenants/{seqNo}/invitations/{id}/revoke")
    public ResponseEntity<Map<String, Object>> revokeInvitation(@PathVariable int seqNo, @PathVariable String id) {
        return deleteInvitation(seqNo, id);
    }

    @DeleteMapping("/tenants/{seqNo}/invitations/{id}")
    public ResponseEntity<Map<String, Object>> deleteInvitation(@PathVariable int seqNo, @PathVariable String id) {
        Optional<TaInviteInfo> opt = inviteRepo.findById(id);
        if (!opt.isPresent() || opt.get().getSeqNo() != seqNo) {
            return ResponseEntity.status(404).body(error("INVITATION_NOT_FOUND", "Invitation not found"));
        }
        inviteRepo.delete(opt.get());
        audit.success(String.valueOf(seqNo), "invitation.revoke", id, "Invitation revoked");
        return ResponseEntity.ok(Collections.singletonMap("data", Collections.singletonMap("deleted", true)));
    }

    private Map<String, Object> inviteDto(TaInviteInfo invite) {
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        String status = "Active";
        if ("2".equals(invite.getInviteStatus())) status = "In progress";
        else if ("3".equals(invite.getInviteStatus())) status = "Used";
        else if ("4".equals(invite.getInviteStatus())) status = "Error";
        else if (invite.getEndDt() != null && invite.getEndDt().before(new Date())) status = "Expired";
        dto.put("id", invite.getInviteId());
        dto.put("code", invite.getInviteId());
        dto.put("licenses", invite.getLicensesCn() == null || invite.getLicensesCn().isEmpty() ? invite.getLicenses() : invite.getLicensesCn());
        dto.put("status", status);
        dto.put("validUntil", invite.getEndDt());
        dto.put("startDt", invite.getStartDt());
        dto.put("suffix", invite.getSuffix());
        dto.put("seqNo", invite.getSeqNo());
        dto.put("link", "/app/refer?inviteCd=" + invite.getInviteId());
        return dto;
    }

    private String licenseNames(String licenses) {
        if (licenses == null || licenses.isEmpty()) return "";
        StringBuilder builder = new StringBuilder();
        for (String license : licenses.split(",")) {
            if (license.trim().isEmpty()) continue;
            if (builder.length() > 0) builder.append(',');
            Optional<TaMasterCd> opt = masterRepo.findById(license.trim());
            builder.append(opt.isPresent() && opt.get().getDecode() != null ? opt.get().getDecode() : license.trim());
        }
        return builder.toString();
    }

    private Date parseDate(String value) {
        if (value == null || value.isEmpty()) return null;
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(value);
        } catch (Exception ignored) {
            return null;
        }
    }

    @GetMapping("/tenants/{seqNo}/privileged-users")
    public Map<String, Object> privilegedUsers(@PathVariable int seqNo) {
        return directory.privilegedUsers(seqNo);
    }

    @GetMapping("/overview/usage")
    public Map<String, Object> overviewUsage() {
        return usageReports.portfolio();
    }

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        List<TaOfficeInfo> tenants = tenantRepo.findAll();
        int activeTenants = 0;
        int users = 0, admins = 0, licenseUsed = 0, licenseTotal = 0, domainsVerified = 0, domainsTotal = 0, alerts = 0;
        List<Map<String, Object>> risk = new ArrayList<Map<String, Object>>();
        for (TaOfficeInfo tenant : tenants) {
            if (Boolean.TRUE.equals(tenant.getArchived())) continue;
            activeTenants++;
            Map<String, Object> dto = tenantDto(tenant);
            users += (Integer) dto.get("users");
            admins += (Integer) dto.get("admins");
            licenseUsed += (Integer) dto.get("licenseUsed");
            licenseTotal += (Integer) dto.get("licenseTotal");
            domainsVerified += (Integer) dto.get("domainsVerified");
            domainsTotal += (Integer) dto.get("domainsTotal");
            if (Boolean.TRUE.equals(dto.get("metricsAvailable")) && !"healthy".equals(dto.get("healthTone"))) {
                alerts++;
                risk.add(dto);
            }
        }
        risk.sort(Comparator.comparingInt(row -> (Integer) row.get("health")));
        if (risk.size() > 4) risk = new ArrayList<Map<String, Object>>(risk.subList(0, 4));
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("tenants", activeTenants);
        data.put("users", users);
        data.put("admins", admins);
        data.put("licenseUsed", licenseUsed);
        data.put("licenseTotal", licenseTotal);
        data.put("domainsVerified", domainsVerified);
        data.put("domainsTotal", domainsTotal);
        data.put("openAlerts", alerts);
        data.put("risk", risk);
        return Collections.singletonMap("data", data);
    }

    @GetMapping("/platform/users")
    public Map<String, Object> platformUsers() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaUser user : userRepo.findAll()) {
            rows.add(platformUserDto(user));
        }
        rows.sort(Comparator.comparingInt(row -> (Integer) row.get("seqNo")));
        return envelope(rows, Collections.<String, Object>singletonMap("total", rows.size()));
    }

    @PostMapping("/platform/users")
    public Map<String, Object> createPlatformUser(@RequestBody Map<String, Object> body) {
        String username = string(body.get("username")).trim();
        String password = string(body.get("password"));
        String role = platformRole(string(body.get("role")));
        if (username.isEmpty() || password.isEmpty()) {
            throw new GraphException(400, "INVALID_PLATFORM_USER", "username and password are required");
        }
        if (!ApiAuthController.isStrongPassword(password)) {
            throw new GraphException(400, "WEAK_PASSWORD", "Password must be at least 12 characters, or at least 8 characters with 3 character types");
        }
        if (userRepo.findByUserId(username) != null) {
            throw new GraphException(400, "PLATFORM_USER_EXISTS", "Platform user already exists");
        }
        TaUser user = new TaUser();
        user.setUserId(username);
        user.setPasswd(passwordEncoder.encode(password));
        user.setRole(role);
        user.setEnabled(true);
        if ("ADMIN".equals(role)) {
            if (!crypto.isUnlocked()) {
                throw new VaultLockedException("An administrator with a wrapped DEK must be signed in before creating another administrator");
            }
            user.setWrappedDek(crypto.wrapCurrentDek(password));
        }
        user = userRepo.save(user);
        audit.success(null, "platform.user.create", username, "Role=" + role);
        return Collections.singletonMap("data", platformUserDto(user));
    }

    @PatchMapping("/platform/users/{seqNo}")
    public Map<String, Object> updatePlatformUser(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        Optional<TaUser> opt = userRepo.findById(seqNo);
        if (!opt.isPresent()) throw new GraphException(404, "PLATFORM_USER_NOT_FOUND", "Platform user not found");
        TaUser user = opt.get();
        String previousRole = platformUserRole(user);
        boolean previousEnabled = platformEnabled(user);
        String role = body.containsKey("role") ? platformRole(string(body.get("role"))) : previousRole;
        boolean enabled = body.containsKey("enabled") ? Boolean.parseBoolean(string(body.get("enabled"))) : previousEnabled;

        if (user.getUserId().equals(currentUsername()) && !enabled) {
            throw new GraphException(400, "CANNOT_DISABLE_SELF", "You cannot disable your own platform account");
        }
        if ("ADMIN".equals(previousRole) && previousEnabled
                && (!"ADMIN".equals(role) || !enabled)) {
            if (activeAdminCount() <= 1) {
                throw new GraphException(400, "LAST_ADMIN", "At least one active platform administrator is required");
            }
            if (user.getWrappedDek() != null && !user.getWrappedDek().isEmpty() && activeWrappedAdminCount() <= 1) {
                throw new GraphException(400, "LAST_ADMIN", "At least one active administrator with an encryption key is required");
            }
        }
        String newPassword = body.containsKey("password") ? string(body.get("password")) : "";
        if (!newPassword.isEmpty()) {
            if (!ApiAuthController.isStrongPassword(newPassword)) {
                throw new GraphException(400, "WEAK_PASSWORD", "Password must be at least 12 characters, or at least 8 characters with 3 character types");
            }
            user.setPasswd(passwordEncoder.encode(newPassword));
        }
        if ("ADMIN".equals(role)) {
            if (!newPassword.isEmpty()) {
                if (!crypto.isUnlocked()) {
                    throw new VaultLockedException("An administrator with a wrapped DEK must be signed in before changing an administrator password");
                }
                user.setWrappedDek(crypto.wrapCurrentDek(newPassword));
            } else if (!"ADMIN".equals(previousRole)) {
                // A newly promoted administrator must have a wrapped DEK from the
                // outset; otherwise their first login after a restart could create
                // a new DEK and orphan existing encrypted data.
                throw new GraphException(400, "ADMIN_PASSWORD_REQUIRED",
                        "Set a new password when promoting a platform user to ADMIN");
            }
        } else {
            user.setWrappedDek(null);
        }
        user.setRole(role);
        user.setEnabled(enabled);
        userRepo.save(user);
        audit.success(null, "platform.user.update", user.getUserId(),
                previousRole + (previousEnabled ? " enabled" : " disabled") + " -> " + role + (enabled ? " enabled" : " disabled"));
        return Collections.singletonMap("data", platformUserDto(user));
    }

    @DeleteMapping("/platform/users/{seqNo}")
    public Map<String, Object> deletePlatformUser(@PathVariable int seqNo) {
        Optional<TaUser> opt = userRepo.findById(seqNo);
        if (!opt.isPresent()) throw new GraphException(404, "PLATFORM_USER_NOT_FOUND", "Platform user not found");
        TaUser user = opt.get();
        if (user.getUserId().equals(currentUsername())) {
            throw new GraphException(400, "CANNOT_DELETE_SELF", "You cannot delete your own platform account");
        }
        if ("ADMIN".equals(platformUserRole(user)) && platformEnabled(user)) {
            if (activeAdminCount() <= 1) {
                throw new GraphException(400, "LAST_ADMIN", "At least one active platform administrator is required");
            }
            if (user.getWrappedDek() != null && !user.getWrappedDek().isEmpty() && activeWrappedAdminCount() <= 1) {
                throw new GraphException(400, "LAST_ADMIN", "At least one active administrator with an encryption key is required");
            }
        }
        userRepo.delete(user);
        audit.success(null, "platform.user.delete", user.getUserId(), "Platform user deleted");
        return Collections.singletonMap("data", Collections.singletonMap("deleted", true));
    }

    private Map<String, Object> platformUserDto(TaUser user) {
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("seqNo", user.getSeqNo());
        dto.put("username", user.getUserId());
        dto.put("role", platformUserRole(user));
        dto.put("enabled", platformEnabled(user));
        return dto;
    }

    private boolean platformEnabled(TaUser user) {
        return user.getEnabled() == null || user.getEnabled();
    }

    private String platformUserRole(TaUser user) {
        String role = user.getRole() == null ? "" : user.getRole().trim().toUpperCase();
        return role.isEmpty() ? "ADMIN" : role;
    }

    private String platformRole(String role) {
        String value = role == null ? "VIEWER" : role.trim().toUpperCase();
        if (!Arrays.asList("ADMIN", "OPERATOR", "VIEWER").contains(value)) {
            throw new GraphException(400, "INVALID_PLATFORM_ROLE", "Role must be ADMIN, OPERATOR, or VIEWER");
        }
        return value;
    }

    private int activeWrappedAdminCount() {
        int count = 0;
        for (TaUser user : userRepo.findAll()) {
            if ("ADMIN".equals(platformUserRole(user)) && platformEnabled(user)
                    && user.getWrappedDek() != null && !user.getWrappedDek().isEmpty()) {
                count++;
            }
        }
        return count;
    }

    private long activeAdminCount() {
        long count = 0;
        for (TaUser user : userRepo.findAll()) {
            if ("ADMIN".equals(platformUserRole(user)) && platformEnabled(user)) count++;
        }
        return count;
    }

    private String currentUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "" : authentication.getName();
    }

    private boolean currentUserIsAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }

    private byte[] readV1ImportFile(MultipartFile file) {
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

    @GetMapping("/settings")
    public Map<String, Object> settings() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (String key : settingsKeys()) {
            Optional<TaMasterCd> opt = masterRepo.findById(key);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("key", key);
            boolean sensitive = settingsSensitive(key);
            String value = opt.isPresent() ? opt.get().getCd() : "";
            row.put("value", sensitive && value != null && !value.isEmpty() ? "••••••••" : value);
            row.put("configured", value != null && !value.isEmpty());
            row.put("sensitive", sensitive);
            row.put("decode", sensitive || !opt.isPresent() ? "" : opt.get().getDecode());
            rows.add(row);
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("items", rows);
        data.put("integrations", integrations());
        return Collections.singletonMap("data", data);
    }

    @PatchMapping("/settings")
    public Map<String, Object> updateSettings(@RequestBody Map<String, Object> body) {
        Object raw = body.get("items");
        if (raw instanceof List) {
            Map<String, String> values = new LinkedHashMap<String, String>();
            Map<String, String> decodes = new LinkedHashMap<String, String>();
            for (Object item : (List<?>) raw) {
                if (!(item instanceof Map)) continue;
                Map<?, ?> entry = (Map<?, ?>) item;
                String key = string(entry.get("key"));
                String value = string(entry.get("value"));
                String decode = string(entry.get("decode"));
                if (key.isEmpty() || "••••••••".equals(value)) continue;
                if (!settingsKeys().contains(key)) continue;
                values.put(key, value);
                decodes.put(key, settingsSensitive(key) ? "" : decode);
            }
            // Enabling WeChat approval, or clearing its allowlist while it is
            // enabled, would make every login fail closed and lock administrators
            // out.
            String callbackInd = values.containsKey("WX_CALLBACK_IND")
                    ? values.get("WX_CALLBACK_IND") : configValue("WX_CALLBACK_IND");
            if ("Y".equalsIgnoreCase(callbackInd)) {
                String approvers = values.containsKey("WX_APPROVER_IDS")
                        ? values.get("WX_APPROVER_IDS") : configValue("WX_APPROVER_IDS");
                if (approvers == null || approvers.trim().isEmpty()) {
                    throw new GraphException(400, "WX_APPROVER_IDS_REQUIRED",
                            "Set at least one approver in WX_APPROVER_IDS before enabling WeChat login approval");
                }
            }
            for (Map.Entry<String, String> update : values.entrySet()) {
                updateSystemInfo.updateInfo(update.getKey(), update.getValue(),
                        decodes.containsKey(update.getKey()) ? decodes.get(update.getKey()) : "");
            }
            audit.success(null, "settings.update", "ta_master_cd", "System settings updated");
        }
        return settings();
    }

    @PostMapping("/settings/reset")
    public Map<String, Object> resetSettings() {
        boolean ok = resetSystemInfo.executeSql();
        audit.success(null, "settings.reset", "ta_master_cd", String.valueOf(ok));
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("ok", ok);
        return Collections.singletonMap("data", data);
    }

    private List<String> settingsKeys() {
        List<String> keys = new ArrayList<String>();
        Collections.addAll(keys,
                "GLOBAL_REG", "FORCE_CHANGE_PASSWORD", "DEFAULT_ADMIN_ROLE_ID",
                "GEN_APP_RPT", "GEN_APP_RPT_CRON",
                "WX_CALLBACK_IND", "WX_CALLBACK_TOKEN", "WX_CORPID", "WX_CORPSECRET", "WX_AGENTID", "WX_CALLBACK_AESKEY", "WX_APPROVER_IDS",
                "CF_AUTH_EMAIL", "CF_AUTH_KEY",
                "CUSTOM_USAGE_LOCATION_IND", "DEFAULT_USAGE_LOCATION");
        for (int i = 1; i <= 20; i++) keys.add("SEARCH_ROLE_" + i);
        return keys;
    }

    private boolean settingsSensitive(String key) {
        return SecretCryptoService.isSensitiveSettingKey(key);
    }

    private Map<String, Object> integrations() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("cloudflareConfigured", configured("CF_AUTH_EMAIL") && configured("CF_AUTH_KEY"));
        data.put("wechatConfigured", configured("WX_CORPID") && configured("WX_CORPSECRET") && configured("WX_AGENTID"));
        data.put("wechatEnabled", "Y".equalsIgnoreCase(configValue("WX_CALLBACK_IND")));
        int activeTenants = 0;
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (!Boolean.TRUE.equals(tenant.getArchived())) activeTenants++;
        }
        data.put("graphTenants", activeTenants);
        data.put("reportEnabled", "Y".equalsIgnoreCase(configValue("GEN_APP_RPT")));
        return data;
    }

    private boolean configured(String key) {
        String value = configValue(key);
        return value != null && !value.isEmpty();
    }

    private String configValue(String key) {
        Optional<TaMasterCd> opt = masterRepo.findById(key);
        return opt.isPresent() ? opt.get().getCd() : "";
    }

    @GetMapping("/notifications")
    public Map<String, Object> notifications() {
        List<Map<String, Object>> rows = notificationRows();
        int unread = 0;
        for (Map<String, Object> row : rows) if (!Boolean.TRUE.equals(row.get("read"))) unread++;
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        meta.put("unread", unread);
        return envelope(rows, meta);
    }

    @PostMapping("/notifications/read")
    public Map<String, Object> readNotifications(@RequestBody Map<String, Object> body) {
        Object raw = body.get("ids");
        if (raw instanceof List) {
            for (Object id : (List<?>) raw) markNotificationRead(string(id));
        }
        return notifications();
    }

    @PostMapping("/notifications/read-all")
    public Map<String, Object> readAllNotifications() {
        for (Map<String, Object> row : notificationRows()) markNotificationRead(string(row.get("id")));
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
        Map<String, String> tenantNames = tenantNameMap();
        Map<String, TaTenantMetric> metrics = metricMap();
        Set<String> readIds = new HashSet<String>();
        for (TaNotificationRead read : notificationReadRepo.findAll()) readIds.add(read.getId());
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (Boolean.TRUE.equals(tenant.getArchived())) continue;
            Map<String, Object> dto = tenantDto(tenant, metrics.get(tenant.getTenantId()));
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
            row.put("tenant", tenantNames.getOrDefault(event.getTenantId() == null ? "" : event.getTenantId(), "—"));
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
            row.put("tenant", tenantNames.getOrDefault(job.getTenantId() == null ? "" : job.getTenantId(), "—"));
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
        Map<String, String> tenantNames = tenantNameMap();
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
                rows.add(auditRow(event, tenantNames));
            }
        } else {
            List<Map<String, Object>> filtered = new ArrayList<Map<String, Object>>();
            for (TaAuditEvent event : auditRepo.findTop1000ByOrderByCreatedAtDesc()) {
                if (tenantId != null && !tenantId.isEmpty() && !tenantId.equals(event.getTenantId())) continue;
                if (actor != null && !actor.isEmpty() && !contains(event.getActor(), actor)) continue;
                if (action != null && !action.isEmpty() && !contains(event.getAction(), action)) continue;
                if (target != null && !target.isEmpty() && !contains(event.getTarget(), target)) continue;
                filtered.add(auditRow(event, tenantNames));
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
        return envelope(rows, meta);
    }

    @PostMapping("/reports/run")
    public Map<String, Object> runReport(@RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        if (body != null && body.get("seqNos") != null) payload.put("seqNos", body.get("seqNos"));
        TaJob job = jobService.submit("report.health", "", payload);
        audit.success(null, "report.run", "tenant.health", job.getId());
        return Collections.singletonMap("data", jobDto(job));
    }

    @GetMapping(value = "/reports/runs/{seqNo}/download", produces = "text/csv")
    public ResponseEntity<String> downloadReport(@PathVariable int seqNo) {
        Optional<TaAppRpt> opt = reportRepo.findById(seqNo);
        if (!opt.isPresent()) return ResponseEntity.status(404).body("Report not found");
        TaAppRpt report = opt.get();
        StringBuilder csv = new StringBuilder();
        csv.append("tenantId,appId,remarks,reportDate,totalUser,totalGlobalAdmin,enableGlobalAdmin,disableGlobalAdmin,spo\n");
        csv.append(csv(report.getTenantId())).append(',')
                .append(csv(mask(report.getAppId()))).append(',')
                .append(csv(report.getRemarks())).append(',')
                .append(csv(String.valueOf(report.getRptDt()))).append(',')
                .append(csv(report.getTotalUser())).append(',')
                .append(csv(report.getTotalGlobalAdmin())).append(',')
                .append(csv(report.getEnableGlobalAdmin())).append(',')
                .append(csv(report.getDisableGloablAdmin())).append(',')
                .append(csv(report.getSpo())).append('\n');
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
        Set<String> activeIds = activeTenantIds();
        if ("license".equals(normalized)) {
            csv.append("tenant,tenantId,date,assigned,total,utilizationPercent\n");
            Map<String, String> names = tenantNamesByGraphId();
            for (TaTenantMetricDaily row : metricDailyRepo.findAllByOrderBySnapshotDateAsc()) {
                if (!activeIds.contains(row.getTenantId())) continue;
                int utilization = row.getLicenseTotal() == 0 ? 0 : Math.round(row.getLicenseUsed() * 100f / row.getLicenseTotal());
                csv.append(csv(names.get(row.getTenantId()))).append(',')
                        .append(csv(row.getTenantId())).append(',')
                        .append(csv(row.getSnapshotDate())).append(',')
                        .append(row.getLicenseUsed()).append(',')
                        .append(row.getLicenseTotal()).append(',')
                        .append(utilization).append('\n');
            }
        } else if ("users".equals(normalized)) {
            csv.append("tenant,tenantId,date,users,admins,domainsVerified,domainsTotal\n");
            Map<String, String> names = tenantNamesByGraphId();
            for (TaTenantMetricDaily row : metricDailyRepo.findAllByOrderBySnapshotDateAsc()) {
                if (!activeIds.contains(row.getTenantId())) continue;
                csv.append(csv(names.get(row.getTenantId()))).append(',')
                        .append(csv(row.getTenantId())).append(',')
                        .append(csv(row.getSnapshotDate())).append(',')
                        .append(row.getUsers()).append(',')
                        .append(row.getAdmins()).append(',')
                        .append(row.getDomainsVerified()).append(',')
                        .append(row.getDomainsTotal()).append('\n');
            }
        } else if ("audit".equals(normalized)) {
            csv.append("time,actor,tenantId,tenant,action,target,result,detail\n");
            for (TaAuditEvent event : auditRepo.findTop1000ByOrderByCreatedAtDesc()) {
                csv.append(csv(String.valueOf(event.getCreatedAt()))).append(',')
                        .append(csv(event.getActor())).append(',')
                        .append(csv(event.getTenantId())).append(',')
                        .append(csv(tenantName(event.getTenantId()))).append(',')
                        .append(csv(event.getAction())).append(',')
                        .append(csv(event.getTarget())).append(',')
                        .append(csv(event.getResult())).append(',')
                        .append(csv(event.getDetail())).append('\n');
            }
        } else {
            return ResponseEntity.status(404).header("Content-Disposition", "attachment; filename=o365-report.txt").body("Unsupported report type: " + normalized);
        }
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=o365-" + normalized + "-report.csv")
                .header("Cache-Control", "no-store")
                .body(csv.toString());
    }

    private Set<String> activeTenantIds() {
        Set<String> ids = new HashSet<String>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (!Boolean.TRUE.equals(tenant.getArchived())) ids.add(tenant.getTenantId());
        }
        return ids;
    }

    private Map<String, String> tenantNamesByGraphId() {
        Map<String, String> names = new LinkedHashMap<String, String>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            String name = tenant.getRemarks() == null || tenant.getRemarks().isEmpty()
                    ? "Tenant " + tenant.getSeqNo() : tenant.getRemarks();
            names.put(tenant.getTenantId(), name);
        }
        return names;
    }

    @GetMapping("/reports")
    public Map<String, Object> reports() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaAppRpt report : reportRepo.findAll()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("seqNo", report.getSeqNo());
            row.put("tenantId", report.getTenantId());
            row.put("appId", mask(report.getAppId()));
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
        return envelope(rows, meta);
    }

    private Map<String, TaTenantMetric> metricMap() {
        Map<String, TaTenantMetric> map = new LinkedHashMap<String, TaTenantMetric>();
        for (TaTenantMetric m : metricRepo.findAll()) {
            map.put(m.getTenantId(), m);
        }
        return map;
    }

    private Map<String, Object> tenantDto(TaOfficeInfo tenant) {
        return tenantDto(tenant, metricRepo.findById(tenant.getTenantId()).orElse(null));
    }

    private Map<String, Object> tenantDto(TaOfficeInfo tenant, TaTenantMetric m) {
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

    private List<Map<String, Object>> reportsFor(String tenantId) {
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

    private Map<String, Object> envelope(List<Map<String, Object>> rows, Map<String, Object> meta) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", rows);
        body.put("meta", meta);
        return body;
    }

    private Map<String, Object> error(String code, String message) {
        Map<String, Object> error = new LinkedHashMap<String, Object>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", null);
        body.put("error", error);
        return body;
    }

    private String csv(String value) {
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

    private boolean contains(String value, String needle) {
        return value != null && needle != null && value.toLowerCase().contains(needle.toLowerCase());
    }

    private Map<String, Object> auditRow(TaAuditEvent event, Map<String, String> tenantNames) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", String.valueOf(event.getId()));
        row.put("tenantId", event.getTenantId());
        row.put("tenant", tenantNames.getOrDefault(event.getTenantId() == null ? "" : event.getTenantId(), "—"));
        row.put("actor", event.getActor());
        row.put("action", event.getAction());
        row.put("target", event.getTarget());
        row.put("result", event.getResult());
        row.put("detail", event.getDetail());
        row.put("createdAt", event.getCreatedAt());
        return row;
    }

    private Map<String, String> tenantNameMap() {
        Map<String, String> map = new LinkedHashMap<String, String>();
        for (TaOfficeInfo t : tenantRepo.findAll()) {
            String name = t.getRemarks();
            map.put(String.valueOf(t.getSeqNo()), name == null || name.isEmpty() ? "Tenant " + t.getSeqNo() : name);
        }
        return map;
    }

    private String tenantName(String tenantId) {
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

    private String string(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String mask(String value) {
        if (value == null || value.length() < 8) return "*****";
        return value.substring(0, 8) + "…";
    }
}
