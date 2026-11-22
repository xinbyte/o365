package hqr.o365.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaOfficeInfo;

@Service
public class SwitchConfig {
	
	@Autowired
	private TaOfficeInfoRepo repo;

	@PersistenceContext
	private EntityManager entityManager;
	
	//Clean all the cache which switch the App
	@CacheEvict(value= {"cacheDomain","cacheLicense","cacheOfficeInfo","cacheRoleUser","cacheOfficeUser","cacheOfficeUserSearch","cacheDefaultPwd","cacheUserRole","cacheOrg","cacheTaUser","cacheInviteInfo","cacheApprpt","cacheSysInfo","cacheGlobalInd"}, allEntries = true)
	public boolean updateConfig(TaOfficeInfo enti) {
		boolean flag = false;
		try {
			repo.updateAllNo();
			// updateAllNo is a native query. Clear the persistence context so a
			// managed tenant cannot keep a stale selected=true state after the
			// native bulk update, then merge the intended tenant explicitly.
			entityManager.clear();
			repo.save(enti);
			flag = true;
		}
		catch (Exception e) {
			e.printStackTrace();
			flag = false;
		}
		return flag;
	}
	
}
