package hqr.o365.service;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.HttpClientErrorException.BadRequest;
import org.springframework.web.client.HttpClientErrorException.NotFound;
import org.springframework.web.client.HttpClientErrorException.TooManyRequests;
import org.springframework.web.client.HttpServerErrorException.BadGateway;
import org.springframework.web.client.ResponseErrorHandler;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaAppRptRepo;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.TaAppRpt;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphException;
import hqr.o365.service.ValidateAppInfo;

@Service
public class ScanAppStatusServiceForOne {

	private static final Logger log = LoggerFactory.getLogger(ScanAppStatusServiceForOne.class);
	
	private RestTemplate restTemplate = RestTemplateFactory.create(null);

	@Autowired
	private TaOfficeInfoRepo toi;
	
	@Autowired
	private TaAppRptRepo tar;
	
	@Autowired
	private ValidateAppInfo vai;
	
	@Autowired
	private TaMasterCdRepo tmc;

	@Autowired
	private SecretCryptoService crypto;

	@Autowired(required = false)
	private PlatformTransactionManager transactionManager;
	
	@Value("${UA}")
    private String ua;
	
	@CacheEvict(value="cacheApprpt", allEntries = true)
	public void execute(String seqNos) {
		if (!crypto.isUnlocked()) {
			throw new VaultLockedException("Encryption vault is locked. An administrator must sign in to unlock it.");
		}
		//copy the tenant id from ta_office_info to ta_app_rpt
		String arr[] = seqNos.split(",");
		for (String arrStr : arr) {
			int seqNo = Integer.parseInt(arrStr);
			Optional<TaOfficeInfo> one =  toi.findById(seqNo);
			if(one.isPresent()) {
				TaOfficeInfo tt = one.get();
				try {
				// Verify token before mutating existing report rows
				if (!vai.checkAndGet(tt.getTenantId(), tt.getAppId(), tt.getSecretId())) {
					throw new GraphException(401, "TENANT_TOKEN_FAILED",
							"Unable to obtain a Microsoft Graph token for tenant " + tt.getSeqNo());
				}
				TaAppRpt taAppRpt = new TaAppRpt();
				taAppRpt.setTenantId(tt.getTenantId());
				taAppRpt.setAppId(tt.getAppId());
				taAppRpt.setSecretId(tt.getSecretId());
				taAppRpt.setRemarks(tt.getRemarks());
				
				//get all the info from ta_app_rpt and scan it
				String roleId = "62e90394-69f5-4237-9190-012177145e10";
				Optional<TaMasterCd> opt = tmc.findById("DEFAULT_ADMIN_ROLE_ID");
				if(opt.isPresent()) {
					TaMasterCd cd = opt.get();
					roleId = cd.getCd();
				}
				String accessToken = vai.getAccessToken();
				if(!"".equals(accessToken)) {
					//get total admin user
					String endpoint1 = "https://graph.microsoft.com/v1.0/directoryRoles/roleTemplateId="+roleId+"/members/$count";
					HttpHeaders headers = new HttpHeaders();
					headers.set(HttpHeaders.USER_AGENT, ua);
					headers.add("Authorization", "Bearer "+accessToken);
					headers.add("ConsistencyLevel", "eventual");
					String body="";
					HttpEntity<String> requestEntity = new HttpEntity<String>(body, headers);
					try {
						ResponseEntity<String> response= restTemplate.exchange(URLDecoder.decode(endpoint1, StandardCharsets.UTF_8), HttpMethod.GET, requestEntity, String.class);
						if(response.getStatusCodeValue()==200) {
							String totalAdmin = response.getBody();
							taAppRpt.setTotalGlobalAdmin(totalAdmin);
							log.debug("Total Global admin for {} is {}", taAppRpt.getTenantId(), totalAdmin);
						}
					}
					catch (Exception e) {
						log.warn("Failed to query tenant metric for {}: {}", taAppRpt.getTenantId(), e.getMessage());
					}
					
					//get active admin
					String endpoint2 = "https://graph.microsoft.com/v1.0/directoryRoles/roleTemplateId="+roleId+"/members/$count?"+"$filter=accountEnabled eq true";
					HttpHeaders headers2 = new HttpHeaders();
					headers2.set(HttpHeaders.USER_AGENT, ua);
					headers2.add("Authorization", "Bearer "+accessToken);
					headers2.add("ConsistencyLevel", "eventual");
					String body2="";
					HttpEntity<String> requestEntity2 = new HttpEntity<String>(body2, headers2);
					try {
						ResponseEntity<String> response2= restTemplate.exchange(URLDecoder.decode(endpoint2, StandardCharsets.UTF_8), HttpMethod.GET, requestEntity2, String.class);
						if(response2.getStatusCodeValue()==200) {
							String activeAdmin = response2.getBody();
							taAppRpt.setEnableGlobalAdmin(activeAdmin);
							log.debug("Total active admin for {} is {}", taAppRpt.getTenantId(), activeAdmin);
						}
						else {
						}
					}
					catch (Exception e) {
						log.warn("Failed to query tenant metric for {}: {}", taAppRpt.getTenantId(), e.getMessage());
					}
					
					//get inactive admin
					String endpoint3 = "https://graph.microsoft.com/v1.0/directoryRoles/roleTemplateId="+roleId+"/members/$count?"+"$filter=accountEnabled eq false";
					HttpHeaders headers3 = new HttpHeaders();
					headers3.set(HttpHeaders.USER_AGENT, ua);
					headers3.add("Authorization", "Bearer "+accessToken);
					headers3.add("ConsistencyLevel", "eventual");
					String body3="";
					HttpEntity<String> requestEntity3 = new HttpEntity<String>(body3, headers3);
					try {
						ResponseEntity<String> response3= restTemplate.exchange(URLDecoder.decode(endpoint3, StandardCharsets.UTF_8), HttpMethod.GET, requestEntity3, String.class);
						if(response3.getStatusCodeValue()==200) {
							String inActiveAdmin = response3.getBody();
							taAppRpt.setDisableGloablAdmin(inActiveAdmin);
							log.debug("Total inactive admin for {} is {}", taAppRpt.getTenantId(), inActiveAdmin);
						}
					}
					catch (Exception e) {
						log.warn("Failed to query tenant metric for {}: {}", taAppRpt.getTenantId(), e.getMessage());
					}
					
					//get total user
					String endpoint4 = "https://graph.microsoft.com/v1.0/users/$count";
					HttpHeaders headers4 = new HttpHeaders();
					headers4.set(HttpHeaders.USER_AGENT, ua);
					headers4.add("Authorization", "Bearer "+accessToken);
					headers4.add("ConsistencyLevel", "eventual");
					String body4="";
					HttpEntity<String> requestEntity4 = new HttpEntity<String>(body4, headers4);
					try {
						ResponseEntity<String> response4= restTemplate.exchange(URLDecoder.decode(endpoint4, StandardCharsets.UTF_8), HttpMethod.GET, requestEntity4, String.class);
						if(response4.getStatusCodeValue()==200) {
							String totalUser = response4.getBody();
							taAppRpt.setTotalUser(totalUser);
							log.debug("Total user for {} is {}", taAppRpt.getTenantId(), totalUser);
						}
					}
					catch (Exception e) {
						log.warn("Failed to query tenant metric for {}: {}", taAppRpt.getTenantId(), e.getMessage());
					}
					
					//check spo
					String endpoint5 = "https://graph.microsoft.com/v1.0/sites/root/drive/root/permissions";
					HttpHeaders headers5 = new HttpHeaders();
					headers5.set(HttpHeaders.USER_AGENT, ua);
					headers5.add("Authorization", "Bearer "+accessToken);
					String body5="";
					HttpEntity<String> requestEntity5 = new HttpEntity<String>(body5, headers5);
					try {
						ResponseEntity<String> response5 = restTemplate.exchange(URLDecoder.decode(endpoint5, StandardCharsets.UTF_8), HttpMethod.GET, requestEntity5, String.class);
						//200 -> OD is normal
						//429 -> SPO=0
						//400 -> No OD
						//403 -> Do not has enough permission provided in the API Need Sites.FullControl.All
						//404 -> SPO=0
						if(response5.getStatusCodeValue()==200) {
							JSONObject jo = JSON.parseObject(response5.getBody());
							JSONArray ja = jo.getJSONArray("value");
							
							if(ja.size()>0) {
								taAppRpt.setSpo("可用");	
							}
							else {
								taAppRpt.setSpo("不可用");	
							}
						}
					}
					catch (Exception e) {
						log.warn("SharePoint status check failed for tenant {}: {}", taAppRpt.getTenantId(), e.getMessage());
						if(e instanceof BadRequest) {
							taAppRpt.setSpo("无SPO订阅");
						}
						else if(e instanceof TooManyRequests || e instanceof BadGateway || e instanceof NotFound) {
							taAppRpt.setSpo("不可用");
						}
						else {
							taAppRpt.setSpo("未知的");
						}
					}
					
					log.debug("SPO for {} is {}", taAppRpt.getTenantId(), taAppRpt.getSpo());
					
					taAppRpt.setRptDt(new Date());
					replaceTenantReport(tt.getTenantId(), taAppRpt);
					
				}
				} finally {
					vai.setAccessToken(null);
				}
			}
		}
	}
 
