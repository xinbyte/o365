package hqr.o365.config;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import hqr.o365.dao.TaUserRepo;
import hqr.o365.domain.TaUser;

/**
 * Re-checks the platform user on every API request. This prevents a disabled
 * or demoted account from keeping its old authorities until the HTTP session
 * expires.
 */
@Component
public class SessionUserValidationInterceptor implements HandlerInterceptor {

    @Autowired
    private TaUserRepo userRepo;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return true;
        }

        TaUser user = userRepo.findByUserId(authentication.getName());
        if (user == null) {
            reject(request, response);
            return false;
        }

        boolean enabled = user.getEnabled() == null || user.getEnabled();
        String role = user.getRole() == null || user.getRole().trim().isEmpty()
                ? "ADMIN"
                : user.getRole().trim().toUpperCase();
        String effectiveRole = "VIEWER";
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if ("ROLE_ADMIN".equals(authority.getAuthority())) {
                effectiveRole = "ADMIN";
                break;
            }
            if ("ROLE_OPERATOR".equals(authority.getAuthority())) {
                effectiveRole = "OPERATOR";
            }
        }
        if (!enabled || !role.equals(effectiveRole)) {
            reject(request, response);
            return false;
        }
        return true;
    }

    private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException ignored) {
                // Session was already invalidated.
            }
        }
        SecurityContextHolder.clearContext();
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(
                "{\"data\":null,\"error\":{\"code\":\"SESSION_INVALID\",\"message\":\"Session is no longer valid\"}}");
    }
}
