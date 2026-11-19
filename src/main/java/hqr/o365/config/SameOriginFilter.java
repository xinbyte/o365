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
 * SameSite=Lax is also applied to the session cookie by TomcatSameSiteConfig.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class SameOriginFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!request.getRequestURI().startsWith("/api/v1/") || isSafeMethod(request.getMethod())) {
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
        } else if (!isBootstrapRequest(request.getRequestURI())) {
            // Browser mutations must carry Origin or Referer. Cookie
            // SameSite=Lax is the first layer; this is the second.
            reject(response);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isBootstrapRequest(String uri) {
        return "/api/v1/auth/login".equals(uri)
                || "/api/v1/auth/setup".equals(uri)
                || "/api/v1/invitations/register".equals(uri);
    }

    private boolean isSafeMethod(String method) {
        return "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method);
    }

    private boolean matchesRequest(String value, HttpServletRequest request) {
        try {
            URI uri = URI.create(value);
            String host = uri.getHost();
            if (host == null) return false;
            String requestHost = request.getHeader("X-Forwarded-Host");
            if (requestHost == null || requestHost.trim().isEmpty()) {
                requestHost = request.getHeader("Host");
            }
            if (requestHost == null || requestHost.trim().isEmpty()) return false;
            String expectedHost = requestHost.trim();
            int expectedPort = -1;
            int colon = expectedHost.lastIndexOf(':');
            if (colon > 0 && expectedHost.indexOf(']') < colon) {
                expectedPort = Integer.parseInt(expectedHost.substring(colon + 1));
                expectedHost = expectedHost.substring(0, colon);
            }
            if (!host.equalsIgnoreCase(expectedHost)) return false;
            int originPort = uri.getPort();
            if (originPort == -1 || expectedPort == -1) return true;
            return originPort == expectedPort;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"data\":null,\"error\":{\"code\":\"ORIGIN_REJECTED\",\"message\":\"Cross-site request rejected\"}}");
    }
}
