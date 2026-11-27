package hqr.o365.api;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphException;

/**
 * Reads Microsoft Graph usage reports (CSV) for a single tenant and turns the
 * report into a small, UI-friendly summary. Reports are never invented: when
 * Graph rejects the request, the summary is marked unavailable with the error.
 */
@Service
public class GraphUsageReportService {

    private static final long CACHE_MILLIS = 10 * 60 * 1000L;

    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private GraphClient graph;

    private final Map<String, CachedUsage> usageCache = new ConcurrentHashMap<String, CachedUsage>();
    private final ExecutorService reportPool = new ThreadPoolExecutor(
            4, 4, 30L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<Runnable>(128),
            r -> {
                Thread t = new Thread(r, "o365-usage-");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.CallerRunsPolicy());

    @PreDestroy
    public void shutdown() {
        reportPool.shutdownNow();
    }

    private static final class CachedUsage {
        private final Map<String, Object> data;
        private final long expiresAt;

        private CachedUsage(Map<String, Object> data, long expiresAt) {
            this.data = data;
            this.expiresAt = expiresAt;
        }
    }

    public Map<String, Object> summary(int seqNo) {
        return summaryAsync(tenant(seqNo)).join();
    }

    private CompletableFuture<Map<String, Object>> summaryAsync(TaOfficeInfo tenant) {
        String cacheKey = tenant.getTenantId() == null ? String.valueOf(tenant.getSeqNo()) : tenant.getTenantId();
        long now = System.currentTimeMillis();
        CachedUsage cached = usageCache.get(cacheKey);
        if (cached != null && cached.expiresAt > now) {
            return CompletableFuture.completedFuture(Collections.singletonMap("data", cached.data));
        }
        CompletableFuture<Map<String, Object>> fMail = CompletableFuture.supplyAsync(() -> safely(() -> mailbox(tenant)), reportPool);
        CompletableFuture<Map<String, Object>> fOd = CompletableFuture.supplyAsync(() -> safely(() -> oneDrive(tenant)), reportPool);
        CompletableFuture<Map<String, Object>> fSp = CompletableFuture.supplyAsync(() -> safely(() -> sharePoint(tenant)), reportPool);
        return CompletableFuture.allOf(fMail, fOd, fSp).thenApply(ignored -> {
            Map<String, Object> mailbox = fMail.join();
            Map<String, Object> oneDrive = fOd.join();
            Map<String, Object> sharePoint = fSp.join();
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("scope", "tenant");
            data.put("mailbox", mailbox);
            data.put("oneDrive", oneDrive);
            data.put("sharePoint", sharePoint);
            boolean anyAvailable = Boolean.TRUE.equals(mailbox.get("available"))
                    || Boolean.TRUE.equals(oneDrive.get("available"))
                    || Boolean.TRUE.equals(sharePoint.get("available"));
            if (anyAvailable) {
                long cacheNow = System.currentTimeMillis();
                if (usageCache.size() >= 512) {
                    usageCache.entrySet().removeIf(e -> e.getValue().expiresAt <= cacheNow);
                    if (usageCache.size() >= 512) usageCache.clear();
                }
                usageCache.put(cacheKey, new CachedUsage(data, cacheNow + CACHE_MILLIS));
            }
            return Collections.singletonMap("data", data);
        });
    }

    public Map<String, Object> portfolio() {
        List<TaOfficeInfo> tenants = new ArrayList<TaOfficeInfo>();
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (!Boolean.TRUE.equals(tenant.getArchived())) tenants.add(tenant);
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("scope", "portfolio");
        data.put("tenants", tenants.size());
        UsageAggregate mailbox = new UsageAggregate("mailbox");
        UsageAggregate oneDrive = new UsageAggregate("oneDrive");
        UsageAggregate sharePoint = new UsageAggregate("sharePoint");
        List<CompletableFuture<Map<String, Object>>> futures = new ArrayList<CompletableFuture<Map<String, Object>>>(tenants.size());
        for (TaOfficeInfo tenant : tenants) {
            futures.add(summaryAsync(tenant));
        }
        for (CompletableFuture<Map<String, Object>> future : futures) {
            Map<String, Object> result = future.join();
            Object raw = result.get("data");
            if (!(raw instanceof Map)) continue;
            Map<?, ?> summary = (Map<?, ?>) raw;
            mailbox.add(summary.get("mailbox"));
            oneDrive.add(summary.get("oneDrive"));
            sharePoint.add(summary.get("sharePoint"));
        }
        data.put("mailbox", mailbox.dto());
        data.put("oneDrive", oneDrive.dto());
        data.put("sharePoint", sharePoint.dto());
        return Collections.singletonMap("data", data);
    }

    private static final class UsageAggregate {
        private final String type;
        private boolean available;
        private int reports;
        private int accounts;
        private int active;
        private int inactive;
        private long itemCount;
        private long activeItemCount;
        private long storageBytes;
        private long storageAllocatedBytes;

        private UsageAggregate(String type) {
            this.type = type;
        }

        private void add(Object value) {
            if (!(value instanceof Map)) return;
            Map<?, ?> report = (Map<?, ?>) value;
            if (!Boolean.TRUE.equals(report.get("available"))) return;
            available = true;
            reports++;
            accounts += number(report.get("accounts"));
            active += number(report.get("active"));
            inactive += number(report.get("inactive"));
            itemCount += number(report.get("itemCount"));
            activeItemCount += number(report.get("activeItemCount"));
            storageBytes += number(report.get("storageBytes"));
            storageAllocatedBytes += number(report.get("storageAllocatedBytes"));
        }

        private Map<String, Object> dto() {
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("available", available);
            out.put("type", type);
            out.put("reports", reports);
            out.put("accounts", accounts);
            out.put("sites", "sharePoint".equals(type) ? accounts : null);
            out.put("active", active);
            out.put("inactive", inactive);
            out.put("itemCount", itemCount);
            out.put("activeItemCount", activeItemCount);
            out.put("storageBytes", storageBytes);
            out.put("storageAllocatedBytes", storageAllocatedBytes);
            return out;
        }
    }

    private static long number(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    public String csv(int seqNo, String type) {
        TaOfficeInfo tenant = tenant(seqNo);
        if ("mailbox".equalsIgnoreCase(type)) {
            return sanitizeCsv(graph.getText(tenant, "/reports/getMailboxUsageDetail(period='D7')", null));
        }
        if ("onedrive".equalsIgnoreCase(type)) {
            return sanitizeCsv(graph.getText(tenant, "/reports/getOneDriveUsageAccountDetail(period='D7')", null));
        }
        if ("sharepoint".equalsIgnoreCase(type)) {
            return sanitizeCsv(graph.getText(tenant, "/reports/getSharePointSiteUsageDetail(period='D7')", null));
        }
        throw new GraphException(400, "UNSUPPORTED_USAGE_REPORT", "Usage report must be mailbox, onedrive or sharepoint");
    }

    private String sanitizeCsv(String raw) {
        try {
            List<List<String>> rows = parse(raw);
            StringBuilder out = new StringBuilder();
            for (List<String> row : rows) {
                for (int i = 0; i < row.size(); i++) {
                    if (i > 0) out.append(',');
                    String value = row.get(i);
                    if (value != null && !value.isEmpty()) {
                        char first = value.charAt(0);
                        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                            value = "'" + value;
                        }
                    }
                    out.append('"').append(value == null ? "" : value.replace("\"", "\"\"")).append('"');
                }
                out.append('\n');
            }
            return "\uFEFF" + out.toString();
        } catch (Exception ignored) {
            return "\uFEFF" + raw;
        }
    }

    private Map<String, Object> mailbox(TaOfficeInfo tenant) {
        String csv = graph.getText(tenant, "/reports/getMailboxUsageDetail(period='D7')", null);
        List<List<String>> rows = parse(csv);
        if (rows.size() < 2) return empty("mailbox", "No mailbox usage rows returned");
        Map<String, Integer> header = header(rows.get(0));
        int upn = index(header, "mailbox owner upn", "owner principal name", "user principal name");
        int name = index(header, "display name", "owner display name");
        int deleted = index(header, "is deleted");
        int last = index(header, "last activity date");
        int items = index(header, "item count");
        int storage = index(header, "storage used (byte)", "storage used");
        int refresh = index(header, "report refresh date");
        List<Map<String, Object>> all = new ArrayList<Map<String, Object>>();
        String refreshedAt = "";
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (isTrue(value(row, deleted))) continue;
            if (refreshedAt.isEmpty()) refreshedAt = value(row, refresh);
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("name", value(row, name));
            item.put("upn", value(row, upn));
            item.put("lastActivity", value(row, last));
            item.put("itemCount", number(value(row, items)));
            item.put("storageBytes", number(value(row, storage)));
            all.add(item);
        }
        return summarize("mailbox", refreshedAt, all);
    }

