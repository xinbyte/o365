package hqr.o365.dao;

import java.util.Date;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import hqr.o365.domain.TaAuditEvent;

public interface TaAuditEventRepo extends JpaRepository<TaAuditEvent, Long> {
    List<TaAuditEvent> findTop1000ByOrderByCreatedAtDesc();
    long deleteByCreatedAtBefore(Date cutoff);
}
