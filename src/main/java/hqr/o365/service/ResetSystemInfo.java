package hqr.o365.service;

import java.sql.Connection;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.domain.TaMasterCd;

@Service
public class ResetSystemInfo {

	private static final Logger log = LoggerFactory.getLogger(ResetSystemInfo.class);

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TaMasterCdRepo tmc;

	@Autowired
	private ScanAppStatusService sass;

	@Transactional
	@CacheEvict(value= {"cacheSysInfo","cacheGlobalInd","cacheDefaultPwd"}, allEntries = true)
	public boolean executeSql() {
		if (jdbc.getDataSource() == null) {
			return false;
		}
		Optional<TaMasterCd> opt = tmc.findById("GLOBAL_REG");
		TaMasterCd globalReg = opt.orElse(null);

		Connection conn = DataSourceUtils.getConnection(jdbc.getDataSource());
		try {
			tmc.deleteAll();
			tmc.flush();
			ScriptUtils.executeSqlScript(conn, new EncodedResource(new ClassPathResource("ta_master_cd.sql"), "utf-8"));
			if (globalReg != null) {
				tmc.saveAndFlush(globalReg);
			}
			tmc.findById("GEN_APP_RPT_CRON").ifPresent(cron -> sass.setCron(cron.getCd()));
			return true;
		} catch (Exception e) {
			log.error("Failed to reset system configuration", e);
			throw new IllegalStateException("Failed to reset system configuration", e);
		} finally {
			DataSourceUtils.releaseConnection(conn, jdbc.getDataSource());
		}
	}
}
