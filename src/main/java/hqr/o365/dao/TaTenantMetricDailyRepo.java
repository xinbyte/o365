package hqr.o365.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import hqr.o365.domain.TaTenantMetricDaily;

public interface TaTenantMetricDailyRepo extends JpaRepository<TaTenantMetricDaily, String> {
    List<TaTenantMetricDaily> findByTenantIdAndSnapshotDateGreaterThanEqualOrderBySnapshotDateAsc(String tenantId, String from);
    List<TaTenantMetricDaily> findBySnapshotDateGreaterThanEqualOrderBySnapshotDateAsc(String from);
    List<TaTenantMetricDaily> findAllByOrderBySnapshotDateAsc();
}
