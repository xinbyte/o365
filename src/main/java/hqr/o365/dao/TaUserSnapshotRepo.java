package hqr.o365.dao;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import hqr.o365.domain.TaUserSnapshot;

@Repository
public interface TaUserSnapshotRepo extends JpaRepository<TaUserSnapshot, String> {
    List<TaUserSnapshot> findByTenantIdOrderByDisplayNameAsc(String tenantId);
    @org.springframework.transaction.annotation.Transactional
    long deleteByTenantId(String tenantId);
}
