package hqr.o365.api;

import java.time.LocalDate;
import java.util.Date;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import hqr.o365.dao.TaTenantMetricDailyRepo;
import hqr.o365.domain.TaTenantMetric;
import hqr.o365.domain.TaTenantMetricDaily;

@Service
public class TenantMetricHistoryService {

    @Autowired
    private TaTenantMetricDailyRepo repo;

    @Transactional
    public void record(TaTenantMetric metric) {
        if (metric == null || metric.getTenantId() == null) return;
        String date = LocalDate.now().toString();
        String id = metric.getTenantId() + "|" + date;
        Optional<TaTenantMetricDaily> existing = repo.findById(id);
        TaTenantMetricDaily row = existing.isPresent() ? existing.get() : new TaTenantMetricDaily();
        row.setId(id);
        row.setTenantId(metric.getTenantId());
        row.setSnapshotDate(date);
        row.setUsers(metric.getUsers());
        row.setAdmins(metric.getAdmins());
        row.setLicenseUsed(metric.getLicenseUsed());
        row.setLicenseTotal(metric.getLicenseTotal());
        row.setDomainsVerified(metric.getDomainsVerified());
        row.setDomainsTotal(metric.getDomainsTotal());
        row.setCreatedAt(new Date());
        repo.save(row);
    }
}