	private void checkSPO(TaAppRpt taAppRpt, String accessToken) {
		List<String> testUserList = new ArrayList<String>();

		String endpoint1 = "https://graph.microsoft.com/v1.0/users?$select=userPrincipalName";
		HttpHeaders headers1 = new HttpHeaders();
		headers1.set(HttpHeaders.USER_AGENT, ua);
		headers1.add("Authorization", "Bearer "+accessToken);
		String body1="";
		HttpEntity<String> requestEntity1 = new HttpEntity<String>(body1, headers1);
		try {
			ResponseEntity<String> response1 = restTemplate.exchange(URLDecoder.decode(endpoint1, StandardCharsets.UTF_8), HttpMethod.GET, requestEntity1, String.class);
			if(response1.getStatusCodeValue()==200) {
				JSONObject jo = JSON.parseObject(response1.getBody());
				JSONArray ja = jo.getJSONArray("value");
				int userCnt = ja.size();
				if(userCnt<2) {
					String userPrincipalName = ja.getJSONObject(0).getString("userPrincipalName");
					testUserList.add(userPrincipalName);
				}
				else {
					//get 2 consecutive random user
					SecureRandom sran = new SecureRandom();
					int r0 = sran.nextInt(userCnt);
					int r1 = 0;
					if(r0+1>=userCnt) {
						r1 = r0 - 1;
					}
					else {
						r1 = r0 + 1;
					}
					String userPrincipalName1 = ja.getJSONObject(r0).getString("userPrincipalName");
					String userPrincipalName2 = ja.getJSONObject(r1).getString("userPrincipalName");
					testUserList.add(userPrincipalName1);
					testUserList.add(userPrincipalName2);
				}
			}
		}
		catch (Exception e) {
			log.warn("Failed to sample users for SPO check on tenant {}: {}", taAppRpt.getTenantId(), e.getMessage());
		}
		
		//200 -> has SPO license and init the OD
		//401 -> not init OD
		//403 -> no license
		//404 -> SPO0 or user does not reset password
		//400 -> ?
		//429 -> SPO0 (All user 429, no matter has license or not)
		//592 -> ?
		//if 2 users = 429 or 404, then all consider as SPO0
		String spoStatus = "未知的";
		int spo0Cnt = 0;
		if(testUserList.size()>0) {
			for(String userId: testUserList) {
				String endpoint2 = "https://graph.microsoft.com/v1.0/users/"+userId+"/drive";
				HttpHeaders headers2 = new HttpHeaders();
				headers2.set(HttpHeaders.USER_AGENT, ua);
				headers2.add("Authorization", "Bearer "+accessToken);
				String body2="";
				HttpEntity<String> requestEntity2 = new HttpEntity<String>(body2, headers2);
				
				restTemplate.setErrorHandler(new ResponseErrorHandler() {
					@Override
					public boolean hasError(ClientHttpResponse response) throws IOException {
						return false;
					}
					@Override
					public void handleError(java.net.URI url, HttpMethod method, ClientHttpResponse response) throws IOException {}
				});
				ResponseEntity<String> response2 = restTemplate.exchange(URLDecoder.decode(endpoint2, StandardCharsets.UTF_8), HttpMethod.GET, requestEntity2, String.class);
				String body = response2.getBody();
				//404 maybe SPO0
				if(response2.getStatusCodeValue()==404) {
					JSONObject jb = JSON.parseObject(body);
					JSONObject jb404 = jb.getJSONObject("error");
					String errorCd = jb404.getString("code");
					if("UnknownError".equalsIgnoreCase(errorCd)) {
						spo0Cnt ++;
					}
				}
				//429 SPO0
				else if(response2.getStatusCodeValue()==429) {
					spo0Cnt ++;
				}
				//other value not SPO0
				else {
					break;
				}

			}
			
			if(spo0Cnt==testUserList.size()) {
				spoStatus = "不可用";
			}
			else {
				spoStatus = "可用";
			}
			taAppRpt.setSpo(spoStatus);
		}
		else {
			taAppRpt.setSpo("未知的");
		}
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
