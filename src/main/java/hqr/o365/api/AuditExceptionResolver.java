package hqr.o365.api;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import hqr.o365.graph.GraphException;

/**
 * Records non-Graph controller failures without changing the framework's
 * normal error response. GraphException is already handled and recorded by
 * ApiExceptionHandler.
 */
@Component
public class AuditExceptionResolver implements HandlerExceptionResolver, Ordered {

    private static final Pattern TENANT_PATH = Pattern.compile("/tenants/(\\d+)");

    @Autowired private AuditService audit;

    @Override
    public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response,
                                         Object handler, Exception ex) {
        if (request.getRequestURI().startsWith("/api/v1/") && !(ex instanceof GraphException)) {
            try {
                Matcher matcher = TENANT_PATH.matcher(request.getRequestURI());
                String tenantId = matcher.find() ? matcher.group(1) : "";
                String detail = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                if (detail.length() > 500) detail = detail.substring(0, 500);
                audit.failure(tenantId, "api.failure", request.getMethod() + " " + request.getRequestURI(), detail);
            } catch (Exception ignored) {
                // Do not replace the original error.
            }
        }
        return null;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
