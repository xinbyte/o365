package hqr.o365.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaOfficeInfo;

@Service
public class SwitchConfig {

	private static final Logger log = LoggerFactory.getLogger(SwitchConfig.class);

	@Autowired
	private TaOfficeInfoRepo repo;

	@PersistenceContext
	private EntityManager entityManager;

	@Transactional
	@CacheEvict(value= {"cacheDomain","cacheLicense","cacheOfficeInfo","cacheRoleUser","cacheOfficeUser","cacheOfficeUserSearch","cacheDefaultPwd","cacheUserRole","cacheOrg","cacheTaUser","cacheInviteInfo","cacheApprpt","cacheSysInfo","cacheGlobalInd"}, allEntries = true)
	public boolean updateConfig(TaOfficeInfo enti) {
		try {
			repo.updateAllNo();
			entityManager.clear();
			repo.save(enti);
			return true;
		} catch (Exception e) {
			log.error("Failed to switch active tenant configuration", e);
			throw e;
		}
	}
}
