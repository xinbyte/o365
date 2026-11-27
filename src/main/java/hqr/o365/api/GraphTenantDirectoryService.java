package hqr.o365.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;

import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.dao.TaTenantMetricRepo;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.domain.TaTenantMetric;
import hqr.o365.config.SecretCryptoService;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphInputValidator;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphTokenService;

@Service
public class GraphTenantDirectoryService implements TenantDirectoryService {
    private static final Logger log = LoggerFactory.getLogger(GraphTenantDirectoryService.class);

    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TaMasterCdRepo masterRepo;
    @Autowired private TaTenantMetricRepo metricRepo;
    @Autowired private GraphClient graph;
    @Autowired private SecretCryptoService crypto;
    @Autowired private GraphTokenService tokenService;
    @Autowired private TenantMetricHistoryService metricHistory;

    @Value("${graph.base-url:https://graph.microsoft.com/v1.0}")
    private String graphBaseUrl;

    private static final String[] COLORS = {"#0F6CBD", "#8764B8", "#C50F1F", "#038387", "#107C10", "#F7630C"};
    private static final String DEFAULT_ROLE = "62e90394-69f5-4237-9190-012177145e10";
    private static final String USER_SELECT = "id,displayName,givenName,surname,userPrincipalName,accountEnabled,usageLocation,assignedLicenses,mail,businessPhones,mobilePhone,jobTitle,department,officeLocation,preferredLanguage,city,state,country,postalCode,streetAddress,companyName,employeeId,employeeType,userType,createdDateTime";
    private static final String USER_SELECT_SIGN_IN = USER_SELECT + ",signInActivity";

    private static final class Catalog {
        private final Map<String, String> names = new LinkedHashMap<String, String>();
        private final Map<String, String> codes = new LinkedHashMap<String, String>();
        private final long expiresAt;
        private Catalog(long expiresAt) {
            this.expiresAt = expiresAt;
        }
        private String name(String skuId) {
            String value = names.get(skuId);
            return value == null ? LicenseNameCatalog.nameById(skuId, skuId) : value;
        }
        private String code(String skuId) {
            String value = codes.get(skuId);
            return value == null ? LicenseNameCatalog.codeById(skuId, skuId) : value;
        }
    }

    private final Map<String, Catalog> catalogs = new ConcurrentHashMap<String, Catalog>();

    private static final class RoleSnapshot {
        private final Map<String, String> roles;
        private final List<Map<String, Object>> assignments;
        private final long expiresAt;

        private RoleSnapshot(Map<String, String> roles, List<Map<String, Object>> assignments, long expiresAt) {
            this.roles = roles;
            this.assignments = assignments;
            this.expiresAt = expiresAt;
        }
    }

    private final Map<String, RoleSnapshot> roleSnapshots = new ConcurrentHashMap<String, RoleSnapshot>();
    private static final int SYNC_LOCK_STRIPES = 64;
    private final java.util.concurrent.locks.ReentrantLock[] syncLocks = createSyncLocks();

