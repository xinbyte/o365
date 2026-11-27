package hqr.o365.service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaAppRptRepo;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaAppRpt;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphInputValidator;
import hqr.o365.graph.GraphTokenService;

@Service
public class ScanAppStatusServiceForOne {

	private static final Logger log = LoggerFactory.getLogger(ScanAppStatusServiceForOne.class);

	@Autowired
	private TaOfficeInfoRepo toi;

	@Autowired
	private TaAppRptRepo tar;

	@Autowired
	private GraphTokenService graphTokenService;

	@Autowired
	private GraphClient graphClient;

	@Autowired
	private TaMasterCdRepo tmc;

	@Autowired
	private SecretCryptoService crypto;

	@Autowired(required = false)
	private PlatformTransactionManager transactionManager;

	@CacheEvict(value = "cacheApprpt", allEntries = true)
	public void execute(String seqNos) {
		if (!crypto.isUnlocked()) {
			throw new VaultLockedException("Encryption vault is locked. An administrator must sign in to unlock it.");
		}
		String[] arr = seqNos.split(",");
		for (String arrStr : arr) {
			int seqNo = Integer.parseInt(arrStr);
			Optional<TaOfficeInfo> one = toi.findById(seqNo);
			if (!one.isPresent()) {
				continue;
			}
			TaOfficeInfo tt = one.get();
			// Verify token before mutating existing report rows
			try {
				String token = graphTokenService.getToken(tt);
				if (token == null || token.isEmpty()) {
					throw new GraphException(401, "TENANT_TOKEN_FAILED",
							"Unable to obtain a Microsoft Graph token for tenant " + tt.getSeqNo());
				}
			} catch (VaultLockedException ex) {
				throw ex;
			} catch (GraphException ex) {
				throw new GraphException(401, "TENANT_TOKEN_FAILED",
						"Unable to obtain a Microsoft Graph token for tenant " + tt.getSeqNo());
			} catch (Exception ex) {
				throw new GraphException(401, "TENANT_TOKEN_FAILED",
						"Unable to obtain a Microsoft Graph token for tenant " + tt.getSeqNo());
			}

			TaAppRpt taAppRpt = new TaAppRpt();
			taAppRpt.setTenantId(tt.getTenantId());
			taAppRpt.setAppId(tt.getAppId());
			taAppRpt.setSecretId(tt.getSecretId());
			taAppRpt.setRemarks(tt.getRemarks());

			String roleId = "62e90394-69f5-4237-9190-012177145e10";
			Optional<TaMasterCd> opt = tmc.findById("DEFAULT_ADMIN_ROLE_ID");
			if (opt.isPresent()) {
				roleId = opt.get().getCd();
			}

			try {
				JsonNode countNode = graphClient.get(tt, "/directoryRoles/roleTemplateId=" + roleId + "/members/$count", null, true);
				if (countNode != null && !countNode.isMissingNode()) {
					String totalAdmin = countNode.asText();
					taAppRpt.setTotalGlobalAdmin(totalAdmin);
					log.debug("Total Global admin for {} is {}", taAppRpt.getTenantId(), totalAdmin);
				}
			} catch (Exception e) {
				log.warn("Failed to query tenant metric for {}: {}", taAppRpt.getTenantId(), e.getMessage());
			}

			try {
				Map<String, String> query = Collections.singletonMap("$filter", "accountEnabled eq true");
				JsonNode countNode = graphClient.get(tt, "/directoryRoles/roleTemplateId=" + roleId + "/members/$count", query, true);
				if (countNode != null && !countNode.isMissingNode()) {
					String activeAdmin = countNode.asText();
					taAppRpt.setEnableGlobalAdmin(activeAdmin);
					log.debug("Total active admin for {} is {}", taAppRpt.getTenantId(), activeAdmin);
				}
			} catch (Exception e) {
				log.warn("Failed to query tenant metric for {}: {}", taAppRpt.getTenantId(), e.getMessage());
			}

			try {
				Map<String, String> query = Collections.singletonMap("$filter", "accountEnabled eq false");
				JsonNode countNode = graphClient.get(tt, "/directoryRoles/roleTemplateId=" + roleId + "/members/$count", query, true);
				if (countNode != null && !countNode.isMissingNode()) {
					String inActiveAdmin = countNode.asText();
					taAppRpt.setDisableGloablAdmin(inActiveAdmin);
					log.debug("Total inactive admin for {} is {}", taAppRpt.getTenantId(), inActiveAdmin);
				}
			} catch (Exception e) {
				log.warn("Failed to query tenant metric for {}: {}", taAppRpt.getTenantId(), e.getMessage());
			}

			try {
				JsonNode countNode = graphClient.get(tt, "/users/$count", null, true);
				if (countNode != null && !countNode.isMissingNode()) {
					String totalUser = countNode.asText();
					taAppRpt.setTotalUser(totalUser);
					log.debug("Total user for {} is {}", taAppRpt.getTenantId(), totalUser);
				}
			} catch (Exception e) {
				log.warn("Failed to query tenant metric for {}: {}", taAppRpt.getTenantId(), e.getMessage());
			}

			try {
				JsonNode perms = graphClient.get(tt, "/sites/root/drive/root/permissions", null, false);
				JsonNode ja = perms.path("value");
				taAppRpt.setSpo(ja.isArray() && ja.size() > 0 ? "可用" : "不可用");
			} catch (GraphException e) {
				log.warn("SharePoint status check failed for tenant {}: {}", taAppRpt.getTenantId(), e.getMessage());
				if (e.getStatus() == 400) {
					taAppRpt.setSpo("无SPO订阅");
				} else if (e.getStatus() == 429 || e.getStatus() == 502 || e.getStatus() == 404) {
					taAppRpt.setSpo("不可用");
				} else {
					checkSPO(tt, taAppRpt);
				}
			} catch (Exception e) {
				log.warn("SharePoint status check failed for tenant {}: {}", taAppRpt.getTenantId(), e.getMessage());
				taAppRpt.setSpo("未知的");
			}

			log.debug("SPO for {} is {}", taAppRpt.getTenantId(), taAppRpt.getSpo());
			taAppRpt.setRptDt(new Date());
			replaceTenantReport(tt.getTenantId(), taAppRpt);
		}
	}

