package hqr.o365.ctrl;

import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import hqr.o365.config.RateLimitService;
import hqr.o365.dao.TaInviteInfoRepo;
import hqr.o365.domain.TaInviteInfo;
import hqr.o365.service.CreateOfficeUserByInviteCd;

/**
 * Public invitation redemption endpoints used by the bundled React page.
 */
@RestController
@RequestMapping("/api/v1/invitations")
public class ApiInviteController {

    @Autowired
    private TaInviteInfoRepo inviteRepo;

    @Autowired
    private CreateOfficeUserByInviteCd createUser;

    @Autowired
    private RateLimitService rateLimitService;

    @Value("${app.security.trust-forwarded-headers:false}")
    private boolean trustForwardedHeaders;

    @GetMapping("/register/{inviteCd}")
    public ResponseEntity<Map<String, Object>> status(@PathVariable String inviteCd, HttpServletRequest request) {
        String ip = clientIp(request);
        if (!rateLimitService.allow("invite-status:" + ip, 20, 10 * 60 * 1000L)) {
            return ResponseEntity.status(429).body(error("RATE_LIMITED", "Too many attempts. Try again later."));
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        Optional<TaInviteInfo> opt = inviteRepo.findById(inviteCd);
        if (!opt.isPresent()) {
            data.put("valid", false);
            data.put("message", "邀请码不存在");
            return ResponseEntity.ok(Collections.singletonMap("data", data));
        }
        TaInviteInfo invite = opt.get();
        Date now = new Date();
        boolean valid = "1".equals(invite.getInviteStatus())
                && (invite.getStartDt() == null || !invite.getStartDt().after(now))
                && (invite.getEndDt() == null || !invite.getEndDt().before(now));
        data.put("valid", valid);
        data.put("message", valid ? "邀请码可用" : "邀请码不可用");
        return ResponseEntity.ok(Collections.singletonMap("data", data));
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@RequestBody Map<String, String> body,
                                                        HttpServletRequest request) {
        String ip = clientIp(request);
        if (!rateLimitService.allow("invite-register:" + ip, 5, 10 * 60 * 1000L)) {
            return ResponseEntity.status(429).body(error("RATE_LIMITED", "Too many attempts. Try again later."));
        }
        String inviteCd = trim(body.get("inviteCd"));
        String mailNickname = trim(body.get("mailNickname"));
        String displayName = trim(body.get("displayName"));
        String password = body.get("password");
        if (inviteCd.isEmpty() || mailNickname.isEmpty() || displayName.isEmpty()
                || password == null || password.length() < 8) {
            return ResponseEntity.badRequest().body(error("INVALID_REQUEST",
                    "inviteCd, mailNickname, displayName and a password of at least 8 characters are required"));
        }
        String result = createUser.createCommonUser(mailNickname, displayName, inviteCd, password);
        boolean ok = result != null && result.startsWith("0|");
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("ok", ok);
        data.put("message", ok ? "账号创建成功" : result);
        if (ok) data.put("upn", result.substring(2));
        return ResponseEntity.ok(Collections.singletonMap("data", data));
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
