package hqr.o365.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import hqr.o365.graph.GraphException;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Pattern TENANT_PATH = Pattern.compile("/tenants/(\\d+)");

    @Autowired private AuditService audit;

    @ExceptionHandler(GraphException.class)
    public ResponseEntity<Map<String, Object>> graphError(GraphException ex, HttpServletRequest request) {
        int status = ex.getStatus();
        String code = ex.getCode();
        String originalMessage = ex.getMessage();
        String message;
        if (status == 401 || status == 403) {
            status = 502;
            code = "GRAPH_AUTH_FAILED";
            message = "Microsoft Graph rejected the tenant credentials or permissions.";
        } else if (status == 404) {
            message = "Microsoft Graph resource was not found.";
        } else if (status >= 400 && status <= 499) {
            message = "Microsoft Graph rejected the request.";
        } else {
            if (status < 400 || status > 599) status = 502;
            message = "Microsoft Graph is temporarily unavailable.";
        }
        recordFailure(request, originalMessage);
        Map<String, Object> error = new LinkedHashMap<String, Object>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", null);
        body.put("error", error);
        return ResponseEntity.status(HttpStatus.valueOf(status)).body(body);
    }

    private void recordFailure(HttpServletRequest request, String message) {
        if (request == null || !request.getRequestURI().startsWith("/api/v1/")) return;
        try {
            String detail = message == null ? "" : message;
            if (detail.length() > 500) detail = detail.substring(0, 500);
            String uri = request.getRequestURI();
            Matcher matcher = TENANT_PATH.matcher(uri);
            String tenantId = matcher.find() ? matcher.group(1) : "";
            audit.failure(tenantId, "api.failure", request.getMethod() + " " + uri, detail);
        } catch (Exception ignored) {
            // Never let audit persistence replace the original API error.
        }
    }

}