    private Map<String, Object> oneDrive(TaOfficeInfo tenant) {
        String csv = graph.getText(tenant, "/reports/getOneDriveUsageAccountDetail(period='D7')", null);
        List<List<String>> rows = parse(csv);
        if (rows.size() < 2) return empty("oneDrive", "No OneDrive usage rows returned");
        Map<String, Integer> header = header(rows.get(0));
        int upn = index(header, "owner principal name", "user principal name");
        int name = index(header, "owner display name", "display name");
        int deleted = index(header, "is deleted");
        int last = index(header, "last activity date");
        int used = index(header, "storage used (byte)", "storage used");
        int allocated = index(header, "storage allocated (byte)", "storage allocated");
        int refresh = index(header, "report refresh date");
        List<Map<String, Object>> all = new ArrayList<Map<String, Object>>();
        String refreshedAt = "";
        long storageAllocated = 0;
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (isTrue(value(row, deleted))) continue;
            if (refreshedAt.isEmpty()) refreshedAt = value(row, refresh);
            long usedBytes = number(value(row, used));
            long allocatedBytes = number(value(row, allocated));
            storageAllocated += allocatedBytes;
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("name", value(row, name));
            item.put("upn", value(row, upn));
            item.put("lastActivity", value(row, last));
            item.put("storageBytes", usedBytes);
            item.put("allocatedBytes", allocatedBytes);
            all.add(item);
        }
        Map<String, Object> summary = summarize("oneDrive", refreshedAt, all);
        summary.put("storageAllocatedBytes", storageAllocated);
        return summary;
    }

    private Map<String, Object> sharePoint(TaOfficeInfo tenant) {
        String csv = graph.getText(tenant, "/reports/getSharePointSiteUsageDetail(period='D7')", null);
        List<List<String>> rows = parse(csv);
        if (rows.size() < 2) return empty("sharePoint", "No SharePoint usage rows returned");
        Map<String, Integer> header = header(rows.get(0));
        int siteUrl = index(header, "site url", "site url (site url)");
        int ownerName = index(header, "owner display name");
        int ownerUpn = index(header, "owner principal name", "owner upn");
        int deleted = index(header, "is deleted");
        int last = index(header, "last activity date");
        int files = index(header, "file count");
        int activeFiles = index(header, "active file count");
        int used = index(header, "storage used (byte)", "storage used");
        int allocated = index(header, "storage allocated (byte)", "storage allocated");
        int refresh = index(header, "report refresh date");
        List<Map<String, Object>> all = new ArrayList<Map<String, Object>>();
        String refreshedAt = "";
        long storageAllocated = 0;
        long activeFileCount = 0;
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (isTrue(value(row, deleted))) continue;
            if (refreshedAt.isEmpty()) refreshedAt = value(row, refresh);
            String url = value(row, siteUrl);
            long usedBytes = number(value(row, used));
            long allocatedBytes = number(value(row, allocated));
            long activeFilesForSite = number(value(row, activeFiles));
            storageAllocated += allocatedBytes;
            activeFileCount += activeFilesForSite;
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("name", url);
            item.put("url", url);
            item.put("owner", value(row, ownerName));
            item.put("ownerUpn", value(row, ownerUpn));
            item.put("lastActivity", value(row, last));
            item.put("itemCount", number(value(row, files)));
            item.put("activeItemCount", activeFilesForSite);
            item.put("storageBytes", usedBytes);
            item.put("allocatedBytes", allocatedBytes);
            all.add(item);
        }
        Map<String, Object> summary = summarize("sharePoint", refreshedAt, all);
        summary.put("sites", all.size());
        summary.put("activeItemCount", activeFileCount);
        summary.put("storageAllocatedBytes", storageAllocated);
        return summary;
    }

    private Map<String, Object> summarize(String type, String refreshedAt, List<Map<String, Object>> all) {
        long storage = 0;
        long items = 0;
        int active = 0;
        LocalDate cutoff = LocalDate.now().minus(30, ChronoUnit.DAYS);
        for (Map<String, Object> item : all) {
            storage += ((Number) item.get("storageBytes")).longValue();
            Object count = item.get("itemCount");
            if (count instanceof Number) items += ((Number) count).longValue();
            if (isActive(String.valueOf(item.get("lastActivity")), cutoff)) active++;
        }
        List<Map<String, Object>> top = new ArrayList<Map<String, Object>>(all);
        top.sort(Comparator.comparingLong((Map<String, Object> item) -> ((Number) item.get("storageBytes")).longValue()).reversed());
        if (top.size() > 10) top = new ArrayList<Map<String, Object>>(top.subList(0, 10));
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("available", true);
        data.put("type", type);
        data.put("refreshedAt", refreshedAt);
        data.put("accounts", all.size());
        data.put("active", active);
        data.put("inactive", Math.max(0, all.size() - active));
        data.put("itemCount", items);
        data.put("storageBytes", storage);
        data.put("top", top);
        return data;
    }

    private Map<String, Object> empty(String type, String message) {
        return unavailable(type, message);
    }

    private Map<String, Object> unavailable(String type, String message) {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("available", false);
        data.put("type", type);
        data.put("error", message);
        return data;
    }

    private Map<String, Object> safely(ReportSupplier supplier) {
        try {
            return supplier.get();
        } catch (GraphException ex) {
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("available", false);
            data.put("error", truncate(ex.getMessage()));
            data.put("code", ex.getCode());
            return data;
        } catch (Exception ex) {
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("available", false);
            data.put("error", truncate("Usage report unavailable: " + ex.getMessage()));
            return data;
        }
    }

    private interface ReportSupplier {
        Map<String, Object> get();
    }

    private TaOfficeInfo tenant(int seqNo) {
        Optional<TaOfficeInfo> opt = tenantRepo.findById(seqNo);
        if (!opt.isPresent()) throw new GraphException(404, "TENANT_NOT_FOUND", "Tenant not found");
        return opt.get();
    }

    private Map<String, Integer> header(List<String> row) {
        Map<String, Integer> map = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < row.size(); i++) map.put(row.get(i).trim().toLowerCase(), i);
        return map;
    }

    private int index(Map<String, Integer> header, String... names) {
        for (String name : names) {
            Integer value = header.get(name);
            if (value != null) return value;
        }
        return -1;
    }

    private String value(List<String> row, int index) {
        return index >= 0 && index < row.size() ? row.get(index).trim() : "";
    }

    private boolean isTrue(String value) {
        return "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value) || "1".equals(value);
    }

    private long number(String value) {
        if (value == null || value.isEmpty()) return 0;
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isDigit(c)) digits.append(c);
        }
        try {
            return digits.length() == 0 ? 0 : Long.parseLong(digits.toString());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private boolean isActive(String value, LocalDate cutoff) {
        if (value == null || value.isEmpty()) return false;
        try {
            return !LocalDate.parse(value.substring(0, Math.min(10, value.length()))).isBefore(cutoff);
        } catch (Exception ignored) {
            return false;
        }
    }

    private List<List<String>> parse(String csv) {
        List<List<String>> rows = new ArrayList<List<String>>();
        if (csv == null || csv.isEmpty()) return rows;
        String normalized = csv.replace("\uFEFF", "");
        String[] lines = normalized.split("\\r?\\n");
        for (String line : lines) {
            if (line.trim().isEmpty()) continue;
            rows.add(parseLine(line));
        }
        return rows;
    }

    private List<String> parseLine(String line) {
        List<String> values = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == ',' && !quoted) {
                values.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        values.add(current.toString());
        return values;
    }

    private String truncate(String value) {
        if (value == null) return "";
        return value.length() > 300 ? value.substring(0, 300) : value;
    }
}
