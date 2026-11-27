package hqr.o365.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import hqr.o365.dao.TaInviteInfoRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaInviteInfo;
import hqr.o365.domain.TaOfficeInfo;

/**
 * Older invitation rows stored "upn|password" in the result column. Keep only
 * the UPN so legacy plaintext passwords are removed from the database.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class InviteResultCleanupRunner implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(InviteResultCleanupRunner.class);

    @Autowired
    private TaInviteInfoRepo inviteRepo;

    @Autowired
    private TaOfficeInfoRepo tenantRepo;

    @Override
    public void run(String... args) {
        int cleaned = 0;
        for (TaInviteInfo invite : inviteRepo.findAll()) {
            String result = invite.getResult();
            if (result != null && result.indexOf('|') >= 0) {
                invite.setResult(result.substring(0, result.indexOf('|')));
                inviteRepo.save(invite);
                cleaned++;
            }
        }
        if (cleaned > 0) {
            log.info("Removed legacy plaintext passwords from {} invitation row(s)", cleaned);
        }
        int tenants = 0;
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (tenant.getPasswd() != null && !tenant.getPasswd().isEmpty()) {
                tenant.setPasswd(null);
                tenantRepo.save(tenant);
                tenants++;
            }
        }
        if (tenants > 0) {
            log.info("Cleared legacy tenant password field from {} tenant row(s)", tenants);
        }
    }
}
