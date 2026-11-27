package hqr.o365.ctrl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import hqr.o365.config.RateLimitService;
import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.SecretMigrationRunner;
import hqr.o365.config.StepUpFilter;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaUserRepo;
import hqr.o365.domain.TaUser;
import hqr.o365.service.GetGlobalInd;
import hqr.o365.service.RegUser;

@RestController
@RequestMapping("/api/v1/auth")
public class ApiAuthController {

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private RateLimitService rateLimitService;

    @Autowired
    private TaUserRepo userRepo;

    @Autowired
    private GetGlobalInd globalIndicator;

    @Autowired
    private RegUser regUser;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private SecretCryptoService crypto;

    @Autowired
    private SecretMigrationRunner migrationRunner;

    @Value("${app.security.trust-forwarded-headers:false}")
    private boolean trustForwardedHeaders;

    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final Object setupLock = new Object();

    @GetMapping("/setup")
    public Map<String, Object> setupStatus() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("available", setupAvailable());
        data.put("vaultUnlocked", crypto.isUnlocked());
        return Collections.singletonMap("data", data);
    }

    @PostMapping("/setup")
    public ResponseEntity<Map<String, Object>> setup(@RequestBody Map<String, String> body,
                                                     HttpServletRequest request) {
        String ip = clientIp(request);
        if (!rateLimitService.allow("setup:" + ip, 5, 10 * 60 * 1000L)) {
            return ResponseEntity.status(429).body(error("RATE_LIMITED", "Too many setup attempts. Try again later."));
        }
        String username = trim(body.get("username"));
        String password = body.get("password");
        if (username.isEmpty() || password == null || password.isEmpty()) {
            return ResponseEntity.badRequest().body(error("INVALID_REQUEST", "username and password are required"));
        }
        if (!isStrongPassword(password)) {
            return ResponseEntity.badRequest().body(error("WEAK_PASSWORD",
                    "Password must be at least 12 characters, or at least 8 characters with 3 character types"));
        }
        synchronized (setupLock) {
            if (!setupAvailable()) {
                return ResponseEntity.status(403).body(error("SETUP_CLOSED", "First-time setup is no longer available"));
            }
            if (userRepo.findByUserId(username) != null) {
                return ResponseEntity.status(409).body(error("USERNAME_TAKEN", "Username already exists"));
            }
            if (migrationRunner.hasEncryptedData()) {
                return ResponseEntity.status(409).body(error("ENCRYPTED_DATA_EXISTS",
                        "Encrypted data exists but no administrator key is available. Restore the database backup and administrator credentials."));
            }
            TaUser user = new TaUser();
            user.setUserId(username);
            user.setPasswd(password);
            user.setRole("ADMIN");
            user.setEnabled(true);
            user.setWrappedDek(crypto.initializeAndWrap(password));
            try {
                regUser.save(user);
            } catch (RuntimeException ex) {
                crypto.lock();
                throw ex;
            }
        }
        return ResponseEntity.ok(Collections.singletonMap("data", Collections.singletonMap("ok", true)));
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, String> body,
                                                     HttpServletRequest request,
                                                     HttpServletResponse response) {
        String username = body.get("username");
        String password = body.get("password");
        if (username == null || username.trim().isEmpty() || password == null || password.isEmpty()) {
            return ResponseEntity.badRequest().body(error("INVALID_REQUEST", "username and password are required"));
        }
        String ip = clientIp(request);
        if (!rateLimitService.allow("login-ip:" + ip, 30, 5 * 60 * 1000L)
                || !rateLimitService.allow("login:" + ip + ":" + username, 10, 5 * 60 * 1000L)) {
            return ResponseEntity.status(429).body(error("RATE_LIMITED", "Too many login attempts. Try again later."));
        }
        try {
            UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(username, password);
            token.setDetails(new WebAuthenticationDetails(request));
            Authentication authentication = authenticationManager.authenticate(token);
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            request.getSession(true);
            request.changeSessionId();
            contextRepository.saveContext(context, request, response);
            request.getSession(true).removeAttribute(StepUpFilter.SESSION_KEY);
            return ResponseEntity.ok(Collections.singletonMap("data", user(authentication)));
        } catch (AuthenticationException ex) {
            return ResponseEntity.status(401).body(error("INVALID_CREDENTIALS", "Invalid username or password"));
        }
    }

    @PostMapping("/password")
    public ResponseEntity<Map<String, Object>> changePassword(@RequestBody Map<String, String> body) {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null || current instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.status(401).body(error("UNAUTHORIZED", "Authentication required"));
        }
        String currentPassword = body.get("currentPassword");
        String newPassword = body.get("newPassword");
        if (currentPassword == null || currentPassword.isEmpty()
                || newPassword == null || newPassword.isEmpty()) {
            return ResponseEntity.badRequest().body(error("INVALID_REQUEST",
                    "currentPassword and newPassword are required"));
        }
        if (!isStrongPassword(newPassword)) {
            return ResponseEntity.badRequest().body(error("WEAK_PASSWORD",
                    "Password must be at least 12 characters, or at least 8 characters with 3 character types"));
        }
        if (!rateLimitService.allow("change-pwd:" + current.getName(), 5, 5 * 60 * 1000L)) {
            return ResponseEntity.status(429).body(error("RATE_LIMITED", "Too many password change attempts. Try again later."));
        }
        TaUser dbUser = userRepo.findByUserId(current.getName());
        if (dbUser == null || dbUser.getPasswd() == null
                || !passwordEncoder.matches(currentPassword, dbUser.getPasswd())) {
            return ResponseEntity.status(401).body(error("INVALID_CREDENTIALS", "Current password is incorrect"));
        }
        boolean isAdmin = isAdminRole(dbUser.getRole());
        if (isAdmin && dbUser.getWrappedDek() != null && !dbUser.getWrappedDek().isEmpty()) {
            dbUser.setWrappedDek(crypto.rewrapDek(dbUser.getWrappedDek(), currentPassword, newPassword));
        } else if (isAdmin) {
            if (!crypto.isUnlocked()) {
                throw new VaultLockedException("An administrator with a wrapped DEK must unlock the vault before changing this password");
            }
            dbUser.setWrappedDek(crypto.wrapCurrentDek(newPassword));
        } else {
            dbUser.setWrappedDek(null);
        }
        dbUser.setPasswd(passwordEncoder.encode(newPassword));
        userRepo.save(dbUser);
        return ResponseEntity.ok(Collections.singletonMap("data", Collections.singletonMap("ok", true)));
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(Authentication authentication) {
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.status(401).body(error("UNAUTHORIZED", "Authentication required"));
        }
        return ResponseEntity.ok(Collections.singletonMap("data", user(authentication)));
    }

    @PostMapping("/step-up")
    public ResponseEntity<Map<String, Object>> stepUp(@RequestBody Map<String, String> body,
                                                      HttpServletRequest request) {
        Authentication current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null || current instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.status(401).body(error("UNAUTHORIZED", "Authentication required"));
        }
        String password = body.get("password");
        if (password == null || password.isEmpty()) {
            return ResponseEntity.badRequest().body(error("INVALID_REQUEST", "password is required"));
        }
        if (!rateLimitService.allow("stepup:" + current.getName(), 10, 5 * 60 * 1000L)) {
            return ResponseEntity.status(429).body(error("RATE_LIMITED", "Too many re-authentication attempts. Try again later."));
        }
        TaUser dbUser = userRepo.findByUserId(current.getName());
        if (dbUser == null || !Boolean.TRUE.equals(dbUser.getEnabled()) || dbUser.getPasswd() == null
                || !passwordEncoder.matches(password, dbUser.getPasswd())) {
            return ResponseEntity.status(401).body(error("REAUTH_FAILED", "Current administrator password is incorrect"));
        }
        request.getSession(true).setAttribute(StepUpFilter.SESSION_KEY, System.currentTimeMillis());
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("ok", true);
        data.put("validForSeconds", StepUpFilter.VALID_MILLIS / 1000L);
        return ResponseEntity.ok(Collections.singletonMap("data", data));
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        if (request.getSession(false) != null) request.getSession(false).invalidate();
        return Collections.singletonMap("data", Collections.singletonMap("ok", true));
    }

    public static boolean isStrongPassword(String password) {
        if (password == null || password.length() < 8) {
            return false;
        }
        if (password.length() >= 12) {
            return true;
        }
        int classes = 0;
        boolean hasUpper = false, hasLower = false, hasDigit = false, hasOther = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isUpperCase(c)) hasUpper = true;
            else if (Character.isLowerCase(c)) hasLower = true;
            else if (Character.isDigit(c)) hasDigit = true;
            else hasOther = true;
        }
        if (hasUpper) classes++;
        if (hasLower) classes++;
        if (hasDigit) classes++;
        if (hasOther) classes++;
        return classes >= 3;
    }

    private boolean isAdminRole(String role) {
        return role == null || role.trim().isEmpty() || "ADMIN".equalsIgnoreCase(role.trim());
    }

    private Map<String, Object> user(Authentication authentication) {
        Map<String, Object> user = new LinkedHashMap<String, Object>();
        user.put("username", authentication.getName());
        user.put("authorities", authentication.getAuthorities());
        String role = "VIEWER";
        for (org.springframework.security.core.GrantedAuthority authority : authentication.getAuthorities()) {
            String value = authority.getAuthority();
            if ("ROLE_ADMIN".equals(value)) role = "ADMIN";
            else if ("ROLE_OPERATOR".equals(value) && !"ADMIN".equals(role)) role = "OPERATOR";
        }
        user.put("role", role);
        user.put("capabilities", capabilities(role));
        user.put("vaultUnlocked", crypto.isUnlocked());
        return user;
    }

    private List<String> capabilities(String role) {
        List<String> values = new ArrayList<String>();
        values.add("tenant.read");
        values.add("user.read");
        values.add("license.read");
        values.add("domain.read");
        values.add("application.read");
        values.add("job.read");
        values.add("report.read");
        values.add("settings.read");
        if ("ADMIN".equals(role) || "OPERATOR".equals(role)) {
            values.add("tenant.write");
            values.add("user.write");
            values.add("license.write");
            values.add("domain.write");
            values.add("job.write");
        }
        if ("ADMIN".equals(role)) {
            values.add("tenant.delete");
            values.add("application.write");
            values.add("secret.write");
            values.add("settings.write");
            values.add("platform.write");
        }
        return values;
    }

    private boolean setupAvailable() {
        return userRepo.count() == 0 && "Y".equals(globalIndicator.getIndicator());
    }

    private String clientIp(HttpServletRequest request) {
        if (trustForwardedHeaders) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.trim().isEmpty()) {
                String[] parts = forwarded.split(",");
                for (int i = parts.length - 1; i >= 0; i--) {
                    String value = parts[i].trim();
                    if (!value.isEmpty()) return value;
                }
            }
        }
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private Map<String, Object> error(String code, String message) {
        Map<String, Object> error = new LinkedHashMap<String, Object>();
        error.put("code", code);
        error.put("message", message);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("data", null);
        body.put("error", error);
        return body;
    }
}
