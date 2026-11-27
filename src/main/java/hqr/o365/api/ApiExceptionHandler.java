package hqr.o365.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import hqr.o365.config.VaultLockedException;
import hqr.o365.graph.GraphException;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final Pattern TENANT_PATH = Pattern.compile("/tenants/(\\d+)");

    @Autowired private AuditService audit;

    @ExceptionHandler(VaultLockedException.class)
    public ResponseEntity<Map<String, Object>> vaultLocked(VaultLockedException ex) {
        return error(HttpStatus.LOCKED, "VAULT_LOCKED", ex.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> uploadTooLarge(MaxUploadSizeExceededException ex) {
        return error(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "The uploaded file exceeds the 2 MB limit");
    }

    @ExceptionHandler(GraphException.class)
    public ResponseEntity<Map<String, Object>> graphError(GraphException ex, HttpServletRequest request) {
        int status = ex.getStatus();
        String code = ex.getCode();
        String originalMessage = ex.getMessage();
        String message;
        if (isLocalValidationCode(code)) {
            if (status < 400 || status > 599) status = 400;
            message = originalMessage;
        } else if (status == 401 || status == 403) {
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
        return error(HttpStatus.valueOf(status), code, message);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> unhandled(Exception ex, HttpServletRequest request) {
        log.error("Unhandled API exception on {} {}", request == null ? "" : request.getMethod(),
                request == null ? "" : request.getRequestURI(), ex);
        recordFailure(request, ex.getMessage());
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected internal error occurred.");
    }

    private boolean isLocalValidationCode(String code) {
        if (code == null) return false;
        return code.startsWith("INVALID_")
                || "RATE_LIMITED".equals(code)
                || "WEAK_PASSWORD".equals(code)
                || "ADMIN_PASSWORD_REQUIRED".equals(code)
                || "WX_APPROVER_IDS_REQUIRED".equals(code)
                || "ROLE_NOT_CONFIGURED".equals(code)
                || "ROLE_FORBIDDEN".equals(code)
                || "PLATFORM_USER_EXISTS".equals(code)
                || "PLATFORM_USER_NOT_FOUND".equals(code)
                || "LAST_ADMIN".equals(code)
                || "CANNOT_DISABLE_SELF".equals(code)
                || "CANNOT_DELETE_SELF".equals(code)
                || "APP_NOT_FOUND".equals(code)
                || "CONFIGURED_APP_PROTECTED".equals(code)
                || "UNSUPPORTED_USAGE_REPORT".equals(code)
                || "TENANT_TOKEN_FAILED".equals(code);
    }

    private ResponseEntity<Map<String, Object>> error(HttpStatus status, String code, String message) {
        Map<String, Object> error = new LinkedHashMap<String, Object>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", null);
        body.put("error", error);
        return ResponseEntity.status(status).body(body);
    }

    private void recordFailure(HttpServletRequest request, String message) {
        if (request == null || !request.getRequestURI().startsWith("/api/v1/")) return;
        try {
            String detail = message == null ? "" : message;
            if (detail.length() > 950) detail = detail.substring(0, 950);
            String uri = request.getRequestURI();
            Matcher matcher = TENANT_PATH.matcher(uri);
            String tenantId = matcher.find() ? matcher.group(1) : "";
            audit.failure(tenantId, "api.failure", request.getMethod() + " " + uri, detail);
        } catch (Exception ignored) {
            // Never let audit persistence replace the original API error.
        }
    }
}
