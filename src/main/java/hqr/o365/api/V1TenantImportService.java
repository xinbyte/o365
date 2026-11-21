package hqr.o365.api;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.imports.V1TenantCsvParser;

/**
 * Imports tenant/app credentials from the CSV exported by O365 v1.
 *
 * <p>The v1 password column is intentionally ignored. Existing tenant IDs are
 * skipped rather than updated, so an import cannot silently replace a working
 * credential. Client secrets are written through the normal encrypted entity
 * converter and are never returned in preview or result payloads.</p>
 */
@Service
public class V1TenantImportService {

    private static final int PREVIEW_DETAIL_LIMIT = 200;

    @Autowired
    private TaOfficeInfoRepo tenantRepo;

    @Autowired
    private SecretCryptoService crypto;

    public Map<String, Object> preview(byte[] bytes) {
        V1TenantCsvParser.ParseResult parsed = V1TenantCsvParser.parse(bytes);
        Set<String> existing = existingTenantIds();
        Set<String> seen = new HashSet<String>();
        int ready = 0;
        int duplicate = 0;
        int invalid = 0;
        List<Map<String, Object>> details = new ArrayList<Map<String, Object>>();

        for (V1TenantCsvParser.Row row : parsed.rows) {
            String status;
            String message = "";
            if (row.error != null) {
                status = "invalid";
                message = row.error;
                invalid++;
            } else {
                String key = row.tenantId.toLowerCase(Locale.ROOT);
                if (existing.contains(key)) {
                    status = "duplicate";
                    message = "Tenant ID already exists in this installation";
                    duplicate++;
                } else if (!seen.add(key)) {
                    status = "duplicate";
                    message = "Duplicate tenant ID in the uploaded file";
                    duplicate++;
                } else {
                    status = "ready";
                    ready++;
                }
            }
            if (details.size() < PREVIEW_DETAIL_LIMIT) {
                Map<String, Object> detail = new LinkedHashMap<String, Object>();
                detail.put("line", row.line);
                detail.put("tenantId", row.tenantId);
                detail.put("appId", row.appId);
                detail.put("userId", row.userId);
                detail.put("remarks", row.remarks);
                detail.put("status", status);
                detail.put("message", message);
                details.add(detail);
            }
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("source", "O365 v1 export_app_info.csv");
        result.put("encoding", parsed.encoding);
        result.put("totalRows", parsed.totalRows);
        result.put("ready", ready);
        result.put("duplicate", duplicate);
        result.put("invalid", invalid);
        result.put("details", details);
        result.put("detailsTruncated", parsed.totalRows > details.size());
        return result;
    }

    @Transactional
    public Map<String, Object> apply(byte[] bytes) {
        if (!crypto.isUnlocked()) {
            throw new VaultLockedException("Encryption vault is locked. An administrator must sign in to unlock it.");
        }

        V1TenantCsvParser.ParseResult parsed = V1TenantCsvParser.parse(bytes);
        Set<String> existing = existingTenantIds();
        Set<String> seen = new HashSet<String>();
        boolean selected = !tenantRepo.findBySelected("是").isEmpty();
        int created = 0;
        int skipped = 0;
        int invalid = 0;
        String selectedTenantId = null;

        for (V1TenantCsvParser.Row row : parsed.rows) {
            if (row.error != null) {
                invalid++;
                continue;
            }
            String key = row.tenantId.toLowerCase(Locale.ROOT);
            if (existing.contains(key) || !seen.add(key)) {
                skipped++;
                continue;
            }

            TaOfficeInfo tenant = new TaOfficeInfo();
            tenant.setUserId(row.userId == null || row.userId.isEmpty() ? null : row.userId);
            tenant.setPasswd(null); // v1's per-tenant password is not migrated.
            tenant.setTenantId(row.tenantId);
            tenant.setAppId(row.appId);
            tenant.setSecretId(row.secretId);
            tenant.setRemarks(row.remarks == null || row.remarks.isEmpty()
                    ? "Imported " + row.tenantId : row.remarks);
            tenant.setCreateDt(new Date());
            tenant.setLastUpdateDt(new Date());
            tenant.setLastUpdateId("o365-v1-import");
            tenant.setSelected(selected ? "否" : "是");
            if (!selected) {
                selected = true;
                selectedTenantId = row.tenantId;
            }
            tenantRepo.saveAndFlush(tenant);
            created++;
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("totalRows", parsed.totalRows);
        result.put("created", created);
        result.put("skipped", skipped);
        result.put("invalid", invalid);
        result.put("selectedTenantId", selectedTenantId);
        return result;
    }

    private Set<String> existingTenantIds() {
        Set<String> existing = new HashSet<String>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (tenant.getTenantId() != null && !tenant.getTenantId().trim().isEmpty()) {
                existing.add(tenant.getTenantId().trim().toLowerCase(Locale.ROOT));
            }
        }
        return existing;
    }
}
