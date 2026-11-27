package hqr.o365.config;

import java.io.IOException;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Requires a recent password re-authentication for high-risk operations.
 * Normal reads and routine account changes are not blocked.
 */
@Component
public class StepUpFilter extends OncePerRequestFilter {

    public static final String SESSION_KEY = "O365_STEP_UP_AT";
    public static final long VALID_MILLIS = 5 * 60 * 1000L;

    private static final Pattern TENANT_CREATE = Pattern.compile("^/api/v1/tenants$");
    private static final Pattern TENANT_IMPORT = Pattern.compile("^/api/v1/tenants/import/v1$");
    private static final Pattern TENANT_UPDATE = Pattern.compile("^/api/v1/tenants/\\d+$");
    private static final Pattern TENANT_LIFECYCLE = Pattern.compile("^/api/v1/tenants/\\d+/(archive|unarchive|activate)$");
    private static final Pattern TENANT_LICENSE_SCOPE = Pattern.compile("^/api/v1/tenants/\\d+/license-scope$");
    private static final Pattern INVITATION_CREATE = Pattern.compile("^/api/v1/tenants/\\d+/invitations$");
    private static final Pattern INVITATION_DELETE = Pattern.compile("^/api/v1/tenants/\\d+/invitations/[^/]+$");
    private static final Pattern INVITATION_DIRECT_DELETE = Pattern.compile("^/api/v1/invitations/[^/]+$");
    private static final Pattern APP_SECRET_WRITE = Pattern.compile("^/api/v1/tenants/\\d+/applications/.*/(add-secret|rotate-secret)$");
    private static final Pattern APP_CREATE = Pattern.compile("^/api/v1/tenants/\\d+/applications$");
    private static final Pattern APP_DELETE = Pattern.compile("^/api/v1/tenants/\\d+/applications/.*$");
    private static final Pattern DOMAIN_WRITE = Pattern.compile("^/api/v1/tenants/\\d+/domains(/.*)?$");
    private static final Pattern PLATFORM_USER_CREATE = Pattern.compile("^/api/v1/platform/users$");
    private static final Pattern PLATFORM_USER_UPDATE = Pattern.compile("^/api/v1/platform/users/\\d+$");
    private static final Pattern SETTINGS_UPDATE = Pattern.compile("^/api/v1/settings$");
    private static final Pattern USER_CREATE = Pattern.compile("^/api/v1/tenants/\\d+/users$");
    private static final Pattern USER_WRITE = Pattern.compile("^/api/v1/tenants/\\d+/users/.+$");
    private static final Pattern LICENSE_ASSIGN = Pattern.compile("^/api/v1/tenants/\\d+/licenses/assign$");
    private static final Pattern JOB_SUBMIT = Pattern.compile("^/api/v1/tenants/\\d+/jobs$");
    private static final Pattern JOB_RETRY = Pattern.compile("^/api/v1/jobs/[^/]+/retry$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (requiresStepUp(request) && !stepUpValid(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"data\":null,\"error\":{\"code\":\"STEP_UP_REQUIRED\",\"message\":\"Re-authenticate before this action\"}}");
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean requiresStepUp(HttpServletRequest request) {
        String method = request.getMethod();
        String uri = normalizedPath(request);
        if (!uri.startsWith("/api/v1/")) return false;
        if ("POST".equals(method) && TENANT_CREATE.matcher(uri).matches()) return true;
        if ("POST".equals(method) && TENANT_IMPORT.matcher(uri).matches()) return true;
        if ("PATCH".equals(method) && TENANT_UPDATE.matcher(uri).matches()) return true;
        if ("DELETE".equals(method) && TENANT_UPDATE.matcher(uri).matches()) return true;
        if ("POST".equals(method) && TENANT_LIFECYCLE.matcher(uri).matches()) return true;
        if ("PATCH".equals(method) && TENANT_LICENSE_SCOPE.matcher(uri).matches()) return true;
        if ("POST".equals(method) && INVITATION_CREATE.matcher(uri).matches()) return true;
        if ("DELETE".equals(method) && INVITATION_DELETE.matcher(uri).matches()) return true;
        if ("DELETE".equals(method) && INVITATION_DIRECT_DELETE.matcher(uri).matches()) return true;
        if ("POST".equals(method) && APP_SECRET_WRITE.matcher(uri).matches()) return true;
        if ("POST".equals(method) && APP_CREATE.matcher(uri).matches()) return true;
        if ("DELETE".equals(method) && APP_DELETE.matcher(uri).matches()) return true;
        if (("POST".equals(method) || "DELETE".equals(method)) && DOMAIN_WRITE.matcher(uri).matches()) return true;
        if ("POST".equals(method) && "/api/v1/settings/reset".equals(uri)) return true;
        if ("PATCH".equals(method) && SETTINGS_UPDATE.matcher(uri).matches()) return true;
        if ("POST".equals(method) && PLATFORM_USER_CREATE.matcher(uri).matches()) return true;
        if ("PATCH".equals(method) && PLATFORM_USER_UPDATE.matcher(uri).matches()) return true;
        if ("DELETE".equals(method) && PLATFORM_USER_UPDATE.matcher(uri).matches()) return true;
        if ("POST".equals(method) && USER_CREATE.matcher(uri).matches()) return true;
        if (("PATCH".equals(method) || "DELETE".equals(method)) && USER_WRITE.matcher(uri).matches()) return true;
        if ("POST".equals(method) && LICENSE_ASSIGN.matcher(uri).matches()) return true;
        if ("POST".equals(method) && JOB_SUBMIT.matcher(uri).matches()) return true;
        if ("POST".equals(method) && JOB_RETRY.matcher(uri).matches()) return true;
        return false;
    }

    private String normalizedPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) return "";
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        int semicolon = uri.indexOf(';');
        if (semicolon >= 0) {
            uri = uri.substring(0, semicolon);
        }
        while (uri.contains("//")) {
            uri = uri.replace("//", "/");
        }
        while (uri.length() > 1 && uri.endsWith("/")) {
            uri = uri.substring(0, uri.length() - 1);
        }
        return uri;
    }

    private boolean stepUpValid(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) return false;
        Object value = session.getAttribute(SESSION_KEY);
        if (!(value instanceof Long)) return false;
        return System.currentTimeMillis() - (Long) value <= VALID_MILLIS;
    }
}
