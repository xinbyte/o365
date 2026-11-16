package hqr.o365.api;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import hqr.o365.dao.TaAuditEventRepo;
import hqr.o365.dao.TaNotificationReadRepo;

/**
 * Removes old audit events and notification read markers. The UI no longer
 * claims a retention period that is not enforced.
 */
@Service
public class RetentionService {

    @Autowired private TaAuditEventRepo auditRepo;
    @Autowired private TaNotificationReadRepo notificationReadRepo;

    @Value("${o365.audit-retention-days:90}")
    private int auditRetentionDays;

    @Value("${o365.notification-read-retention-days:90}")
    private int notificationReadRetentionDays;

    @Scheduled(cron = "${o365.retention-cron:0 30 3 * * *}")
    @Transactional
    public void purgeExpired() {
        if (auditRetentionDays > 0) {
            Date cutoff = Date.from(Instant.now().minus(auditRetentionDays, ChronoUnit.DAYS));
            long removed = auditRepo.deleteByCreatedAtBefore(cutoff);
            if (removed > 0) System.out.println("Removed " + removed + " audit events older than " + auditRetentionDays + " days");
        }
        if (notificationReadRetentionDays > 0) {
            Date cutoff = Date.from(Instant.now().minus(notificationReadRetentionDays, ChronoUnit.DAYS));
            long removed = notificationReadRepo.deleteByReadAtBefore(cutoff);
            if (removed > 0) System.out.println("Removed " + removed + " notification read markers older than " + notificationReadRetentionDays + " days");
        }
    }
}
