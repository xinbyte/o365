package hqr.o365.config;

import java.io.IOException;
import java.net.URI;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects cross-site browser writes to the session-authenticated API.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class SameOriginFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = normalizedPath(request);
        if (!path.startsWith("/api/v1/") || isSafeMethod(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }
        String origin = request.getHeader("Origin");
        String referer = request.getHeader("Referer");
        if (origin != null && !origin.trim().isEmpty()) {
            if (!matchesRequest(origin, request)) {
                reject(response);
                return;
            }
        } else if (referer != null && !referer.trim().isEmpty()) {
            if (!matchesRequest(referer, request)) {
                reject(response);
                return;
            }
        } else if (!isBootstrapRequest(path) || !isNonFormContentType(request)) {
            reject(response);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private String normalizedPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) return "";
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        while (uri.contains("//")) {
            uri = uri.replace("//", "/");
        }
        return uri;
    }

    private boolean isBootstrapRequest(String uri) {
        return "/api/v1/auth/login".equals(uri)
                || "/api/v1/auth/setup".equals(uri)
                || "/api/v1/invitations/register".equals(uri);
    }

    private boolean isNonFormContentType(HttpServletRequest request) {
        String contentType = request.getContentType();
        if (contentType != null && contentType.toLowerCase().startsWith("application/json")) {
            return true;
        }
        String requestedWith = request.getHeader("X-Requested-With");
        return requestedWith != null && !requestedWith.trim().isEmpty();
    }

    private boolean isSafeMethod(String method) {
        return "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method);
    }

    private boolean matchesRequest(String value, HttpServletRequest request) {
        try {
            if ("null".equalsIgnoreCase(value.trim())) {
                return false;
            }
            URI uri = URI.create(value.trim());
            String originScheme = uri.getScheme();
            String originHost = uri.getHost();
            if (originScheme == null || originHost == null) {
                return false;
            }
            String expectedScheme = request.getScheme();
            String expectedHost = request.getServerName();
            if (expectedScheme == null || expectedHost == null) {
                return false;
            }
            if (!originScheme.equalsIgnoreCase(expectedScheme)) {
                return false;
            }
            if (!originHost.equalsIgnoreCase(expectedHost)) {
                return false;
            }
            int originPort = normalizePort(originScheme, uri.getPort());
            int expectedPort = normalizePort(expectedScheme, request.getServerPort());
            return originPort == expectedPort;
        } catch (Exception ignored) {
            return false;
        }
    }

    private int normalizePort(String scheme, int port) {
        if (port > 0) {
            return port;
        }
        if ("https".equalsIgnoreCase(scheme)) {
            return 443;
        }
        if ("http".equalsIgnoreCase(scheme)) {
            return 80;
        }
        return -1;
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"data\":null,\"error\":{\"code\":\"ORIGIN_REJECTED\",\"message\":\"Cross-site request rejected\"}}");
    }
}
