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
    @Autowired private ApiSupport support;

    private static final String[] COLORS = {"#0F6CBD", "#8764B8", "#C50F1F", "#038387", "#107C10", "#F7630C"};

    @GetMapping("/tenants")
    public Map<String, Object> tenants(@RequestParam(defaultValue = "false") boolean includeArchived) {
        Map<String, TaTenantMetric> metrics = support.metricMap();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (!includeArchived && Boolean.TRUE.equals(tenant.getArchived())) continue;
            rows.add(support.tenantDto(tenant, metrics.get(tenant.getTenantId())));
        }
        rows.sort(Comparator.comparingInt(row -> Integer.parseInt(String.valueOf(row.get("id")))));
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        return support.envelope(rows, meta);
    }

    @PostMapping("/tenants")
    public Map<String, Object> createTenant(@RequestBody Map<String, Object> body) {
        TaOfficeInfo created = tenantAdmin.create(body);
        audit.success(String.valueOf(created.getSeqNo()), "tenant.create", created.getRemarks(), "Tenant created and initial sync attempted");
        return Collections.singletonMap("data", support.tenantDto(created));
    }

    @PostMapping(value = "/tenants/import/v1/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> previewV1Import(@RequestParam("file") MultipartFile file) {
        if (!rateLimitService.allow("v1-import-preview:" + support.currentUsername(), 20, 10 * 60 * 1000L)) {
            throw new GraphException(429, "RATE_LIMITED", "Too many preview attempts. Try again later.");
        }
        return Collections.singletonMap("data", v1TenantImport.preview(support.readV1ImportFile(file)));
    }

    @PostMapping(value = "/tenants/import/v1", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> importV1(@RequestParam("file") MultipartFile file) {
        if (!rateLimitService.allow("v1-import:" + support.currentUsername(), 5, 10 * 60 * 1000L)) {
            throw new GraphException(429, "RATE_LIMITED", "Too many import attempts. Try again later.");
        }
        Map<String, Object> result = v1TenantImport.apply(support.readV1ImportFile(file));
        audit.success(null, "tenant.import.v1", "O365 v1 export",
                "created=" + result.get("created") + " skipped=" + result.get("skipped")
                        + " invalid=" + result.get("invalid"));
        return Collections.singletonMap("data", result);
    }

    @PostMapping("/tenants/validate")
    public Map<String, Object> validateCredentials(@RequestBody Map<String, Object> body) {
        return Collections.singletonMap("data", tenantAdmin.validateCredentials(
                support.string(body.get("tenantId")), support.string(body.get("appId")), support.string(body.get("secretId"))));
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
        return Collections.singletonMap("data", support.tenantDto(updated));
    }

    @PatchMapping("/tenants/{seqNo}/license-scope")
    public Map<String, Object> updateLicenseScope(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        TaOfficeInfo updated = tenantAdmin.updateLicenseScope(seqNo, body);
        audit.success(String.valueOf(seqNo), "tenant.update", updated.getRemarks(), "License usage scope updated");
        return Collections.singletonMap("data", support.tenantDto(updated));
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
        if (!opt.isPresent()) return ResponseEntity.status(404).body(support.error("TENANT_NOT_FOUND", "Tenant not found"));
        Map<String, Object> dto = support.tenantDto(opt.get());
        dto.put("reports", support.reportsFor(opt.get().getTenantId()));
        return ResponseEntity.ok(Collections.singletonMap("data", dto));
    }

    @PostMapping("/tenants/{seqNo}/secret/reveal")
    public ResponseEntity<Map<String, Object>> revealSecret(@PathVariable int seqNo,
                                                             @RequestBody Map<String, Object> body) {
        Optional<TaOfficeInfo> opt = tenantRepo.findById(seqNo);
        if (!opt.isPresent()) return ResponseEntity.status(404).body(support.error("TENANT_NOT_FOUND", "Tenant not found"));
        TaOfficeInfo tenant = opt.get();
        if (tenant.getSecretId() == null || tenant.getSecretId().isEmpty()) {
            return ResponseEntity.status(404).body(support.error("SECRET_NOT_FOUND", "No stored client secret for this tenant"));
        }
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null || current instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.status(401).body(support.error("UNAUTHORIZED", "Authentication required"));
        }
        String password = support.string(body.get("password"));
        if (password.isEmpty()) {
            return ResponseEntity.status(400).body(support.error("INVALID_REQUEST", "password is required"));
        }
        if (!rateLimitService.allow("reveal-secret:" + current.getName(), 5, 5 * 60 * 1000L)) {
            return ResponseEntity.status(429).body(support.error("RATE_LIMITED", "Too many secret reveal attempts. Try again later."));
        }
        TaUser dbUser = userRepo.findByUserId(current.getName());
        if (dbUser == null || !Boolean.TRUE.equals(dbUser.getEnabled()) || dbUser.getPasswd() == null
                || !passwordEncoder.matches(password, dbUser.getPasswd())) {
            audit.failure(String.valueOf(seqNo), "tenant.secret.reveal", tenant.getRemarks(), "Re-authentication failed");
            return ResponseEntity.status(401).body(support.error("REAUTH_FAILED", "Current administrator password is incorrect"));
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
        if (!opt.isPresent()) return ResponseEntity.status(404).body(support.error("TENANT_NOT_FOUND", "Tenant not found"));
        int safeDays = Math.min(90, Math.max(1, days));
        String from = LocalDate.now().minusDays(safeDays - 1L).toString();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaTenantMetricDaily row : metricDailyRepo.findByTenantIdAndSnapshotDateGreaterThanEqualOrderBySnapshotDateAsc(opt.get().getTenantId(), from)) {
            rows.add(historyDto(row));
        }
        return ResponseEntity.ok(support.envelope(rows, Collections.<String, Object>singletonMap("total", rows.size())));
    }

    @GetMapping("/overview/history")
    public Map<String, Object> overviewHistory(@RequestParam(defaultValue = "30") int days) {
        int safeDays = Math.min(90, Math.max(1, days));
        String from = LocalDate.now().minusDays(safeDays - 1L).toString();
        Set<String> activeTenantIds = support.activeTenantIds();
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
        return support.envelope(rows, Collections.<String, Object>singletonMap("total", rows.size()));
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
        if (!opt.isPresent()) return ResponseEntity.status(404).body(support.error("TENANT_NOT_FOUND", "Tenant not found"));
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
        return Collections.singletonMap("data", support.tenantDto(tenant));
    }

    @PostMapping("/tenants/{seqNo}/unarchive")
    public Map<String, Object> unarchiveTenant(@PathVariable int seqNo) {
        TaOfficeInfo tenant = tenantAdmin.unarchive(seqNo);
        audit.success(String.valueOf(seqNo), "tenant.unarchive", tenant.getRemarks(), "Tenant restored from archive");
        return Collections.singletonMap("data", support.tenantDto(tenant));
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
        String target = support.string(body.get("upn"));
        audit.success(String.valueOf(seqNo), "user.create", target, "User created");
        return result;
    }

    @PatchMapping("/tenants/{seqNo}/users/{userId}")
    public Map<String, Object> updateUser(@PathVariable int seqNo, @PathVariable String userId,
                                          @RequestBody Map<String, Object> body) {
        if (body.containsKey("role") && !support.currentUserIsAdmin()) {
            throw new GraphException(403, "ROLE_FORBIDDEN", "Only administrators can change directory roles");
        }
        Map<String, Object> result = directory.updateUser(seqNo, userId, body);
        String detail;
        if (body.containsKey("role")) {
            detail = "Role set to " + support.string(body.get("role"));
        } else if (body.containsKey("status")) {
            detail = "Status set to " + support.string(body.get("status"));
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
        if (!rateLimitService.allow("tenant-sync-all:" + support.currentUsername(), 3, 10 * 60 * 1000L)) {
            throw new GraphException(429, "RATE_LIMITED", "Too many sync requests. Try again later.");
        }
        TaJob job = jobService.submit("tenant.sync", "", new LinkedHashMap<String, Object>());
        audit.success(null, "tenant.sync.all", "Microsoft Graph", job.getId());
        return Collections.singletonMap("data", support.jobDto(job));
    }

    @PostMapping("/tenants/{seqNo}/sync")
    public Map<String, Object> sync(@PathVariable int seqNo) {
        Map<String, Object> result = directory.refreshMetrics(seqNo);
        audit.success(String.valueOf(seqNo), "tenant.sync", "Microsoft Graph", "Metrics refreshed");
        return result;
    }

    @PostMapping("/tenants/{seqNo}/jobs")
    public Map<String, Object> submitJob(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        String type = support.string(body.get("type"));
        Map<String, Object> payload = new LinkedHashMap<String, Object>(body);
        payload.remove("type");
        TaJob job = jobService.submit(type, String.valueOf(seqNo), payload);
        audit.success(String.valueOf(seqNo), "job.submit", type, job.getId());
        return Collections.singletonMap("data", support.jobDto(job));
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
            filtered.add(support.jobDto(job));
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
        return support.envelope(from >= total ? new ArrayList<Map<String, Object>>() : new ArrayList<Map<String, Object>>(filtered.subList(from, to)), meta);
    }

    @DeleteMapping("/jobs/{id}")
    public ResponseEntity<Map<String, Object>> deleteJob(@PathVariable String id) {
        Optional<TaJob> existing = jobRepo.findById(id);
        if (!existing.isPresent()) return ResponseEntity.status(404).body(support.error("JOB_NOT_FOUND", "Job not found"));
        if (!jobService.isTerminal(existing.get().getStatus())) {
            return ResponseEntity.status(409).body(support.error("JOB_ACTIVE", "Cancel the job before deleting it"));
        }
        jobRepo.deleteById(id);
        return ResponseEntity.ok(Collections.singletonMap("data", Collections.singletonMap("deleted", true)));
    }

    @GetMapping("/jobs/{id}")
    public ResponseEntity<Map<String, Object>> job(@PathVariable String id) {
        Optional<TaJob> job = jobRepo.findById(id);
        if (!job.isPresent()) return ResponseEntity.status(404).body(support.error("JOB_NOT_FOUND", "Job not found"));
        return ResponseEntity.ok(Collections.singletonMap("data", support.jobDto(job.get())));
    }

    @PostMapping("/jobs/{id}/cancel")
    public ResponseEntity<Map<String, Object>> cancelJob(@PathVariable String id) {
        if (!jobRepo.existsById(id)) return ResponseEntity.status(404).body(support.error("JOB_NOT_FOUND", "Job not found"));
        boolean ok = jobService.cancel(id);
        audit.success(null, "job.cancel", id, String.valueOf(ok));
        return ResponseEntity.ok(Collections.singletonMap("data", Collections.singletonMap("ok", ok)));
    }

    @PostMapping("/jobs/{id}/retry")
    public ResponseEntity<Map<String, Object>> retryJob(@PathVariable String id) {
        Optional<TaJob> existing = jobRepo.findById(id);
        if (!existing.isPresent()) return ResponseEntity.status(404).body(support.error("JOB_NOT_FOUND", "Job not found"));
        if (!jobService.isTerminal(existing.get().getStatus())) {
            return ResponseEntity.status(409).body(support.error("JOB_ACTIVE", "Only finished jobs can be retried"));
        }
        TaJob job = jobService.retry(id);
        if (job == null) return ResponseEntity.status(404).body(support.error("JOB_NOT_FOUND", "Job not found"));
        audit.success(job.getTenantId(), "job.retry", id, job.getId());
        return ResponseEntity.ok(Collections.singletonMap("data", support.jobDto(job)));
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
        audit.success(String.valueOf(seqNo), "license.assign", support.string(body.get("userId")),
                "add=" + support.string(body.get("add")) + " remove=" + support.string(body.get("remove")));
        return result;
    }

    @GetMapping("/tenants/{seqNo}/domains")
    public Map<String, Object> domains(@PathVariable int seqNo) {
        return directory.domains(seqNo);
    }

    @PostMapping("/tenants/{seqNo}/domains")
    public Map<String, Object> addDomain(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        String domain = support.string(body.get("domain"));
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
        audit.success(String.valueOf(seqNo), "application.create", support.string(body.get("displayName")), "Application created with initial secret");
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
        return support.envelope(rows, Collections.<String, Object>singletonMap("total", rows.size()));
    }

    @PostMapping("/tenants/{seqNo}/invitations")
    public Map<String, Object> createInvitations(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        int count = 1;
        try {
            count = Math.min(100, Math.max(1, Integer.parseInt(support.string(body.get("count")))));
        } catch (NumberFormatException ignored) {
            count = 1;
        }
        Object rawLicenses = body.get("licenses");
        String licenses = "";
        if (rawLicenses instanceof List) {
            StringBuilder builder = new StringBuilder();
            for (Object item : (List<?>) rawLicenses) {
                if (builder.length() > 0) builder.append(',');
                builder.append(support.string(item));
            }
            licenses = builder.toString();
        } else {
            licenses = support.string(rawLicenses);
        }
        String licensesCn = licenseNames(licenses);
        Date start = parseDate(support.string(body.get("startDt")));
        Date end = parseDate(support.string(body.get("endDt")));
        String suffix = support.string(body.get("suffix"));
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
        return support.envelope(created, Collections.<String, Object>singletonMap("total", created.size()));
    }

    @PostMapping("/tenants/{seqNo}/invitations/{id}/revoke")
    public ResponseEntity<Map<String, Object>> revokeInvitation(@PathVariable int seqNo, @PathVariable String id) {
        return deleteInvitation(seqNo, id);
    }

    @DeleteMapping("/tenants/{seqNo}/invitations/{id}")
    public ResponseEntity<Map<String, Object>> deleteInvitation(@PathVariable int seqNo, @PathVariable String id) {
        Optional<TaInviteInfo> opt = inviteRepo.findById(id);
        if (!opt.isPresent() || opt.get().getSeqNo() != seqNo) {
            return ResponseEntity.status(404).body(support.error("INVITATION_NOT_FOUND", "Invitation not found"));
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
            Map<String, Object> dto = support.tenantDto(tenant);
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

}
