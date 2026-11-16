package hqr.o365.config;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import hqr.o365.dao.TaAppRptRepo;
import hqr.o365.dao.TaAuditEventRepo;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.dao.TaTenantMetricDailyRepo;
import hqr.o365.dao.TaTenantMetricRepo;
import hqr.o365.dao.TaUserRepo;
import hqr.o365.dao.TaUserSnapshotRepo;
import hqr.o365.domain.TaAppRpt;
import hqr.o365.domain.TaAuditEvent;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.domain.TaTenantMetric;
import hqr.o365.domain.TaTenantMetricDaily;
import hqr.o365.domain.TaUser;
import hqr.o365.domain.TaUserSnapshot;

/**
 * Demo-only seed data. Activated with SPRING_PROFILES_ACTIVE=demo.
 * It creates a local admin (admin / demo123), five tenants, health metrics,
 * report snapshots and cached user rows so the new UI can be demonstrated
 * without real Microsoft Graph credentials.
 */
@Component
@Profile("demo")
public class DemoDataInitializer implements CommandLineRunner {

    @Autowired private TaUserRepo userRepo;
    @Autowired private TaOfficeInfoRepo tenantRepo;
    @Autowired private TaAppRptRepo reportRepo;
    @Autowired private TaAuditEventRepo auditRepo;
    @Autowired private TaTenantMetricRepo metricRepo;
    @Autowired private TaTenantMetricDailyRepo metricDailyRepo;
    @Autowired private TaUserSnapshotRepo snapshotRepo;
    @Autowired private TaMasterCdRepo masterRepo;

    @Autowired private PasswordEncoder passwordEncoder;

    @Value("${DEMO_MODE_ENABLED:false}")
    private boolean demoModeEnabled;

    private static final String[] NAMES = {
        "Contoso", "Fabrikam", "Northwind", "Adventure Works", "Woodgrove Bank"
    };
    private static final String[] SLUGS = {
        "contoso", "fabrikam", "northwind", "adventureworks", "woodgrovebank"
    };
    private static final int[][] METRICS = {
        {2140, 6, 1820, 2250, 4, 4, 86},
        {1280, 2, 980, 1200, 3, 4, 12},
        {640, 0, 520, 600, 2, 3, -3},
        {1860, 4, 1420, 1700, 5, 5, 64},
        {3420, 8, 2760, 3400, 6, 6, 142}
    };
    private static final String[] COLORS = {"#0F6CBD", "#8764B8", "#C50F1F", "#038387", "#107C10"};
    private static final String[] FIRST = {"Alice", "Bob", "Chloe", "David", "Elena", "Frank", "Grace", "Henry"};
    private static final String[] LAST = {"Chen", "Li", "Wang", "Smith", "Garcia", "Kim", "Muller", "Patel"};
    private static final String[] LOCATIONS = {"US", "CN", "JP", "DE", "GB", "SG", "AU", "CA"};

    @Override
    public void run(String... args) {
        if (!demoModeEnabled) {
            throw new IllegalStateException("The demo profile requires DEMO_MODE_ENABLED=true");
        }
        if (userRepo.findByUserId("admin") == null) {
            TaUser admin = new TaUser();
            admin.setUserId("admin");
            admin.setPasswd(passwordEncoder.encode("demo123"));
            admin.setRole("ADMIN");
            admin.setEnabled(true);
            userRepo.save(admin);
        }
        Optional<TaMasterCd> reg = masterRepo.findById("GLOBAL_REG");
        if (reg.isPresent()) {
            TaMasterCd cd = reg.get();
            cd.setCd("N");
            masterRepo.save(cd);
        }

        if (tenantRepo.count() == 0) {
            List<TaOfficeInfo> tenants = new ArrayList<TaOfficeInfo>();
            for (int i = 0; i < NAMES.length; i++) {
                TaOfficeInfo tenant = new TaOfficeInfo();
                tenant.setUserId("admin@" + SLUGS[i] + ".com");
                tenant.setTenantId("00000000-0000-4000-8000-" + String.format("%012d", i + 1));
                tenant.setAppId("11111111-1111-4111-8111-" + String.format("%012d", i + 1));
                tenant.setSecretId("demo-secret-" + (i + 1));
                tenant.setRemarks(NAMES[i]);
                tenant.setSelected(i == 0 ? "是" : "否");
                tenant.setCreateDt(new Date());
                tenant.setLastUpdateDt(new Date());
                tenant.setLastUpdateId("demo");
                tenant = tenantRepo.saveAndFlush(tenant);
                tenants.add(tenant);

                int[] m = METRICS[i];
                TaTenantMetric metric = new TaTenantMetric();
                metric.setTenantId(tenant.getTenantId());
                metric.setUsers(m[0]);
                metric.setAdmins(m[1]);
                metric.setLicenseUsed(m[2]);
                metric.setLicenseTotal(m[3]);
                metric.setDomainsVerified(m[4]);
                metric.setDomainsTotal(m[5]);
                metric.setSecretDays(m[6]);
                metric.setSecretKnown(true);
                metric.setSecretEndDate(m[6] >= 0 ? "2099-12-31T00:00:00Z" : "2020-01-01T00:00:00Z");
                metric.setStatus(i == 3 ? "Suspended" : "Active");
                metric.setLastSync((i + 1) * 2 + " min ago");
                metric.setSpo(i == 3 ? "Unavailable" : "Available");
                metricRepo.save(metric);
                seedHistory(tenant, m);

                TaAppRpt report = new TaAppRpt();
                report.setTenantId(tenant.getTenantId());
                report.setAppId(tenant.getAppId());
                report.setSecretId(tenant.getSecretId());
                report.setRemarks(tenant.getRemarks());
                report.setRptDt(new Date());
                report.setTotalUser(String.valueOf(m[0]));
                report.setTotalGlobalAdmin(String.valueOf(m[1]));
                report.setEnableGlobalAdmin(String.valueOf(m[1]));
                report.setDisableGloablAdmin("0");
                report.setSpo(metric.getSpo());
                reportRepo.save(report);

                seedUsers(tenant, i);
                seedAudit(tenant, i);
            }
        }
    }

