package hqr.o365.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import hqr.o365.domain.TaJob;

public interface TaJobRepo extends JpaRepository<TaJob, String> {
    List<TaJob> findTop100ByOrderByCreatedAtDesc();
    List<TaJob> findByTenantIdOrderByCreatedAtDesc(String tenantId);
}