    private static java.util.concurrent.locks.ReentrantLock[] createSyncLocks() {
        java.util.concurrent.locks.ReentrantLock[] locks = new java.util.concurrent.locks.ReentrantLock[SYNC_LOCK_STRIPES];
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new java.util.concurrent.locks.ReentrantLock();
        }
        return locks;
    }

    private final RestTemplate cloudflareRest = cloudflareTemplate();
    private static final int MAX_CLOUDFLARE_CACHE = 512;
    private final Map<String, Long> cloudflareCache = new ConcurrentHashMap<String, Long>();
    private final Object cloudflareCacheLock = new Object();
    private final ExecutorService fanoutPool = new ThreadPoolExecutor(
            4, 4, 30L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<Runnable>(128),
            r -> {
                Thread t = new Thread(r, "o365-graph-fanout-");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.CallerRunsPolicy());

    @PreDestroy
    public void shutdown() {
        fanoutPool.shutdownNow();
    }

    private static RestTemplate cloudflareTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        return new RestTemplate(factory);
    }

    @Override
    public Map<String, Object> users(int seqNo, int page, int size, String q, String status, String role, String license) {
        TaOfficeInfo tenant = tenant(seqNo);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));

        if (hasText(role) || hasText(license)) {
            return filteredUsers(tenant, seqNo, safePage, safeSize, q, status, role, license);
        }

        Map<String, String> query = userQuery(q, status, safeSize, true);
        JsonNode first = usersPage(tenant, query);
        long total = first.path("@odata.count").asLong(first.path("value").size());
        JsonNode pageNode = first;
        for (int i = 1; i < safePage; i++) {
            String next = pageNode.path("@odata.nextLink").asText(null);
            if (next == null || next.isEmpty()) {
                pageNode = null;
                break;
            }
            pageNode = graph.getUrl(tenant, next, true);
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (pageNode != null) {
            Catalog catalog = licenseCatalog(tenant);
            Map<String, String> roles = roleMap(tenant);
            for (JsonNode user : pageNode.path("value")) {
                rows.add(userDto(seqNo, user, catalog, roles));
            }
        }
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", total);
        meta.put("page", safePage);
        meta.put("size", safeSize);
        return envelope(rows, meta);
    }

    /**
     * Role and license filters cannot be expressed reliably in a Graph /users
     * $filter, so fetch the filtered users, apply those two predicates in Java,
     * then paginate the result. The common search/status path still uses Graph
     * paging and never loads the whole directory.
     */
    private Map<String, Object> filteredUsers(TaOfficeInfo tenant, int seqNo, int page, int size,
                                              String q, String status, String role, String license) {
        Map<String, String> query = userQuery(q, status, 999, true);
        JsonNode pageNode = usersPage(tenant, query);
        Catalog catalog = licenseCatalog(tenant);
        Map<String, String> roles = roleMap(tenant);
        List<Map<String, Object>> allRows = new ArrayList<Map<String, Object>>();
        int scannedPages = 0;
        boolean truncated = false;
        while (pageNode != null) {
            for (JsonNode user : pageNode.path("value")) {
                Map<String, Object> dto = userDto(seqNo, user, catalog, roles);
                if (matchesRole(dto, role) && matchesLicense(dto, license)) allRows.add(dto);
            }
            scannedPages++;
            String next = pageNode.path("@odata.nextLink").asText(null);
            if (next == null || next.isEmpty()) break;
            if (scannedPages >= 50) {
                truncated = true;
                break;
            }
            pageNode = graph.getUrl(tenant, next, true);
        }
        int total = allRows.size();
        int from = (page - 1) * size;
        List<Map<String, Object>> rows;
        if (from >= total) {
            rows = new ArrayList<Map<String, Object>>();
        } else {
            rows = new ArrayList<Map<String, Object>>(allRows.subList(from, Math.min(total, from + size)));
        }
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", total);
        meta.put("page", page);
        meta.put("size", size);
        if (truncated) meta.put("truncated", true);
        return envelope(rows, meta);
    }

    private Map<String, String> userQuery(String q, String status, int size, boolean includeSignIn) {
        Map<String, String> query = new LinkedHashMap<String, String>();
        query.put("$select", includeSignIn ? USER_SELECT_SIGN_IN : USER_SELECT);
        query.put("$top", String.valueOf(size));
        query.put("$count", "true");
        String filter = buildUserFilter(q, status);
        if (filter != null) query.put("$filter", filter);
        if (q == null || q.trim().isEmpty()) query.put("$orderby", "displayName");
        return query;
    }

    private JsonNode usersPage(TaOfficeInfo tenant, Map<String, String> query) {
        try {
            return graph.get(tenant, "/users", query, true);
        } catch (GraphException ex) {
            // signInActivity needs AuditLog.Read.All and an Entra ID P1/P2
            // license. If Graph rejects the select, keep the user list usable
            // and leave lastSignIn as Unknown.
            if (ex.getStatus() != 400 && ex.getStatus() != 403) throw ex;
            query.put("$select", USER_SELECT);
            return graph.get(tenant, "/users", query, true);
        }
    }

    private boolean matchesRole(Map<String, Object> dto, String role) {
        if (!hasText(role) || "all".equalsIgnoreCase(role)) return true;
        String assigned = String.valueOf(dto.get("role"));
        for (String item : assigned.split(",")) {
            if (item.trim().equalsIgnoreCase(role.trim())) return true;
        }
        return false;
    }

    private boolean matchesLicense(Map<String, Object> dto, String license) {
        if (!hasText(license) || "all".equalsIgnoreCase(license)) return true;
        Object ids = dto.get("licenseIds");
        if (ids instanceof List) {
            for (Object id : (List<?>) ids) {
                if (license.equalsIgnoreCase(String.valueOf(id))) return true;
            }
        }
        Object names = dto.get("licenses");
        if (names instanceof List) {
            for (Object name : (List<?>) names) {
                if (license.equalsIgnoreCase(String.valueOf(name))) return true;
            }
        }
        return false;
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    @Override
    public Map<String, Object> createUser(int seqNo, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        String name = string(body.get("name"));
        String upn = string(body.get("upn"));
        if (name.isEmpty() || upn.isEmpty()) throw new GraphException(400, "INVALID_USER", "name and upn are required");
        String mailNickname = upn.contains("@") ? upn.substring(0, upn.indexOf('@')) : upn;
        String password = string(body.get("password"));
        if (password.length() < 8) {
            throw new GraphException(400, "INVALID_PASSWORD",
                    "password is required and must be at least 8 characters");
        }
        boolean forceChange = "Y".equalsIgnoreCase(config("FORCE_CHANGE_PASSWORD", "Y"));

        Map<String, Object> passwordProfile = new LinkedHashMap<String, Object>();
        passwordProfile.put("password", password);
        passwordProfile.put("forceChangePasswordNextSignIn", forceChange);

        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("accountEnabled", true);
        payload.put("displayName", name);
        payload.put("mailNickname", mailNickname);
        payload.put("userPrincipalName", upn);
        payload.put("passwordProfile", passwordProfile);
        payload.put("usageLocation", string(body.get("location"), usageLocation(tenant)));
        JsonNode created = graph.post(tenant, "/users", payload);

        String userId = created.path("id").asText(upn);
        List<String> warnings = new ArrayList<String>();
        for (String skuId : listOf(body.get("licenses"))) {
            try {
                assignLicenseToUser(tenant, userId, skuId, null);
            } catch (GraphException ex) {
                warnings.add("License " + skuId + " was not assigned: " + ex.getMessage());
            }
        }
        String role = string(body.get("role"), "—");
        if (!role.isEmpty() && !"—".equals(role)) {
            try {
                addRole(tenant, userId, roleIdFor(role));
                roleSnapshots.remove(tenant.getTenantId());
            } catch (GraphException ex) {
                warnings.add("Role was not assigned: " + ex.getMessage());
            }
        }
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("id", userId);
        dto.put("tenantId", String.valueOf(seqNo));
        dto.put("name", created.path("displayName").asText(name));
        dto.put("upn", created.path("userPrincipalName").asText(upn));
        dto.put("status", "Enabled");
        List<String> licenseNames = new ArrayList<String>();
        List<String> licenseCodes = new ArrayList<String>();
        Catalog catalog = licenseCatalog(tenant);
        for (String skuId : listOf(body.get("licenses"))) {
            licenseNames.add(catalog.name(skuId));
            licenseCodes.add(catalog.code(skuId));
        }
        dto.put("licenses", licenseNames);
        dto.put("licenseCodes", licenseCodes);
        dto.put("role", role);
        dto.put("location", string(body.get("location"), usageLocation(tenant)));
        dto.put("lastSignIn", "—");
        dto.put("created", created.path("createdDateTime").asText(""));
        dto.put("initials", initials(name));
        dto.put("color", COLORS[Math.abs(userId.hashCode()) % COLORS.length]);
        if (!warnings.isEmpty()) dto.put("warnings", warnings);
        return Collections.singletonMap("data", dto);
    }

    @Override
    public Map<String, Object> updateUser(int seqNo, String userId, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        Map<String, Object> patch = new LinkedHashMap<String, Object>();
        if (body.get("status") != null) {
            String status = string(body.get("status"));
            boolean enabled = "Enabled".equalsIgnoreCase(status) || "true".equalsIgnoreCase(status);
            patch.put("accountEnabled", enabled);
        }
        putIfPresent(patch, body, "displayName", "displayName");
        putIfPresent(patch, body, "givenName", "givenName");
        putIfPresent(patch, body, "surname", "surname");
        putIfPresent(patch, body, "jobTitle", "jobTitle");
        putIfPresent(patch, body, "department", "department");
        putIfPresent(patch, body, "officeLocation", "officeLocation");
        putIfPresent(patch, body, "mobilePhone", "mobilePhone");
        putIfPresent(patch, body, "usageLocation", "location");
        putIfPresent(patch, body, "preferredLanguage", "preferredLanguage");
        putIfPresent(patch, body, "city", "city");
        putIfPresent(patch, body, "state", "state");
        putIfPresent(patch, body, "country", "country");
        putIfPresent(patch, body, "postalCode", "postalCode");
        putIfPresent(patch, body, "streetAddress", "streetAddress");
        putIfPresent(patch, body, "companyName", "companyName");
        putIfPresent(patch, body, "employeeId", "employeeId");
        putIfPresent(patch, body, "employeeType", "employeeType");
        if (body.containsKey("businessPhones")) {
            patch.put("businessPhones", phoneList(body.get("businessPhones")));
        }
        if (!patch.isEmpty()) {
            String safeUserId = GraphInputValidator.validatePathSegment(userId, "userId");
            graph.patch(tenant, "/users/" + safeUserId, patch);
        }
        if (body.get("role") != null) {
            String role = string(body.get("role"));
            String roleId = role.isEmpty() || "—".equals(role) ? null : roleIdFor(role);
            clearConfiguredRoles(tenant, userId);
            if (roleId != null) addRole(tenant, userId, roleId);
            roleSnapshots.remove(tenant.getTenantId());
        }
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("id", userId);
        dto.put("status", body.get("status"));
        dto.put("role", body.get("role"));
        dto.put("profileUpdated", !patch.isEmpty());
        return Collections.singletonMap("data", dto);
    }

    private void putIfPresent(Map<String, Object> patch, Map<String, Object> body, String graphField, String bodyField) {
        if (!body.containsKey(bodyField)) return;
        String value = string(body.get(bodyField)).trim();
        if (graphField.equals("displayName") && value.isEmpty()) {
            throw new GraphException(400, "INVALID_DISPLAY_NAME", "displayName cannot be empty");
        }
        if (graphField.equals("usageLocation")) {
            if (value.isEmpty()) return;
            if (value.length() != 2) {
                throw new GraphException(400, "INVALID_USAGE_LOCATION", "usageLocation must be a two-letter country code");
            }
        }
        patch.put(graphField, value);
    }

    private List<String> phoneList(Object value) {
        List<String> phones = new ArrayList<String>();
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                String phone = string(item).trim();
                if (!phone.isEmpty()) phones.add(phone);
            }
        } else {
            for (String item : string(value).split(",")) {
                String phone = item.trim();
                if (!phone.isEmpty()) phones.add(phone);
            }
        }
        return phones;
    }

    @Override
    public void deleteUser(int seqNo, String userId) {
        TaOfficeInfo tenant = tenant(seqNo);
        // A user that still has a directory role can be rejected with 403 while
        // the role membership is being removed. Clear configured roles first
        // and retry briefly so deleting a just-demoted admin is reliable.
        clearConfiguredRoles(tenant, userId);
        roleSnapshots.remove(tenant.getTenantId());
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                String safeUserId = GraphInputValidator.validatePathSegment(userId, "userId");
                graph.delete(tenant, "/users/" + safeUserId);
                return;
            } catch (GraphException ex) {
                if (ex.getStatus() == 404) return;
                if (ex.getStatus() != 403 || attempt == 3) throw ex;
                try {
                    Thread.sleep(2000L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new GraphException(500, "INTERRUPTED", "User deletion was interrupted");
                }
            }
        }
    }

    @Override
    public Map<String, Object> licenses(int seqNo) {
        TaOfficeInfo tenant = tenant(seqNo);
        Map<String, String> query = new LinkedHashMap<String, String>();
        query.put("$select", "capabilityStatus,skuId,skuPartNumber,consumedUnits,prepaidUnits");
        GraphClient.PageResult skuPages = graph.getAllPagesResult(tenant, "/subscribedSkus", query, false, 20);
        List<JsonNode> skus = skuPages.getItems();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (JsonNode sku : skus) {
            String skuId = sku.path("skuId").asText();
            String partNumber = sku.path("skuPartNumber").asText();
            String configuredName = configuredDecode(skuId, "");
            String fallbackName = configuredName.isEmpty()
                    ? LicenseNameCatalog.nameById(skuId, partNumber)
                    : configuredName;
            String name = LicenseNameCatalog.name(partNumber, fallbackName);
            int total = sku.path("prepaidUnits").path("enabled").asInt(0);
            int assigned = sku.path("consumedUnits").asInt(0);
            Map<String, Object> dto = new LinkedHashMap<String, Object>();
            dto.put("id", skuId);
            dto.put("skuId", skuId);
            dto.put("name", name);
            dto.put("code", configuredDecode(skuId,
                    LicenseNameCatalog.codeById(skuId, LicenseNameCatalog.code(partNumber))));
            dto.put("skuPartNumber", partNumber);
            dto.put("status", sku.path("capabilityStatus").asText());
            dto.put("total", total);
            dto.put("assigned", assigned);
            dto.put("available", Math.max(0, total - assigned));
            rows.add(dto);
        }
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        meta.put("truncated", skuPages.isTruncated());
        return envelope(rows, meta);
    }

    @Override
    public Map<String, Object> assignLicense(int seqNo, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        String userId = string(body.get("userId"));
        if (userId.isEmpty()) throw new GraphException(400, "INVALID_REQUEST", "userId is required");
        List<String> add = listOf(body.get("add"));
        List<String> remove = listOf(body.get("remove"));
        if (add.isEmpty() && remove.isEmpty()) throw new GraphException(400, "INVALID_REQUEST", "add or remove is required");

        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        List<Map<String, Object>> addLicenses = new ArrayList<Map<String, Object>>();
        for (String skuId : add) {
            Map<String, Object> entry = new LinkedHashMap<String, Object>();
            entry.put("skuId", GraphInputValidator.validateUuid(skuId, "skuId"));
            entry.put("disabledPlans", new ArrayList<String>());
            addLicenses.add(entry);
        }
        List<String> safeRemove = new ArrayList<String>();
        for (String skuId : remove) safeRemove.add(GraphInputValidator.validateUuid(skuId, "skuId"));
        payload.put("addLicenses", addLicenses);
        payload.put("removeLicenses", safeRemove);
        String safeUserId = GraphInputValidator.validatePathSegment(userId, "userId");
        graph.post(tenant, "/users/" + safeUserId + "/assignLicense", payload);
        return Collections.singletonMap("data", Collections.singletonMap("ok", true));
    }

    @Override
    public Map<String, Object> domains(int seqNo) {
        TaOfficeInfo tenant = tenant(seqNo);
        Map<String, String> query = new LinkedHashMap<String, String>();
        query.put("$select", "id,isVerified,isDefault,authenticationType");
        GraphClient.PageResult domainPages = graph.getAllPagesResult(tenant, "/domains", query, false, 20);
        List<JsonNode> domainList = domainPages.getItems();
        List<CompletableFuture<Map<String, Object>>> domainFutures = new ArrayList<CompletableFuture<Map<String, Object>>>(domainList.size());
        for (JsonNode domain : domainList) {
            domainFutures.add(CompletableFuture.supplyAsync(() -> {
                boolean defaultDomain = domain.path("isDefault").asBoolean(false);
                Map<String, Object> dto = new LinkedHashMap<String, Object>();
                String name = domain.path("id").asText();
                dto.put("id", name);
                dto.put("domain", name);
                dto.put("tenant", tenant.getRemarks());
                dto.put("status", domain.path("isVerified").asBoolean(false) ? "Verified" : "Unverified");
                dto.put("type", defaultDomain ? "Default" : "Custom");
                dto.put("dns", dnsRecord(tenant, name));
                dto.put("cloudflare", cloudflareZone(name));
                return dto;
            }, fanoutPool));
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(domainFutures.size());
        for (CompletableFuture<Map<String, Object>> f : domainFutures) {
            rows.add(f.join());
        }
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        meta.put("truncated", domainPages.isTruncated());
        return envelope(rows, meta);
    }

    @Override
    public Map<String, Object> addDomain(int seqNo, String domain) {
        TaOfficeInfo tenant = tenant(seqNo);
        String safeDomain = GraphInputValidator.validateDomain(domain);
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("id", safeDomain);
        graph.post(tenant, "/domains", payload);
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("domain", safeDomain);
        data.put("status", "Unverified");
        data.put("dns", dnsRecord(tenant, safeDomain));
        return Collections.singletonMap("data", data);
    }

    @Override
    public Map<String, Object> verifyDomain(int seqNo, String domain) {
        TaOfficeInfo tenant = tenant(seqNo);
        String safeDomain = GraphInputValidator.validateDomain(domain);
        graph.post(tenant, "/domains/" + safeDomain + "/verify", new LinkedHashMap<String, Object>());
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("domain", domain);
        data.put("status", "Verified");
        return Collections.singletonMap("data", data);
    }

    @Override
    public void deleteDomain(int seqNo, String domain) {
        TaOfficeInfo tenant = tenant(seqNo);
        String safeDomain = GraphInputValidator.validateDomain(domain);
        graph.post(tenant, "/domains/" + safeDomain + "/forceDelete", new LinkedHashMap<String, Object>());
    }

    @Override
    public Map<String, Object> privilegedUsers(int seqNo) {
        RoleSnapshot snapshot = roleSnapshot(tenant(seqNo));
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(snapshot.assignments);
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        return envelope(rows, meta);
    }

    @Override
    public Map<String, Object> refreshMetrics(int seqNo) {
        TaOfficeInfo tenant = tenant(seqNo);
        String key = tenant.getTenantId() == null ? String.valueOf(seqNo) : tenant.getTenantId();
        java.util.concurrent.locks.ReentrantLock lock = syncLocks[Math.floorMod(key.hashCode(), SYNC_LOCK_STRIPES)];
        lock.lock();
        try {
            return refreshMetricsLocked(tenant);
        } finally {
            lock.unlock();
        }
    }

    private Map<String, Object> refreshMetricsLocked(TaOfficeInfo tenant) {
        int users = count(tenant, "/users/$count", null);
        String roleId = roleIdFor("Global Administrator");
        int admins = 0;
        int activeAdmins = 0;
        Map<String, String> membersQuery = new LinkedHashMap<String, String>();
        membersQuery.put("$select", "id,displayName,accountEnabled");
        List<JsonNode> members = graph.getAllPages(tenant, "/directoryRoles/roleTemplateId=" + roleId + "/members", membersQuery, false, 20);
        for (JsonNode member : members) {
            admins++;
            if (member.path("accountEnabled").asBoolean(false)) activeAdmins++;
        }

        int licenseUsed = 0;
        int licenseTotal = 0;
        boolean skuDataAvailable = false;
        boolean sharePointSubscribed = false;
        Set<String> licenseScope = splitValues(tenant.getLicenseUsageSkuIds());
        try {
            Map<String, String> skuQuery = new LinkedHashMap<String, String>();
            skuQuery.put("$select", "skuId,skuPartNumber,consumedUnits,prepaidUnits,servicePlans,capabilityStatus");
            List<JsonNode> skus = graph.getAllPages(tenant, "/subscribedSkus", skuQuery, false, 20);
            skuDataAvailable = true;
            for (JsonNode sku : skus) {
                String capability = sku.path("capabilityStatus").asText("");
                if (!"Suspended".equalsIgnoreCase(capability) && !"Disabled".equalsIgnoreCase(capability)) {
                    for (JsonNode plan : sku.path("servicePlans")) {
                        String planName = plan.path("servicePlanName").asText("").toUpperCase(Locale.ROOT);
                        String planStatus = plan.path("provisioningStatus").asText("");
                        if (planName.contains("SHAREPOINT")
                                && !planName.contains("WAC")
                                && !"Disabled".equalsIgnoreCase(planStatus)
                                && !"Suspended".equalsIgnoreCase(planStatus)) {
                            sharePointSubscribed = true;
                            break;
                        }
                    }
                }
                String skuId = sku.path("skuId").asText("");
                if (!licenseScope.isEmpty() && !licenseScope.contains(skuId)) continue;
                licenseUsed += sku.path("consumedUnits").asInt(0);
                licenseTotal += sku.path("prepaidUnits").path("enabled").asInt(0);
            }
        } catch (GraphException ignored) {
            // Keep license metrics available even when SKU details are denied.
        }

        int domainsVerified = 0;
        int domainsTotal = 0;
        String primaryDomain = "";
        try {
            Map<String, String> query = new LinkedHashMap<String, String>();
            query.put("$select", "id,isVerified,isDefault");
            List<JsonNode> domains = graph.getAllPages(tenant, "/domains", query, false, 20);
            for (JsonNode domain : domains) {
                domainsTotal++;
                if (domain.path("isVerified").asBoolean(false)) domainsVerified++;
                if (primaryDomain.isEmpty() && domain.path("isDefault").asBoolean(false)) {
                    primaryDomain = domain.path("id").asText("");
                }
            }
            if (primaryDomain.isEmpty() && !domains.isEmpty()) {
                primaryDomain = domains.get(0).path("id").asText("");
            }
        } catch (GraphException ignored) {
        }

        String spo;
        if (skuDataAvailable && !sharePointSubscribed) {
            spo = "NoSubscription";
        } else {
            spo = "Available";
            try {
                graph.get(tenant, "/sites/root/drive/root/permissions", null, false);
            } catch (GraphException ignored) {
                spo = "Unavailable";
            }
        }

        SecretInfo secret = appSecret(tenant);
        String syncedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        TaTenantMetric metric = new TaTenantMetric();
        metric.setTenantId(tenant.getTenantId());
        metric.setUsers(users);
        metric.setAdmins(activeAdmins);
        metric.setPrimaryDomain(primaryDomain);
        metric.setLicenseUsed(licenseUsed);
        metric.setLicenseTotal(licenseTotal);
        metric.setDomainsVerified(domainsVerified);
        metric.setDomainsTotal(domainsTotal);
        metric.setSecretDays(secret.days);
        metric.setSecretKnown(secret.known);
        metric.setSecretEndDate(secret.endDate);
        metric.setStatus("Active");
        metric.setLastSync(syncedAt);
        metric.setSpo(spo);
        metricRepo.save(metric);
        metricHistory.record(metric);

        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("users", users);
        data.put("admins", activeAdmins);
        data.put("totalAdmins", admins);
        data.put("primaryDomain", primaryDomain);
        data.put("licenseUsed", licenseUsed);
        data.put("licenseTotal", licenseTotal);
        data.put("domainsVerified", domainsVerified);
        data.put("domainsTotal", domainsTotal);
        data.put("secretDays", metric.getSecretDays());
        data.put("secretKnown", Boolean.TRUE.equals(metric.getSecretKnown()));
        data.put("secretEndDate", metric.getSecretEndDate());
        data.put("spo", spo);
        data.put("lastSync", syncedAt);
        return Collections.singletonMap("data", data);
    }

    private int count(TaOfficeInfo tenant, String path, Map<String, String> query) {
        try {
            return graph.get(tenant, path, query, true).asInt(0);
        } catch (GraphException ignored) {
            return 0;
        }
    }

    private static final class SecretInfo {
        private final boolean known;
        private final int days;
        private final String endDate;
        private SecretInfo(boolean known, int days, String endDate) {
            this.known = known;
            this.days = days;
            this.endDate = endDate;
        }
    }

    private SecretInfo appSecret(TaOfficeInfo tenant) {
        try {
            if (tenant.getAppId() == null || tenant.getAppId().isEmpty()) {
                return new SecretInfo(false, 0, null);
            }
            String safeAppId = GraphInputValidator.validateUuid(tenant.getAppId(), "appId");
            Map<String, String> query = new LinkedHashMap<String, String>();
            query.put("$filter", "appId eq '" + safeAppId + "'");
            query.put("$select", "id,appId,passwordCredentials");
            JsonNode apps = graph.get(tenant, "/applications", query, false);
            SecretInfo listed = secretFromApps(apps, safeAppId);
            if (listed != null) return listed;
        } catch (Exception ignored) {
            // Secret metadata is optional; do not fail the whole tenant sync.
        }
        return new SecretInfo(false, 0, null);
    }

    private SecretInfo secretFromApps(JsonNode apps, String appId) {
        for (JsonNode app : apps.path("value")) {
            if (!appId.equalsIgnoreCase(app.path("appId").asText(""))) continue;
            return secretFromApp(app);
        }
        return null;
    }

    private SecretInfo secretFromApp(JsonNode app) {
        OffsetDateTime latest = null;
        for (JsonNode credential : app.path("passwordCredentials")) {
            String end = credential.path("endDateTime").asText("");
            if (end.isEmpty()) continue;
            try {
                OffsetDateTime parsed = OffsetDateTime.parse(end);
                if (latest == null || parsed.isAfter(latest)) latest = parsed;
            } catch (Exception ex) {
                log.warn("Unable to parse secret endDateTime {}", end);
            }
        }
        if (latest == null) return new SecretInfo(true, -1, null);
        long days = ChronoUnit.DAYS.between(OffsetDateTime.now(), latest);
        return new SecretInfo(true, (int) Math.max(-36500, Math.min(36500, days)), latest.toString());
    }

    private String roleIdFor(String role) {
        if (role == null || role.isEmpty() || "—".equals(role)) return DEFAULT_ROLE;
        if (role.matches("[0-9a-fA-F-]{36}")) return GraphInputValidator.validateUuid(role, "roleId");
        if ("Global Administrator".equalsIgnoreCase(role)) {
            return GraphInputValidator.validateUuid(config("DEFAULT_ADMIN_ROLE_ID", DEFAULT_ROLE), "roleId");
        }
        for (int i = 1; i <= 20; i++) {
            Optional<TaMasterCd> opt = masterRepo.findById("SEARCH_ROLE_" + i);
            if (opt.isPresent() && role.equalsIgnoreCase(opt.get().getDecode())) {
                return GraphInputValidator.validateUuid(opt.get().getCd(), "roleId");
            }
        }
        throw new GraphException(400, "ROLE_NOT_CONFIGURED", "Administrator role is not configured: " + role);
    }

    private void clearConfiguredRoles(TaOfficeInfo tenant, String userId) {
        String safeUserId = GraphInputValidator.validatePathSegment(userId, "userId");
        List<String> roleIds = new ArrayList<String>();
        roleIds.add(GraphInputValidator.validateUuid(config("DEFAULT_ADMIN_ROLE_ID", DEFAULT_ROLE), "roleId"));
        for (int i = 1; i <= 20; i++) {
            Optional<TaMasterCd> opt = masterRepo.findById("SEARCH_ROLE_" + i);
            if (opt.isPresent()) {
                String roleId = GraphInputValidator.validateUuid(opt.get().getCd(), "roleId");
                if (!roleIds.contains(roleId)) roleIds.add(roleId);
            }
        }
        for (String roleId : roleIds) removeRole(tenant, safeUserId, roleId);
    }

    @Override
    public Map<String, Object> applications(int seqNo) {
        TaOfficeInfo tenant = tenant(seqNo);
        Map<String, String> query = new LinkedHashMap<String, String>();
        query.put("$select", "id,appId,displayName,passwordCredentials,requiredResourceAccess,createdDateTime");
        GraphClient.PageResult appPages = graph.getAllPagesResult(tenant, "/applications", query, false, 20);
        List<JsonNode> apps = appPages.getItems();
        Map<String, JsonNode> sharedResourcePrincipals = new ConcurrentHashMap<String, JsonNode>();
        List<CompletableFuture<Map<String, Object>>> appFutures = new ArrayList<CompletableFuture<Map<String, Object>>>();
        for (JsonNode app : apps) {
            boolean configured = tenant.getAppId() != null && tenant.getAppId().equalsIgnoreCase(app.path("appId").asText());
            if (!configured && app.path("passwordCredentials").size() == 0) continue;
            appFutures.add(CompletableFuture.supplyAsync(() -> {
                SecretInfo secret = secretFromApp(app);
                Map<String, Object> permission = permissionSummary(tenant, app, sharedResourcePrincipals);
                Map<String, Object> dto = new LinkedHashMap<String, Object>();
                dto.put("id", app.path("appId").asText());
                dto.put("objectId", app.path("id").asText());
                dto.put("appId", app.path("appId").asText());
                dto.put("name", app.path("displayName").asText());
                dto.put("tenant", tenant.getRemarks());
                dto.put("secretDays", secret.days);
                dto.put("secretKnown", secret.known);
                dto.put("secretEndDate", secret.endDate);
                dto.put("secretCount", app.path("passwordCredentials").size());
                List<Map<String, Object>> credentials = new ArrayList<Map<String, Object>>();
                for (JsonNode credential : app.path("passwordCredentials")) {
                    Map<String, Object> item = new LinkedHashMap<String, Object>();
                    item.put("keyId", credential.path("keyId").asText());
                    item.put("displayName", credential.path("displayName").asText());
                    item.put("endDateTime", credential.path("endDateTime").asText());
                    credentials.add(item);
                }
                dto.put("credentials", credentials);
                dto.put("permissions", permission.get("required"));
                dto.put("grantedPermissions", permission.get("granted"));
                dto.put("missing", permission.get("missing"));
                dto.put("permissionsKnown", permission.get("known"));
                dto.put("permissionsTruncated", permission.get("truncated"));
                dto.put("permissionCheckError", permission.get("error"));
                dto.put("lastValidated", null);
                dto.put("configuredApp", configured);
                return dto;
            }, fanoutPool));
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(appFutures.size());
        boolean anyTruncated = appPages.isTruncated();
        for (CompletableFuture<Map<String, Object>> f : appFutures) {
            Map<String, Object> row = f.join();
            if (Boolean.TRUE.equals(row.get("permissionsTruncated"))) {
                anyTruncated = true;
            }
            rows.add(row);
        }
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("total", rows.size());
        meta.put("truncated", anyTruncated);
        return envelope(rows, meta);
    }

    private Map<String, Object> permissionSummary(TaOfficeInfo tenant, JsonNode app, Map<String, JsonNode> resourcePrincipals) {
        int required = 0;
        int granted = 0;
        boolean known = true;
        boolean truncated = false;
        String error = "";
        try {
            String appId = app.path("appId").asText();
            JsonNode appSp = findServicePrincipal(tenant, appId, "id,appId");
            if (appSp == null) {
                known = false;
                error = "Service principal not found for the configured application";
            } else {
                String appSpId = GraphInputValidator.validateUuid(appSp.path("id").asText(), "servicePrincipalId");
                Set<String> appRoleGrants = new HashSet<String>();
                Map<String, String> assignmentQuery = new LinkedHashMap<String, String>();
                assignmentQuery.put("$select", "resourceId,appRoleId");
                GraphClient.PageResult assignmentPages = graph.getAllPagesResult(tenant, "/servicePrincipals/" + appSpId + "/appRoleAssignments", assignmentQuery, false, 20);
                if (assignmentPages.isTruncated()) truncated = true;
                List<JsonNode> assignments = assignmentPages.getItems();
                for (JsonNode assignment : assignments) {
                    appRoleGrants.add(assignment.path("resourceId").asText() + "|" + assignment.path("appRoleId").asText());
                }

                Set<String> delegatedGrants = new HashSet<String>();
                boolean delegatedAvailable = true;
                try {
                    Map<String, String> grantQuery = new LinkedHashMap<String, String>();
                    grantQuery.put("$filter", "clientId eq '" + appSpId + "'");
                    grantQuery.put("$select", "resourceId,scope");
                    GraphClient.PageResult grantPages = graph.getAllPagesResult(tenant, "/oauth2PermissionGrants", grantQuery, false, 20);
                    if (grantPages.isTruncated()) truncated = true;
                    List<JsonNode> grants = grantPages.getItems();
                    for (JsonNode grant : grants) {
                        String resourceId = grant.path("resourceId").asText();
                        for (String scope : grant.path("scope").asText("").split(" ")) {
                            if (!scope.isEmpty()) delegatedGrants.add(resourceId + "|" + scope);
                        }
                    }
                } catch (GraphException ex) {
                    delegatedAvailable = false;
                }

                for (JsonNode resource : app.path("requiredResourceAccess")) {
                    String resourceAppId = resource.path("resourceAppId").asText();
                    String resourceId = "";
                    Map<String, String> scopeValues = new LinkedHashMap<String, String>();
                    JsonNode resourceSp = resourcePrincipals.get(resourceAppId);
                    if (resourceSp == null) {
                        resourceSp = findServicePrincipal(tenant, resourceAppId, "id,appId,appRoles,oauth2PermissionScopes");
                        if (resourceSp != null) resourcePrincipals.put(resourceAppId, resourceSp);
                    }
                    if (resourceSp != null) {
                        resourceId = resourceSp.path("id").asText();
                        for (JsonNode scope : resourceSp.path("oauth2PermissionScopes")) {
                            scopeValues.put(scope.path("id").asText(), scope.path("value").asText());
                        }
                    }
                    for (JsonNode access : resource.path("resourceAccess")) {
                        required++;
                        String id = access.path("id").asText();
                        String type = access.path("type").asText();
                        if (resourceSp == null) {
                            known = false;
                            error = "Required resource principal is not readable: " + resourceAppId;
                        } else if ("Role".equalsIgnoreCase(type)) {
                            if (appRoleGrants.contains(resourceId + "|" + id)) granted++;
                        } else if ("Scope".equalsIgnoreCase(type)) {
                            if (!delegatedAvailable) {
                                known = false;
                                error = "Delegated permission grants are not readable";
                            } else {
                                String value = scopeValues.get(id);
                                if (value != null && delegatedGrants.contains(resourceId + "|" + value)) granted++;
                            }
                        }
                    }
                }
            }
        } catch (GraphException ex) {
            known = false;
            error = "Permission check failed: " + ex.getMessage();
        } catch (Exception ex) {
            known = false;
            error = "Permission check failed: " + ex.getMessage();
        }
        if (error != null && error.length() > 300) error = error.substring(0, 300);
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("required", required);
        summary.put("granted", granted);
        summary.put("missing", Math.max(0, required - granted));
        summary.put("known", known);
        summary.put("truncated", truncated);
        summary.put("error", error);
        return summary;
    }

    private JsonNode findServicePrincipal(TaOfficeInfo tenant, String appId, String select) {
        if (appId == null || appId.isEmpty()) return null;
        String safeAppId = GraphInputValidator.validateUuid(appId, "appId");
        Map<String, String> query = new LinkedHashMap<String, String>();
        query.put("$filter", "appId eq '" + safeAppId + "'");
        query.put("$select", select);
        JsonNode response = graph.get(tenant, "/servicePrincipals", query, true);
        JsonNode value = response.path("value");
        if (!value.isArray() || value.size() == 0) return null;
        return value.get(0);
    }

    private String applicationObjectId(TaOfficeInfo tenant, String appId) {
        String safeAppId = GraphInputValidator.validateUuid(appId, "appId");
        Map<String, String> query = new LinkedHashMap<String, String>();
        query.put("$filter", "appId eq '" + safeAppId + "'");
        query.put("$select", "id,appId");
        JsonNode apps = graph.get(tenant, "/applications", query, false);
        for (JsonNode app : apps.path("value")) {
            if (safeAppId.equalsIgnoreCase(app.path("appId").asText())) {
                return GraphInputValidator.validateUuid(app.path("id").asText(), "objectId");
            }
        }
        throw new GraphException(404, "APP_NOT_FOUND", "Application not found in this tenant");
    }

    @Override
    public Map<String, Object> createApplication(int seqNo, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        String displayName = string(body.get("displayName"), "o365-app-" + System.currentTimeMillis());
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("displayName", displayName);
        JsonNode created = graph.post(tenant, "/applications", payload);
        String objectId = GraphInputValidator.validateUuid(created.path("id").asText(), "objectId");
        String appId = GraphInputValidator.validateUuid(created.path("appId").asText(), "appId");
        Map<String, Object> credential = new LinkedHashMap<String, Object>();
        credential.put("displayName", "o365-initial-" + System.currentTimeMillis());
        credential.put("endDateTime", "2099-12-31T06:30:23.9074306Z");
        Map<String, Object> passwordPayload = new LinkedHashMap<String, Object>();
        passwordPayload.put("passwordCredential", credential);
        JsonNode password = graph.post(tenant, "/applications/" + objectId + "/addPassword", passwordPayload);
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("objectId", objectId);
        data.put("appId", appId);
        data.put("displayName", displayName);
        data.put("keyId", password.path("keyId").asText());
        data.put("secretText", password.path("secretText").asText());
        data.put("endDateTime", password.path("endDateTime").asText());
        return Collections.singletonMap("data", data);
    }

    @Override
    public void deleteApplication(int seqNo, String appId) {
        TaOfficeInfo tenant = tenant(seqNo);
        if (tenant.getAppId() != null && tenant.getAppId().equalsIgnoreCase(appId)) {
            throw new GraphException(400, "CONFIGURED_APP_PROTECTED", "The configured tenant application cannot be deleted");
        }
        String objectId = applicationObjectId(tenant, appId);
        String safeObjectId = GraphInputValidator.validatePathSegment(objectId, "objectId");
        graph.delete(tenant, "/applications/" + safeObjectId);
    }

    @Override
    public void deleteApplicationSecret(int seqNo, String appId, String keyId) {
        TaOfficeInfo tenant = tenant(seqNo);
        if (tenant.getAppId() != null && tenant.getAppId().equalsIgnoreCase(appId)) {
            throw new GraphException(400, "CONFIGURED_APP_PROTECTED", "Secrets of the configured tenant application cannot be deleted here");
        }
        String objectId = applicationObjectId(tenant, appId);
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("keyId", keyId);
        String safeObjectId = GraphInputValidator.validatePathSegment(objectId, "objectId");
        graph.post(tenant, "/applications/" + safeObjectId + "/removePassword", payload);
    }

    @Override
    public Map<String, Object> addSecret(int seqNo, String appId, Map<String, Object> body) {
        TaOfficeInfo tenant = tenant(seqNo);
        String objectId = GraphInputValidator.validateUuid(applicationObjectId(tenant, appId), "objectId");
        Map<String, Object> credential = new LinkedHashMap<String, Object>();
        credential.put("displayName", string(body.get("displayName"), "o365-added-" + System.currentTimeMillis()));
        credential.put("endDateTime", string(body.get("endDateTime"), "2099-12-31T06:30:23.9074306Z"));
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("passwordCredential", credential);
        JsonNode result = graph.post(tenant, "/applications/" + objectId + "/addPassword", payload);
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("keyId", result.path("keyId").asText());
        data.put("displayName", result.path("displayName").asText());
        data.put("endDateTime", result.path("endDateTime").asText());
        // This value is returned exactly once to the authenticated operator. It is
        // never persisted by the o365 backend or written to logs.
        data.put("secretText", result.path("secretText").asText());
        return Collections.singletonMap("data", data);
    }

    @Override
    public Map<String, Object> rotateSecret(int seqNo, String appId) {
        TaOfficeInfo tenant = tenant(seqNo);
        String objectId = GraphInputValidator.validateUuid(applicationObjectId(tenant, appId), "objectId");
        Map<String, Object> credential = new LinkedHashMap<String, Object>();
        credential.put("displayName", "o365-" + System.currentTimeMillis());
        credential.put("endDateTime", "2099-12-31T06:30:23.9074306Z");
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("passwordCredential", credential);
        JsonNode result = graph.post(tenant, "/applications/" + objectId + "/addPassword", payload);
        String secret = result.path("secretText").asText("");
        if (!secret.isEmpty() && tenant.getAppId() != null && tenant.getAppId().equalsIgnoreCase(appId)) {
            tenant.setSecretId(secret);
            tenant.setLastUpdateDt(new java.util.Date());
            tenant.setLastUpdateId("api-rotate");
            tenantRepo.saveAndFlush(tenant);
            tokenService.invalidate(tenant);
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("rotated", true);
        data.put("secretEndDate", credential.get("endDateTime"));
        // Non-configured applications have nowhere else to retrieve this one-time
        // value. Configured applications also get it for manual recovery.
        data.put("secretText", secret);
        return Collections.singletonMap("data", data);
    }

    private void assignLicenseToUser(TaOfficeInfo tenant, String userId, String skuId, List<String> remove) {
        String safeUserId = GraphInputValidator.validatePathSegment(userId, "userId");
        String safeSkuId = GraphInputValidator.validateUuid(skuId, "skuId");
        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("skuId", safeSkuId);
        entry.put("disabledPlans", new ArrayList<String>());
        List<Map<String, Object>> add = new ArrayList<Map<String, Object>>();
        add.add(entry);
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("addLicenses", add);
        payload.put("removeLicenses", remove == null ? new ArrayList<String>() : remove);
        graph.post(tenant, "/users/" + safeUserId + "/assignLicense", payload);
    }

    private void addRole(TaOfficeInfo tenant, String userId, String roleId) {
        String safeUserId = GraphInputValidator.validatePathSegment(userId, "userId");
        String safeRoleId = GraphInputValidator.validateUuid(roleId, "roleId");
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("@odata.id", graphBaseUrl + "/directoryObjects/" + safeUserId);
        graph.post(tenant, "/directoryRoles/roleTemplateId=" + safeRoleId + "/members/$ref", payload);
    }

    private void removeRole(TaOfficeInfo tenant, String userId, String roleId) {
        String safeUserId = GraphInputValidator.validatePathSegment(userId, "userId");
        String safeRoleId = GraphInputValidator.validateUuid(roleId, "roleId");
        try {
            graph.delete(tenant, "/directoryRoles/roleTemplateId=" + safeRoleId + "/members/" + safeUserId + "/$ref");
        } catch (GraphException ex) {
            if (ex.getStatus() != 404) throw ex;
        }
    }

    private String dnsRecord(TaOfficeInfo tenant, String domain) {
        String safeDomain = GraphInputValidator.validateDomain(domain);
        try {
            JsonNode response = graph.get(tenant, "/domains/" + safeDomain + "/verificationDnsRecords", null, false);
            for (JsonNode record : response.path("value")) {
                if ("TXT".equalsIgnoreCase(record.path("recordType").asText())) {
                    return "TXT · " + record.path("text").asText();
                }
            }
        } catch (GraphException ignored) {
            // fall back to service configuration records
        }
        try {
            JsonNode response = graph.get(tenant, "/domains/" + safeDomain + "/serviceConfigurationRecords", null, false);
            for (JsonNode record : response.path("value")) {
                String type = record.path("recordType").asText();
                if ("MX".equalsIgnoreCase(type) && !record.path("mailExchange").asText("").isEmpty()) {
                    return "MX · " + record.path("mailExchange").asText();
                }
                if ("CNAME".equalsIgnoreCase(type) && !record.path("name").asText("").isEmpty()) {
                    return "CNAME · " + record.path("name").asText();
                }
            }
        } catch (GraphException ignored) {
            // no DNS record is available with the current permissions
        }
        return "";
    }

    private boolean cloudflareZone(String domain) {
        String email = crypto.decrypt(config("CF_AUTH_EMAIL", ""));
        String key = crypto.decrypt(config("CF_AUTH_KEY", ""));
        if (email.isEmpty() || key.isEmpty() || domain == null || domain.isEmpty()) return false;
        String[] parts = domain.split("\\.");
        String zone = parts.length >= 2 ? parts[parts.length - 2] + "." + parts[parts.length - 1] : domain;
        Long cached = cloudflareCache.get(zone);
        long now = System.currentTimeMillis();
        if (cached != null && cached > now) return true;
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.USER_AGENT, config("UA", "Mozilla/5.0"));
            headers.add("X-Auth-Email", email);
            headers.add("X-Auth-Key", key);
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> request = new HttpEntity<String>("", headers);
            String endpoint = "https://api.cloudflare.com/client/v4/zones?name=" + zone;
            ResponseEntity<String> response = cloudflareRest.exchange(endpoint, HttpMethod.GET, request, String.class);
            JSONObject body = JSON.parseObject(response.getBody());
            if (body != null && Boolean.TRUE.equals(body.getBoolean("success"))) {
                JSONArray result = body.getJSONArray("result");
                if (result != null) {
                    for (Object item : result) {
                        JSONObject object = (JSONObject) item;
                        if ("active".equalsIgnoreCase(object.getString("status"))) {
                            cacheCloudflareZone(zone, now + 300000L, now);
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Cloudflare is optional; a failed lookup is rendered as not connected
        }
        return false;
    }

    private String buildUserFilter(String q, String status) {
        List<String> filters = new ArrayList<String>();
        if (q != null && !q.trim().isEmpty()) {
            String escaped = q.trim().replace("'", "''");
            filters.add("(startswith(displayName,'" + escaped + "') or startswith(userPrincipalName,'" + escaped + "'))");
        }
        if (status != null && !status.isEmpty() && !"all".equalsIgnoreCase(status)) {
            if ("Enabled".equalsIgnoreCase(status)) filters.add("accountEnabled eq true");
            else if ("Disabled".equalsIgnoreCase(status)) filters.add("accountEnabled eq false");
            else if ("Guest".equalsIgnoreCase(status)) filters.add("userType eq 'Guest'");
        }
        if (filters.isEmpty()) return null;
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < filters.size(); i++) {
            if (i > 0) builder.append(" and ");
            builder.append(filters.get(i));
        }
        return builder.toString();
    }

    private Map<String, Object> userDto(int seqNo, JsonNode user, Catalog catalog, Map<String, String> roles) {
        String id = user.path("id").asText();
        String name = user.path("displayName").asText();
        List<String> licenses = new ArrayList<String>();
        List<String> licenseIds = new ArrayList<String>();
        List<String> licenseCodes = new ArrayList<String>();
        for (JsonNode assigned : user.path("assignedLicenses")) {
            String skuId = assigned.path("skuId").asText();
            licenseIds.add(skuId);
            licenses.add(catalog.name(skuId));
            licenseCodes.add(catalog.code(skuId));
        }
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("id", id);
        dto.put("tenantId", String.valueOf(seqNo));
        dto.put("name", name);
        dto.put("upn", user.path("userPrincipalName").asText());
        dto.put("status", user.path("accountEnabled").asBoolean(false) ? "Enabled" : "Disabled");
        dto.put("licenses", licenses);
        dto.put("licenseIds", licenseIds);
        dto.put("licenseCodes", licenseCodes);
        dto.put("role", roles.containsKey(id) ? roles.get(id) : "—");
        dto.put("location", user.path("usageLocation").asText(""));
        dto.put("givenName", user.path("givenName").asText(""));
        dto.put("surname", user.path("surname").asText(""));
        dto.put("jobTitle", user.path("jobTitle").asText(""));
        dto.put("department", user.path("department").asText(""));
        dto.put("officeLocation", user.path("officeLocation").asText(""));
        dto.put("mobilePhone", user.path("mobilePhone").asText(""));
        dto.put("mail", user.path("mail").asText(""));
        dto.put("preferredLanguage", user.path("preferredLanguage").asText(""));
        dto.put("city", user.path("city").asText(""));
        dto.put("state", user.path("state").asText(""));
        dto.put("country", user.path("country").asText(""));
        dto.put("postalCode", user.path("postalCode").asText(""));
        dto.put("streetAddress", user.path("streetAddress").asText(""));
        dto.put("companyName", user.path("companyName").asText(""));
        dto.put("employeeId", user.path("employeeId").asText(""));
        dto.put("employeeType", user.path("employeeType").asText(""));
        dto.put("userType", user.path("userType").asText(""));
        List<String> phones = new ArrayList<String>();
        for (JsonNode phone : user.path("businessPhones")) {
            String value = phone.asText("");
            if (!value.isEmpty()) phones.add(value);
        }
        dto.put("businessPhones", phones);
        String lastSignIn = user.path("signInActivity").path("lastSignInDateTime").asText("");
        dto.put("lastSignIn", lastSignIn.isEmpty() ? "—" : lastSignIn);
        dto.put("created", user.path("createdDateTime").asText(""));
        dto.put("initials", initials(name));
        dto.put("color", COLORS[Math.abs(id.hashCode()) % COLORS.length]);
        return dto;
    }

    private Map<String, String> roleMap(TaOfficeInfo tenant) {
        return roleSnapshot(tenant).roles;
    }

    /**
     * Reads every activated directory role and its members. The old
     * implementation only looked at four hard-coded role templates, so users
     * with Exchange, SharePoint, Teams, or other administrator roles appeared
     * as having no role.
     */
    private RoleSnapshot roleSnapshot(TaOfficeInfo tenant) {
        String key = tenant.getTenantId();
        long now = System.currentTimeMillis();
        RoleSnapshot cached = roleSnapshots.get(key);
        if (cached != null && cached.expiresAt > now) return cached;

        Map<String, String> roles = new LinkedHashMap<String, String>();
        List<Map<String, Object>> assignments = new ArrayList<Map<String, Object>>();
        Set<String> seen = new HashSet<String>();
        boolean loaded = false;

        try {
            Map<String, String> query = new LinkedHashMap<String, String>();
            query.put("$select", "id,displayName,roleTemplateId");
            JsonNode page = graph.get(tenant, "/directoryRoles", query, false);
            loaded = true;
            while (page != null) {
                for (JsonNode role : page.path("value")) {
                    String roleId = role.path("id").asText("");
                    String roleName = role.path("displayName").asText("");
                    if (roleId.isEmpty() || roleName.isEmpty()) continue;
                    try {
                        collectRoleMembers(tenant, "/directoryRoles/" + roleId + "/members",
                                roleName, roles, assignments, seen);
                    } catch (GraphException ignored) {
                        // Keep the other roles available if one member query is denied.
                    }
                }
                String next = page.path("@odata.nextLink").asText("");
                page = next.isEmpty() ? null : graph.getUrl(tenant, next, false);
            }
        } catch (GraphException ignored) {
            loaded = false;
        }

        // Fallback for tenants where /directoryRoles cannot be read. This keeps
        // the four configured roles usable instead of returning an empty list.
        if (!loaded) {
            for (int i = 1; i <= 20; i++) {
                Optional<TaMasterCd> opt = masterRepo.findById("SEARCH_ROLE_" + i);
                if (!opt.isPresent()) continue;
                try {
                    String roleId = GraphInputValidator.validateUuid(opt.get().getCd(), "roleId");
                    collectRoleMembers(tenant, "/directoryRoles/roleTemplateId=" + roleId + "/members",
                            opt.get().getDecode(), roles, assignments, seen);
                } catch (GraphException ignored) {
                    // missing permission or unassigned role
                }
            }
        }

        RoleSnapshot snapshot = new RoleSnapshot(roles, assignments, now + 60_000L);
        if (loaded || !assignments.isEmpty()) {
            if (roleSnapshots.size() >= 512) {
                roleSnapshots.entrySet().removeIf(e -> e.getValue().expiresAt <= now);
                if (roleSnapshots.size() >= 512) roleSnapshots.clear();
            }
            roleSnapshots.put(key, snapshot);
        }
        return snapshot;
    }

    private void collectRoleMembers(TaOfficeInfo tenant, String path, String roleName,
                                    Map<String, String> roles, List<Map<String, Object>> assignments,
                                    Set<String> seen) {
        Map<String, String> query = new LinkedHashMap<String, String>();
        query.put("$select", "id,displayName,userPrincipalName,accountEnabled,usageLocation");
        JsonNode page = graph.get(tenant, path, query, false);
        while (page != null) {
            for (JsonNode user : page.path("value")) {
                String id = user.path("id").asText("");
                if (id.isEmpty()) continue;
                String key = id + "|" + roleName;
                if (seen.add(key)) {
                    Map<String, Object> dto = new LinkedHashMap<String, Object>();
                    dto.put("id", id);
                    dto.put("roleName", roleName);
                    dto.put("userPrincipalName", user.path("userPrincipalName").asText(""));
                    dto.put("displayName", user.path("displayName").asText(""));
                    dto.put("accountEnabled", user.path("accountEnabled").asBoolean());
                    dto.put("usageLocation", user.path("usageLocation").asText(""));
                    dto.put("initials", initials(user.path("displayName").asText("")));
                    dto.put("color", COLORS[Math.abs(id.hashCode()) % COLORS.length]);
                    assignments.add(dto);
                }
                String existing = roles.get(id);
                roles.put(id, existing == null ? roleName : existing + ", " + roleName);
            }
            String next = page.path("@odata.nextLink").asText("");
            page = next.isEmpty() ? null : graph.getUrl(tenant, next, false);
        }
    }

    private Catalog licenseCatalog(TaOfficeInfo tenant) {
        String key = tenant.getTenantId();
        Catalog cached = catalogs.get(key);
        long now = System.currentTimeMillis();
        if (cached != null && cached.expiresAt > now) return cached;
        Catalog catalog = new Catalog(now + 300_000L);
        boolean ok = false;
        try {
            Map<String, String> query = new LinkedHashMap<String, String>();
            query.put("$select", "skuId,skuPartNumber");
            List<JsonNode> skus = graph.getAllPages(tenant, "/subscribedSkus", query, false, 20);
            for (JsonNode sku : skus) {
                String skuId = sku.path("skuId").asText();
                String partNumber = sku.path("skuPartNumber").asText();
                String configuredName = configuredDecode(skuId, "");
                String fallbackName = configuredName.isEmpty()
                        ? LicenseNameCatalog.nameById(skuId, partNumber)
                        : configuredName;
                catalog.names.put(skuId, LicenseNameCatalog.name(partNumber, fallbackName));
                catalog.codes.put(skuId, configuredDecode(skuId,
                        LicenseNameCatalog.codeById(skuId, LicenseNameCatalog.code(partNumber))));
            }
            ok = true;
        } catch (GraphException ignored) {
            // fall back to raw SKU IDs
        }
        if (ok) {
            if (catalogs.size() >= 512) {
                catalogs.entrySet().removeIf(e -> e.getValue().expiresAt <= now);
                if (catalogs.size() >= 512) catalogs.clear();
            }
            catalogs.put(key, catalog);
        }
        return catalog;
    }

    private String usageLocation(TaOfficeInfo tenant) {
        if ("Y".equalsIgnoreCase(config("CUSTOM_USAGE_LOCATION_IND", "N"))) {
            return config("DEFAULT_USAGE_LOCATION", "US");
        }
        try {
            Map<String, String> query = new LinkedHashMap<String, String>();
            query.put("$select", "countryLetterCode");
            JsonNode response = graph.get(tenant, "/organization", query, false);
            String code = response.path("value").path(0).path("countryLetterCode").asText("");
            return code.isEmpty() ? "US" : code;
        } catch (GraphException ignored) {
            return "US";
        }
    }

    private TaOfficeInfo tenant(int seqNo) {
        Optional<TaOfficeInfo> opt = tenantRepo.findById(seqNo);
        if (!opt.isPresent()) throw new GraphException(404, "TENANT_NOT_FOUND", "Tenant not found");
        return opt.get();
    }

    private String config(String key, String fallback) {
        Optional<TaMasterCd> opt = masterRepo.findById(key);
        if (!opt.isPresent() || opt.get().getCd() == null || opt.get().getCd().isEmpty()) return fallback;
        return opt.get().getCd();
    }

    private Set<String> splitValues(String value) {
        Set<String> values = new HashSet<String>();
        if (value == null || value.isEmpty()) return values;
        for (String item : value.split(",")) {
            String text = item.trim();
            if (!text.isEmpty()) values.add(text);
        }
        return values;
    }

    private String configuredDecode(String key, String fallback) {
        Optional<TaMasterCd> opt = masterRepo.findById(key);
        if (!opt.isPresent() || opt.get().getDecode() == null || opt.get().getDecode().isEmpty()) return fallback;
        return opt.get().getDecode();
    }

    private String initials(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) return "U";
        String[] parts = trimmed.split("\\s+");
        String result = parts[0].substring(0, 1);
        if (parts.length > 1 && !parts[1].isEmpty()) result += parts[1].substring(0, 1);
        return result.toUpperCase();
    }

    private List<String> listOf(Object value) {
        List<String> result = new ArrayList<String>();
        if (value == null) return result;
        if (value instanceof Iterable) {
            for (Object item : (Iterable<?>) value) {
                if (item != null && !String.valueOf(item).isEmpty()) result.add(String.valueOf(item));
            }
        } else {
            for (String item : String.valueOf(value).split(",")) {
                if (!item.trim().isEmpty()) result.add(item.trim());
            }
        }
        return result;
    }

    private String string(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String string(Object value, String fallback) {
        String result = string(value);
        return result.isEmpty() ? fallback : result;
    }

    private Map<String, Object> envelope(List<Map<String, Object>> rows, Map<String, Object> meta) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", rows);
        body.put("meta", meta);
        return body;
    }

    void cacheCloudflareZone(String zone, long expiresAt, long now) {
        synchronized (cloudflareCacheLock) {
            if (!cloudflareCache.containsKey(zone) && cloudflareCache.size() >= MAX_CLOUDFLARE_CACHE) {
                cloudflareCache.entrySet().removeIf(e -> e.getValue() <= now);
                if (cloudflareCache.size() >= MAX_CLOUDFLARE_CACHE) {
                    cloudflareCache.clear();
                }
            }
            cloudflareCache.put(zone, expiresAt);
        }
    }
}
