package hqr.o365.ctrl;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import hqr.o365.api.AuditService;
import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.dao.TaUserRepo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.imports.V1TenantCsvParser;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaUser;
import hqr.o365.graph.GraphException;
import hqr.o365.service.ResetSystemInfo;
import hqr.o365.service.SwitchConfig;
import hqr.o365.service.UpdateSystemInfo;

@RestController
@RequestMapping("/api/v1")
public class ApiPlatformController {

    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TaUserRepo userRepo;
    @Autowired private TaMasterCdRepo masterRepo;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private SecretCryptoService crypto;
    @Autowired private SwitchConfig switchConfig;
    @Autowired private UpdateSystemInfo updateSystemInfo;
    @Autowired private ResetSystemInfo resetSystemInfo;
    @Autowired private AuditService audit;
    @Autowired private ApiSupport support;

    @GetMapping("/platform/users")
    public Map<String, Object> platformUsers() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (TaUser user : userRepo.findAll()) {
            rows.add(platformUserDto(user));
        }
        rows.sort(Comparator.comparingInt(row -> (Integer) row.get("seqNo")));
        return support.envelope(rows, Collections.<String, Object>singletonMap("total", rows.size()));
    }

    @PostMapping("/platform/users")
    public Map<String, Object> createPlatformUser(@RequestBody Map<String, Object> body) {
        String username = support.string(body.get("username")).trim();
        String password = support.string(body.get("password"));
        String role = platformRole(support.string(body.get("role")));
        if (username.isEmpty() || password.isEmpty()) {
            throw new GraphException(400, "INVALID_PLATFORM_USER", "username and password are required");
        }
        if (userRepo.findByUserId(username) != null) {
            throw new GraphException(400, "PLATFORM_USER_EXISTS", "Platform user already exists");
        }
        TaUser user = new TaUser();
        user.setUserId(username);
        user.setPasswd(passwordEncoder.encode(password));
        user.setRole(role);
        user.setEnabled(true);
        if ("ADMIN".equals(role)) {
            if (!crypto.isUnlocked()) {
                throw new VaultLockedException("An administrator with a wrapped DEK must be signed in before creating another administrator");
            }
            user.setWrappedDek(crypto.wrapCurrentDek(password));
        }
        user = userRepo.save(user);
        audit.success(null, "platform.user.create", username, "Role=" + role);
        return Collections.singletonMap("data", platformUserDto(user));
    }

    @PatchMapping("/platform/users/{seqNo}")
    public Map<String, Object> updatePlatformUser(@PathVariable int seqNo, @RequestBody Map<String, Object> body) {
        Optional<TaUser> opt = userRepo.findById(seqNo);
        if (!opt.isPresent()) throw new GraphException(404, "PLATFORM_USER_NOT_FOUND", "Platform user not found");
        TaUser user = opt.get();
        String previousRole = platformUserRole(user);
        boolean previousEnabled = platformEnabled(user);
        String role = body.containsKey("role") ? platformRole(support.string(body.get("role"))) : previousRole;
        boolean enabled = body.containsKey("enabled") ? Boolean.parseBoolean(support.string(body.get("enabled"))) : previousEnabled;

        if (user.getUserId().equals(support.currentUsername()) && !enabled) {
            throw new GraphException(400, "CANNOT_DISABLE_SELF", "You cannot disable your own platform account");
        }
        if ("ADMIN".equals(previousRole) && previousEnabled
                && (!"ADMIN".equals(role) || !enabled)) {
            if (activeAdminCount() <= 1) {
                throw new GraphException(400, "LAST_ADMIN", "At least one active platform administrator is required");
            }
            if (user.getWrappedDek() != null && !user.getWrappedDek().isEmpty() && activeWrappedAdminCount() <= 1) {
                throw new GraphException(400, "LAST_ADMIN", "At least one active administrator with an encryption key is required");
            }
        }
        String newPassword = body.containsKey("password") ? support.string(body.get("password")) : "";
        if (!newPassword.isEmpty()) {
            user.setPasswd(passwordEncoder.encode(newPassword));
        }
        if ("ADMIN".equals(role)) {
            if (!newPassword.isEmpty()) {
                if (!crypto.isUnlocked()) {
                    throw new VaultLockedException("An administrator with a wrapped DEK must be signed in before changing an administrator password");
                }
                user.setWrappedDek(crypto.wrapCurrentDek(newPassword));
            } else if (!"ADMIN".equals(previousRole)) {
                // A newly promoted administrator must have a wrapped DEK from the
                // outset; otherwise their first login after a restart could create
                // a new DEK and orphan existing encrypted data.
                throw new GraphException(400, "ADMIN_PASSWORD_REQUIRED",
                        "Set a new password when promoting a platform user to ADMIN");
            }
        } else {
            user.setWrappedDek(null);
        }
        user.setRole(role);
        user.setEnabled(enabled);
        userRepo.save(user);
        audit.success(null, "platform.user.update", user.getUserId(),
                previousRole + (previousEnabled ? " enabled" : " disabled") + " -> " + role + (enabled ? " enabled" : " disabled"));
        return Collections.singletonMap("data", platformUserDto(user));
    }

    @DeleteMapping("/platform/users/{seqNo}")
    public Map<String, Object> deletePlatformUser(@PathVariable int seqNo) {
        Optional<TaUser> opt = userRepo.findById(seqNo);
        if (!opt.isPresent()) throw new GraphException(404, "PLATFORM_USER_NOT_FOUND", "Platform user not found");
        TaUser user = opt.get();
        if (user.getUserId().equals(support.currentUsername())) {
            throw new GraphException(400, "CANNOT_DELETE_SELF", "You cannot delete your own platform account");
        }
        if ("ADMIN".equals(platformUserRole(user)) && platformEnabled(user)) {
            if (activeAdminCount() <= 1) {
                throw new GraphException(400, "LAST_ADMIN", "At least one active platform administrator is required");
            }
            if (user.getWrappedDek() != null && !user.getWrappedDek().isEmpty() && activeWrappedAdminCount() <= 1) {
                throw new GraphException(400, "LAST_ADMIN", "At least one active administrator with an encryption key is required");
            }
        }
        userRepo.delete(user);
        audit.success(null, "platform.user.delete", user.getUserId(), "Platform user deleted");
        return Collections.singletonMap("data", Collections.singletonMap("deleted", true));
    }

    private Map<String, Object> platformUserDto(TaUser user) {
        Map<String, Object> dto = new LinkedHashMap<String, Object>();
        dto.put("seqNo", user.getSeqNo());
        dto.put("username", user.getUserId());
        dto.put("role", platformUserRole(user));
        dto.put("enabled", platformEnabled(user));
        return dto;
    }

    private boolean platformEnabled(TaUser user) {
        return user.getEnabled() == null || user.getEnabled();
    }

    private String platformUserRole(TaUser user) {
        String role = user.getRole() == null ? "" : user.getRole().trim().toUpperCase();
        return role.isEmpty() ? "ADMIN" : role;
    }

    private String platformRole(String role) {
        String value = role == null ? "VIEWER" : role.trim().toUpperCase();
        if (!Arrays.asList("ADMIN", "OPERATOR", "VIEWER").contains(value)) {
            throw new GraphException(400, "INVALID_PLATFORM_ROLE", "Role must be ADMIN, OPERATOR, or VIEWER");
        }
        return value;
    }

    private int activeWrappedAdminCount() {
        int count = 0;
        for (TaUser user : userRepo.findAll()) {
            if ("ADMIN".equals(platformUserRole(user)) && platformEnabled(user)
                    && user.getWrappedDek() != null && !user.getWrappedDek().isEmpty()) {
                count++;
            }
        }
        return count;
    }

    private long activeAdminCount() {
        long count = 0;
        for (TaUser user : userRepo.findAll()) {
            if ("ADMIN".equals(platformUserRole(user)) && platformEnabled(user)) count++;
        }
        return count;
    }

    private String currentUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "" : authentication.getName();
    }

    private boolean currentUserIsAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }


    @GetMapping("/settings")
    public Map<String, Object> settings() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (String key : settingsKeys()) {
            Optional<TaMasterCd> opt = masterRepo.findById(key);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("key", key);
            boolean sensitive = support.settingsSensitive(key);
            String value = opt.isPresent() ? opt.get().getCd() : "";
            row.put("value", sensitive && value != null && !value.isEmpty() ? "••••••••" : value);
            row.put("configured", value != null && !value.isEmpty());
            row.put("sensitive", sensitive);
            row.put("decode", sensitive || !opt.isPresent() ? "" : opt.get().getDecode());
            rows.add(row);
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("items", rows);
        data.put("integrations", integrations());
        return Collections.singletonMap("data", data);
    }

    @PatchMapping("/settings")
    public Map<String, Object> updateSettings(@RequestBody Map<String, Object> body) {
        Object raw = body.get("items");
        if (raw instanceof List) {
            Map<String, String> values = new LinkedHashMap<String, String>();
            Map<String, String> decodes = new LinkedHashMap<String, String>();
            for (Object item : (List<?>) raw) {
                if (!(item instanceof Map)) continue;
                Map<?, ?> entry = (Map<?, ?>) item;
                String key = support.string(entry.get("key"));
                String value = support.string(entry.get("value"));
                String decode = support.string(entry.get("decode"));
                if (key.isEmpty() || "••••••••".equals(value)) continue;
                if (!settingsKeys().contains(key)) continue;
                values.put(key, value);
                decodes.put(key, support.settingsSensitive(key) ? "" : decode);
            }
            // Enabling WeChat approval, or clearing its allowlist while it is
            // enabled, would make every login fail closed and lock administrators
            // out.
            String callbackInd = values.containsKey("WX_CALLBACK_IND")
                    ? values.get("WX_CALLBACK_IND") : configValue("WX_CALLBACK_IND");
            if ("Y".equalsIgnoreCase(callbackInd)) {
                String approvers = values.containsKey("WX_APPROVER_IDS")
                        ? values.get("WX_APPROVER_IDS") : configValue("WX_APPROVER_IDS");
                if (approvers == null || approvers.trim().isEmpty()) {
                    throw new GraphException(400, "WX_APPROVER_IDS_REQUIRED",
                            "Set at least one approver in WX_APPROVER_IDS before enabling WeChat login approval");
                }
            }
            for (Map.Entry<String, String> update : values.entrySet()) {
                updateSystemInfo.updateInfo(update.getKey(), update.getValue(),
                        decodes.containsKey(update.getKey()) ? decodes.get(update.getKey()) : "");
            }
            audit.success(null, "settings.update", "ta_master_cd", "System settings updated");
        }
        return settings();
    }

    @PostMapping("/settings/reset")
    public Map<String, Object> resetSettings() {
        boolean ok = resetSystemInfo.executeSql();
        audit.success(null, "settings.reset", "ta_master_cd", String.valueOf(ok));
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("ok", ok);
        return Collections.singletonMap("data", data);
    }

    private List<String> settingsKeys() {
        List<String> keys = new ArrayList<String>();
        Collections.addAll(keys,
                "GLOBAL_REG", "FORCE_CHANGE_PASSWORD", "DEFAULT_ADMIN_ROLE_ID",
                "GEN_APP_RPT", "GEN_APP_RPT_CRON",
                "WX_CALLBACK_IND", "WX_CALLBACK_TOKEN", "WX_CORPID", "WX_CORPSECRET", "WX_AGENTID", "WX_CALLBACK_AESKEY", "WX_APPROVER_IDS",
                "CF_AUTH_EMAIL", "CF_AUTH_KEY",
                "CUSTOM_USAGE_LOCATION_IND", "DEFAULT_USAGE_LOCATION");
        for (int i = 1; i <= 20; i++) keys.add("SEARCH_ROLE_" + i);
        return keys;
    }


    private Map<String, Object> integrations() {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("cloudflareConfigured", configured("CF_AUTH_EMAIL") && configured("CF_AUTH_KEY"));
        data.put("wechatConfigured", configured("WX_CORPID") && configured("WX_CORPSECRET") && configured("WX_AGENTID"));
        data.put("wechatEnabled", "Y".equalsIgnoreCase(configValue("WX_CALLBACK_IND")));
        int activeTenants = 0;
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (!Boolean.TRUE.equals(tenant.getArchived())) activeTenants++;
        }
        data.put("graphTenants", activeTenants);
        data.put("reportEnabled", "Y".equalsIgnoreCase(configValue("GEN_APP_RPT")));
        return data;
    }

    private boolean configured(String key) {
        String value = configValue(key);
        return value != null && !value.isEmpty();
    }

    private String configValue(String key) {
        Optional<TaMasterCd> opt = masterRepo.findById(key);
        return opt.isPresent() ? opt.get().getCd() : "";
    }
}
