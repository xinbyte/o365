package hqr.o365.service;

import java.util.Date;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.domain.TaMasterCd;

@Service
public class UpdateSystemInfo {

	@Autowired
	private TaMasterCdRepo tmc;

	@Autowired
	private ScanAppStatusService genRpt;

	@Autowired
	private SecretCryptoService crypto;

	@CacheEvict(value = { "cacheSysInfo", "cacheGlobalInd", "cacheDefaultPwd", "cacheLicense", "cacheOfficeUser",
			"cacheOfficeUserSearch" }, allEntries = true)
	public boolean updateInfo(String keyTy, String cd, String decode) {
		boolean flag = false;
		String storedValue = (cd != null && !cd.isEmpty() && SecretCryptoService.isSensitiveSettingKey(keyTy))
				? crypto.encrypt(cd)
				: cd;
		Optional<TaMasterCd> opt = tmc.findById(keyTy);
		if (opt.isPresent()) {
			TaMasterCd enti = opt.get();
			enti.setCd(storedValue);
			enti.setDecode(decode);
			tmc.saveAndFlush(enti);
			if ("GEN_APP_RPT_CRON".equals(enti.getKeyTy())) {
				genRpt.setCron(enti.getCd());
			}
			flag = true;
		} else {
			TaMasterCd enti = new TaMasterCd();
			enti.setKeyTy(keyTy);
			enti.setCd(storedValue);
			enti.setDecode(decode);
			enti.setLastUpdateId("o365");
			enti.setLastUpdateDt(new Date());
			tmc.saveAndFlush(enti);
			flag = true;
		}
		return flag;
	}
}
