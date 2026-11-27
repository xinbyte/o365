package hqr.o365.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import hqr.o365.dao.TaAppRptRepo;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaAppRpt;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaOfficeInfo;

/**
 * Migrates legacy plaintext secrets in TaOfficeInfo, TaAppRpt and TaMasterCd
 * to DEK-encrypted values once an administrator unlocks the vault.
 */
@Component
public class SecretMigrationRunner {
    private static final Logger log = LoggerFactory.getLogger(SecretMigrationRunner.class);

    @Autowired
    private TaOfficeInfoRepo tenantRepo;

    @Autowired
    private TaMasterCdRepo masterRepo;

    @Autowired
    private TaAppRptRepo reportRepo;

    @Autowired
    private SecretCryptoService crypto;

    /**
     * Returns true when the database already contains envelope ciphertext but
     * no administrator wrapped-DEK is available. Initializing a new DEK in that
     * state would permanently orphan the existing data.
     */
    public boolean hasEncryptedData() {
        for (TaMasterCd entry : masterRepo.findAll()) {
            if (SecretCryptoService.isSensitiveSettingKey(entry.getKeyTy())
                    && crypto.isEncrypted(entry.getCd())) {
                return true;
            }
        }
        for (TaOfficeInfo tenant : tenantRepo.findAll()) {
            if (crypto.isEncrypted(tenant.getSecretId())) {
                return true;
            }
        }
        for (TaAppRpt report : reportRepo.findAll()) {
            if (crypto.isEncrypted(report.getSecretId())) {
                return true;
            }
        }
        return false;
    }

    public void migrateIfUnlocked() {
        if (!crypto.isUnlocked()) {
            return;
        }
        int migratedSettings = 0;
        for (TaMasterCd entry : masterRepo.findAll()) {
            if (SecretCryptoService.isSensitiveSettingKey(entry.getKeyTy())) {
                String val = entry.getCd();
                if (val != null && !val.isEmpty() && !crypto.isEncrypted(val)) {
                    entry.setCd(crypto.encrypt(val));
                    masterRepo.save(entry);
                    migratedSettings++;
                }
            }
        }
        int migratedTenants = 0;
        for (TaOfficeInfo tenant : tenantRepo.findPlaintextSecrets()) {
            String plaintext = tenant.getSecretId();
            if (plaintext != null && !plaintext.isEmpty() && !crypto.isEncrypted(plaintext)) {
                // Explicitly mark the entity dirty. Calling save() with the same
                // plaintext value would not necessarily trigger an UPDATE, so the
                // converter would never run.
                tenant.setSecretId(crypto.encrypt(plaintext));
                tenantRepo.save(tenant);
                migratedTenants++;
            }
        }
        int migratedReports = 0;
        for (TaAppRpt report : reportRepo.findPlaintextSecrets()) {
            String plaintext = report.getSecretId();
            if (plaintext != null && !plaintext.isEmpty() && !crypto.isEncrypted(plaintext)) {
                report.setSecretId(crypto.encrypt(plaintext));
                reportRepo.save(report);
                migratedReports++;
            }
        }
        if (migratedSettings > 0 || migratedTenants > 0 || migratedReports > 0) {
            log.info("Encrypted legacy secrets with envelope DEK: settings={}, tenants={}, reports={}", migratedSettings, migratedTenants, migratedReports);
        }
    }
}
