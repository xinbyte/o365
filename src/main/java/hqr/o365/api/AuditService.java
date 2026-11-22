package hqr.o365.api;

import java.util.Date;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import hqr.o365.dao.TaAuditEventRepo;
import hqr.o365.domain.TaAuditEvent;

@Service
public class AuditService {

    @Autowired
    private TaAuditEventRepo repo;

    public void success(String tenantId, String action, String target, String detail) {
        record(tenantId, action, target, "success", detail);
    }

    public void failure(String tenantId, String action, String target, String detail) {
        record(tenantId, action, target, "failed", detail);
    }

    private void record(String tenantId, String action, String target, String result, String detail) {
        TaAuditEvent event = new TaAuditEvent();
        event.setTenantId(tenantId == null ? "" : tenantId);
        event.setActor(actor());
        event.setAction(action);
        event.setTarget(target == null ? "" : target);
        event.setResult(result);
        event.setDetail(detail == null ? "" : detail);
        event.setCreatedAt(new Date());
        try {
            repo.save(event);
        } catch (RuntimeException ignored) {
            // Audit persistence must never turn an already-applied operation
            // into a 500 and invite a duplicate retry.
        }
    }

    private String actor() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || authentication instanceof AnonymousAuthenticationToken) return "system";
            return authentication.getName();
        } catch (Exception ignored) {
            return "system";
        }
    }
}
