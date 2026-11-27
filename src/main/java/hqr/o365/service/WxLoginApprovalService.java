package hqr.o365.service;

import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Service;

/**
 * Per-login challenge coordinator for WeChat Work approval.
 */
@Service
public class WxLoginApprovalService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 6;
    private static final long TTL_MILLIS = 60_000L;
    private static final int MAX_PENDING = 64;

    private final SecureRandom random = new SecureRandom();
    private final Map<String, PendingApproval> pending = new ConcurrentHashMap<String, PendingApproval>();

    public static final class PendingApproval {
        private final String code;
        private final String username;
        private final String remoteIp;
        private final long expiresAt;
        private final CompletableFuture<Boolean> decision = new CompletableFuture<Boolean>();

        private PendingApproval(String code, String username, String remoteIp, long expiresAt) {
            this.code = code;
            this.username = username;
            this.remoteIp = remoteIp;
            this.expiresAt = expiresAt;
        }

        public String getCode() {
            return code;
        }

        public String getUsername() {
            return username;
        }

        public String getRemoteIp() {
            return remoteIp;
        }
    }

    public PendingApproval createChallenge(String username, String remoteIp) {
        cleanupExpired();
        if (pending.size() >= MAX_PENDING) {
            throw new IllegalStateException("Too many pending login approvals");
        }
        String code = generateCode();
        PendingApproval challenge = new PendingApproval(code, username, remoteIp, System.currentTimeMillis() + TTL_MILLIS);
        pending.put(code, challenge);
        return challenge;
    }

    public boolean awaitDecision(PendingApproval challenge, long timeoutSeconds) {
        try {
            Boolean approved = challenge.decision.get(timeoutSeconds, TimeUnit.SECONDS);
            return Boolean.TRUE.equals(approved);
        } catch (Exception ex) {
            return false;
        } finally {
            pending.remove(challenge.code, challenge);
        }
    }

    public boolean resolveReply(String rawContent) {
        cleanupExpired();
        if (rawContent == null) return false;
        String text = rawContent.trim().toUpperCase();
        if (text.isEmpty()) return false;

        String[] parts = text.split("\\s+");
        if (parts.length != 2) {
            return false;
        }
        Boolean decision = null;
        String code = null;
        if ("Y".equals(parts[0]) || "YES".equals(parts[0])) {
            decision = Boolean.TRUE;
            code = parts[1];
        } else if ("N".equals(parts[0]) || "NO".equals(parts[0])) {
            decision = Boolean.FALSE;
            code = parts[1];
        } else if ("Y".equals(parts[1]) || "N".equals(parts[1])) {
            code = parts[0];
            decision = "Y".equals(parts[1]);
        }
        if (decision == null || code == null) return false;

        PendingApproval target = pending.remove(code);
        if (target == null || target.expiresAt < System.currentTimeMillis()) {
            return false;
        }
        return target.decision.complete(decision);
    }

    private void cleanupExpired() {
        long now = System.currentTimeMillis();
        for (Map.Entry<String, PendingApproval> entry : pending.entrySet()) {
            if (entry.getValue().expiresAt < now) {
                if (pending.remove(entry.getKey(), entry.getValue())) {
                    entry.getValue().decision.complete(Boolean.FALSE);
                }
            }
        }
    }

    private String generateCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }
}
