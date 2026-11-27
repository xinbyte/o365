package hqr.o365.dao;

import java.util.Date;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import hqr.o365.domain.TaAuditEvent;

public interface TaAuditEventRepo extends JpaRepository<TaAuditEvent, Long> {
    List<TaAuditEvent> findTop1000ByOrderByCreatedAtDesc();
    Page<TaAuditEvent> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<TaAuditEvent> findByTenantIdOrderByCreatedAtDesc(String tenantId, Pageable pageable);
    long deleteByCreatedAtBefore(Date cutoff);
}
