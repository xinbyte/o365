package hqr.o365.graph;

import java.util.regex.Pattern;

/**
 * Strict allowlist validation for identifiers interpolated into Microsoft Graph
 * and Microsoft Entra ID OAuth URLs.
 */
public final class GraphInputValidator {

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private static final Pattern DOMAIN_PATTERN = Pattern.compile(
            "^(?=.{1,253}$)(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\\.)+[a-zA-Z]{2,63}$");

    private static final Pattern PATH_SEGMENT_PATTERN = Pattern.compile(
            "^[a-zA-Z0-9._@+~-]{1,256}$");

    private GraphInputValidator() {
    }

    public static String validateTenantId(String tenantId) {
        String value = tenantId == null ? "" : tenantId.trim();
        if (UUID_PATTERN.matcher(value).matches() || DOMAIN_PATTERN.matcher(value).matches()) {
            return value;
        }
        throw new GraphException(400, "INVALID_TENANT_ID", "Invalid tenantId format");
    }

    public static String validateDomain(String domain) {
        String value = domain == null ? "" : domain.trim();
        if (DOMAIN_PATTERN.matcher(value).matches()) {
            return value;
        }
        throw new GraphException(400, "INVALID_DOMAIN", "Invalid domain format");
    }

    public static String validateUuid(String value, String fieldName) {
        String normalized = value == null ? "" : value.trim();
        if (UUID_PATTERN.matcher(normalized).matches()) {
            return normalized;
        }
        throw new GraphException(400, "INVALID_" + fieldName.toUpperCase(),
                "Invalid " + fieldName + " format");
    }

    public static String validatePathSegment(String raw, String fieldName) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()
                || ".".equals(value)
                || "..".equals(value)
                || value.contains("..")
                || value.contains("/")
                || value.contains("\\")
                || value.contains("?")
                || value.contains("#")
                || value.contains("%")
                || !PATH_SEGMENT_PATTERN.matcher(value).matches()) {
            throw new GraphException(400, "INVALID_" + fieldName.toUpperCase(), "Invalid " + fieldName + " format");
        }
        return value;
    }

    public static String validateGraphPath(String path) {
        String value = path == null ? "" : path.trim();
        if (!value.startsWith("/")
                || value.contains("//")
                || value.contains("..")
                || value.contains("/./")
                || value.endsWith("/.")
                || value.contains("\\")
                || value.contains("?")
                || value.contains("#")
                || value.contains("%")
                || value.contains("\r")
                || value.contains("\n")) {
            throw new GraphException(400, "INVALID_GRAPH_PATH", "Invalid Microsoft Graph path");
        }
        return value;
    }
}