    private void seedAudit(TaOfficeInfo tenant, int tenantIndex) {
        String upn = FIRST[tenantIndex % FIRST.length].toLowerCase() + "." + LAST[tenantIndex % LAST.length].toLowerCase() + "@" + SLUGS[tenantIndex] + ".com";
        String[][] events = {
            {"user.create", upn, "User created", "2h ago"},
            {"tenant.sync", "Microsoft Graph", "Metrics refreshed", "1h ago"},
            {"license.assign", upn, "E3 assigned", "35m ago"},
            {"user.update", upn, "Status set to Enabled", "12m ago"}
        };
        for (int i = 0; i < events.length; i++) {
            TaAuditEvent event = new TaAuditEvent();
            event.setTenantId(String.valueOf(tenant.getSeqNo()));
            event.setActor("admin");
            event.setAction(events[i][0]);
            event.setTarget(events[i][1]);
            event.setResult("success");
            event.setDetail(events[i][2]);
            event.setCreatedAt(new Date(System.currentTimeMillis() - (long) (i + 1) * 1800000L));
            auditRepo.save(event);
        }
    }

    private void seedHistory(TaOfficeInfo tenant, int[] metrics) {
        int users = metrics[0];
        int assigned = metrics[2];
        int total = metrics[3];
        for (int daysAgo = 29; daysAgo >= 0; daysAgo--) {
            String date = LocalDate.now().minusDays(daysAgo).toString();
            TaTenantMetricDaily row = new TaTenantMetricDaily();
            row.setId(tenant.getTenantId() + "|" + date);
            row.setTenantId(tenant.getTenantId());
            row.setSnapshotDate(date);
            row.setUsers(Math.max(0, users - daysAgo * 2));
            row.setAdmins(metrics[1]);
            row.setLicenseUsed(Math.max(0, assigned - daysAgo * 3));
            row.setLicenseTotal(total);
            row.setDomainsVerified(metrics[4]);
            row.setDomainsTotal(metrics[5]);
            row.setCreatedAt(new Date());
            metricDailyRepo.save(row);
        }
    }

    private void seedUsers(TaOfficeInfo tenant, int tenantIndex) {
        for (int i = 0; i < 8; i++) {
            String name = FIRST[(tenantIndex + i) % FIRST.length] + " " + LAST[(tenantIndex + i) % LAST.length];
            TaUserSnapshot user = new TaUserSnapshot();
            user.setSnapshotId(tenant.getSeqNo() + "-u" + (i + 1));
            user.setTenantId(tenant.getTenantId());
            user.setDisplayName(name);
            user.setUpn(name.toLowerCase().replace(" ", ".") + "@" + SLUGS[tenantIndex] + ".com");
            user.setStatus(i % 6 == 0 ? "Disabled" : "Enabled");
            user.setLicenses(i % 3 == 0 ? "E3,E5" : i % 3 == 1 ? "A3" : "");
            user.setRole(i == 0 ? "Global Administrator" : i == 1 ? "User Administrator" : "—");
            user.setLocation(LOCATIONS[(tenantIndex + i) % LOCATIONS.length]);
            user.setLastSignIn(i % 5 == 0 ? "Never" : (i + 1) + "h ago");
            user.setCreated(new Date(System.currentTimeMillis() - (long) i * 86400000L));
            snapshotRepo.save(user);
        }
    }
}