	private void checkSPO(TaOfficeInfo tenant, TaAppRpt taAppRpt) {
		List<String> testUserList = new ArrayList<String>();
		try {
			Map<String, String> query = new LinkedHashMap<String, String>();
			query.put("$select", "userPrincipalName");
			JsonNode root = graphClient.get(tenant, "/users", query, false);
			JsonNode ja = root.path("value");
			int userCnt = ja.size();
			if (userCnt == 1) {
				testUserList.add(ja.get(0).path("userPrincipalName").asText());
			} else if (userCnt >= 2) {
				SecureRandom sran = new SecureRandom();
				int r0 = sran.nextInt(userCnt);
				int r1 = (r0 + 1 >= userCnt) ? r0 - 1 : r0 + 1;
				testUserList.add(ja.get(r0).path("userPrincipalName").asText());
				testUserList.add(ja.get(r1).path("userPrincipalName").asText());
			}
		} catch (Exception e) {
			log.warn("Failed to sample users for SPO check on tenant {}: {}", taAppRpt.getTenantId(), e.getMessage());
		}

		if (testUserList.isEmpty()) {
			taAppRpt.setSpo("未知的");
			return;
		}
		int spo0Cnt = 0;
		for (String userId : testUserList) {
			try {
				String safeUserId = GraphInputValidator.validatePathSegment(userId, "userId");
				graphClient.get(tenant, "/users/" + safeUserId + "/drive", null, false);
				break;
			} catch (GraphException ex) {
				if (ex.getStatus() == 404 && ex.getMessage() != null && ex.getMessage().contains("UnknownError")) {
					spo0Cnt++;
				} else if (ex.getStatus() == 429) {
					spo0Cnt++;
				} else {
					break;
				}
			}
		}
		taAppRpt.setSpo(spo0Cnt == testUserList.size() ? "不可用" : "可用");
	}

	private void replaceTenantReport(String tenantId, TaAppRpt nextReport) {
		if (transactionManager != null) {
			new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
				tar.deleteByTenantId(tenantId);
				tar.saveAndFlush(nextReport);
			});
		} else {
			tar.deleteByTenantId(tenantId);
			tar.saveAndFlush(nextReport);
		}
	}
}
