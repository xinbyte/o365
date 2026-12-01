package hqr.o365.api;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;

import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphInputValidator;
import hqr.o365.graph.GraphTokenService;

/**
 * Manages Microsoft Entra application registrations, client secrets, and
 * application/delegated permission summaries for a tenant.
 */
@Component
class GraphApplicationService {

    private static final Logger log = LoggerFactory.getLogger(GraphApplicationService.class);

    @Autowired
    private TaOfficeInfoRepo tenantRepo;

    @Autowired
    private GraphClient graph;

    @Autowired
    private GraphTokenService tokenService;

    static final class SecretInfo {
        final boolean known;
        final int days;
        final String endDate;

        SecretInfo(boolean known, int days, String endDate) {
            this.known = known;
            this.days = days;
            this.endDate = endDate;
        }
    }

    SecretInfo appSecret(TaOfficeInfo tenant) {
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

    SecretInfo secretFromApp(JsonNode app) {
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

    Map<String, Object> applications(TaOfficeInfo tenant, ExecutorService fanoutPool) {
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
        Map<String, Object> envelope = new LinkedHashMap<String, Object>();
        envelope.put("data", rows);
        envelope.put("meta", meta);
        return envelope;
    }

    Map<String, Object> createApplication(TaOfficeInfo tenant, Map<String, Object> body) {
        String displayName = string(body == null ? null : body.get("displayName"), "o365-app-" + System.currentTimeMillis());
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

    void deleteApplication(TaOfficeInfo tenant, String appId) {
        if (tenant.getAppId() != null && tenant.getAppId().equalsIgnoreCase(appId)) {
            throw new GraphException(400, "CONFIGURED_APP_PROTECTED", "The configured tenant application cannot be deleted");
        }
        String objectId = applicationObjectId(tenant, appId);
        String safeObjectId = GraphInputValidator.validatePathSegment(objectId, "objectId");
        graph.delete(tenant, "/applications/" + safeObjectId);
    }

    void deleteApplicationSecret(TaOfficeInfo tenant, String appId, String keyId) {
        if (tenant.getAppId() != null && tenant.getAppId().equalsIgnoreCase(appId)) {
            throw new GraphException(400, "CONFIGURED_APP_PROTECTED", "Secrets of the configured tenant application cannot be deleted here");
        }
        String safeKeyId = GraphInputValidator.validateUuid(keyId, "keyId");
        String objectId = applicationObjectId(tenant, appId);
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("keyId", safeKeyId);
        String safeObjectId = GraphInputValidator.validatePathSegment(objectId, "objectId");
        graph.post(tenant, "/applications/" + safeObjectId + "/removePassword", payload);
    }

    Map<String, Object> addSecret(TaOfficeInfo tenant, String appId, Map<String, Object> body) {
        String objectId = GraphInputValidator.validateUuid(applicationObjectId(tenant, appId), "objectId");
        Map<String, Object> credential = new LinkedHashMap<String, Object>();
        credential.put("displayName", string(body == null ? null : body.get("displayName"), "o365-added-" + System.currentTimeMillis()));
        credential.put("endDateTime", string(body == null ? null : body.get("endDateTime"), "2099-12-31T06:30:23.9074306Z"));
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

    Map<String, Object> rotateSecret(TaOfficeInfo tenant, String appId) {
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
            tenant.setLastUpdateDt(new Date());
            tenant.setLastUpdateId("api-rotate");
            tenantRepo.saveAndFlush(tenant);
            tokenService.invalidate(tenant);
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("rotated", true);
        data.put("secretEndDate", credential.get("endDateTime"));
        data.put("secretText", secret);
        return Collections.singletonMap("data", data);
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
                for (JsonNode assignment : assignmentPages.getItems()) {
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
                    for (JsonNode grant : grantPages.getItems()) {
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

    private String string(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String string(Object value, String fallback) {
        String result = string(value).trim();
        return result.isEmpty() ? fallback : result;
    }
}
