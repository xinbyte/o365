package hqr.o365.dao;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import hqr.o365.domain.TaAppRpt;

@Repository
public interface TaAppRptRepo extends JpaRepository<TaAppRpt, Integer>{

	@Transactional
	long deleteByTenantId(String tenantId);

	List<TaAppRpt> findByTenantIdOrderByRptDtDesc(String tenantId);

	@Query(value = "select * from ta_app_rpt where secret_id is not null "
			+ "and secret_id <> '' and secret_id not like 'enc:v1:%'", nativeQuery = true)
	List<TaAppRpt> findPlaintextSecrets();

}
