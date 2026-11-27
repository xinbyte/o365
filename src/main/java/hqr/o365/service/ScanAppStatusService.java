package hqr.o365.service;

import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Service;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaOfficeInfo;

@Service
public class ScanAppStatusService implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(ScanAppStatusService.class);

    private volatile String cron = "0 0 4 */2 * ?";

    @Autowired
    private TaOfficeInfoRepo toi;

    @Autowired
    private TaMasterCdRepo tmc;

    @Autowired
    private SecretCryptoService crypto;

    @Autowired
    private ScanAppStatusServiceForOne singleScanner;

    public void scan() {
        if (!crypto.isUnlocked()) {
            log.info("Encryption vault is locked; skipping scheduled report generation");
            return;
        }
        Optional<TaMasterCd> cdd = tmc.findById("GEN_APP_RPT");
        if (cdd.isPresent() && "Y".equals(cdd.get().getCd())) {
            try {
                execute("A");
            } catch (VaultLockedException ex) {
                log.info("Encryption vault locked before report execution; skipping");
            }
        } else {
            log.debug("Overall report generation is disabled");
        }
    }

    @CacheEvict(value = "cacheApprpt", allEntries = true)
    public void execute(String type) {
        if (!crypto.isUnlocked()) {
            throw new VaultLockedException("Encryption vault is locked. An administrator must sign in to unlock it.");
        }
        List<TaOfficeInfo> list = toi.findAll();
        if (list == null || list.isEmpty()) {
            return;
        }
        for (TaOfficeInfo tenant : list) {
            if (Boolean.TRUE.equals(tenant.getArchived())) {
                continue;
            }
            try {
                singleScanner.execute(String.valueOf(tenant.getSeqNo()));
            } catch (VaultLockedException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("Scheduled report scan failed for tenant {}: {}", tenant.getSeqNo(), ex.getMessage());
            }
        }
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar taskRegistrar) {
        taskRegistrar.addTriggerTask(this::scan, triggerContext -> {
            CronTrigger trigger = new CronTrigger(cron);
            return trigger.nextExecution(triggerContext);
        });
    }

    public void setCron(String cron) {
        log.info("Updating report cron from {} to {}", this.cron, cron);
        this.cron = cron;
    }

    public String getCron() {
        return this.cron;
    }
}
