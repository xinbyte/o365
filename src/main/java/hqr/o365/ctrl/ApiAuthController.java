package hqr.o365.ctrl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import hqr.o365.config.StepUpFilter;

@RestController
@RequestMapping("/api/v1/auth")
public class ApiAuthController {

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private Environment environment;

    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, String> body,
                                                     HttpServletRequest request,
                                                     HttpServletResponse response) {
        String username = body.get("username");
        String password = body.get("password");
        if (username == null || password == null) {
            return ResponseEntity.badRequest().body(error("INVALID_REQUEST", "username and password are required"));
        }
        try {
            UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(username, password);
            token.setDetails(new WebAuthenticationDetails(request));
            Authentication authentication = authenticationManager.authenticate(token);
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            contextRepository.saveContext(context, request, response);
            request.getSession(true).removeAttribute(StepUpFilter.SESSION_KEY);
            return ResponseEntity.ok(Collections.singletonMap("data", user(authentication)));
        } catch (AuthenticationException ex) {
            return ResponseEntity.status(401).body(error("INVALID_CREDENTIALS", "Invalid username or password"));
        }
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
        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(current.getName(), password));
        } catch (AuthenticationException ex) {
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
        user.put("mode", environment.acceptsProfiles(Profiles.of("demo")) ? "demo" : "real");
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
