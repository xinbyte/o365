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

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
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

    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private GraphClient graph;
    @Autowired private Environment environment;

    public Map<String, Object> summary(int seqNo) {
        tenant(seqNo);
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        if (demoMode()) {
            data.put("mailbox", unavailable("mailbox", "Usage reports are disabled in demo mode"));
            data.put("oneDrive", unavailable("oneDrive", "Usage reports are disabled in demo mode"));
            return Collections.singletonMap("data", data);
        }
        TaOfficeInfo tenant = tenant(seqNo);
        data.put("mailbox", safely(() -> mailbox(tenant)));
        data.put("oneDrive", safely(() -> oneDrive(tenant)));
        return Collections.singletonMap("data", data);
    }

    public String csv(int seqNo, String type) {
        TaOfficeInfo tenant = tenant(seqNo);
        if (demoMode()) throw new GraphException(501, "DEMO_MODE", "Usage reports are disabled in demo mode");
        if ("mailbox".equalsIgnoreCase(type)) {
            return sanitizeCsv(graph.getText(tenant, "/reports/getMailboxUsageDetail(period='D7')", null));
        }
        if ("onedrive".equalsIgnoreCase(type)) {
            return sanitizeCsv(graph.getText(tenant, "/reports/getOneDriveUsageAccountDetail(period='D7')", null));
        }
        throw new GraphException(400, "UNSUPPORTED_USAGE_REPORT", "Usage report must be mailbox or onedrive");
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
            return out.toString();
        } catch (Exception ignored) {
            return raw;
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

    private boolean demoMode() {
        return environment.acceptsProfiles(Profiles.of("demo"));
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
