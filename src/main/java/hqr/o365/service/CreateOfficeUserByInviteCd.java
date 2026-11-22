package hqr.o365.service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.HttpClientErrorException.BadRequest;

import com.alibaba.fastjson2.JSON;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaInviteInfoRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.OfficeUser;
import hqr.o365.domain.TaInviteInfo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphInputValidator;

@Service
public class CreateOfficeUserByInviteCd {
	private final RestTemplate restTemplate = RestTemplateFactory.create(null);

	@Autowired
	private TaOfficeInfoRepo repo;

	@Autowired
	private ValidateAppInfo vai;

	@Autowired
	private TaInviteInfoRepo tii;

	@Autowired
	private GetOrganizationInfo goi;

	@Autowired
	private SecretCryptoService crypto;

	@Value("${UA}")
	private String ua;

	@CacheEvict(value = { "cacheOfficeUser", "cacheInviteInfo", "cacheOfficeUserSearch" }, allEntries = true)
	public String createCommonUser(String mailNickname, String displayName, String inviteCd, String password) {
		if (!crypto.isUnlocked()) {
			throw new VaultLockedException("Encryption vault is locked. An administrator must sign in to unlock it.");
		}

		String safeNickname = GraphInputValidator.validatePathSegment(mailNickname, "mailNickname");
		String safeDisplayName = displayName == null ? "" : displayName.trim();
		if (safeDisplayName.isEmpty()) {
			return "显示名称不能为空";
		}

		Optional<TaInviteInfo> opt = tii.findById(inviteCd);
		if (!opt.isPresent()) {
			return "无效的邀请码";
		}

		TaInviteInfo tiiDo = opt.get();
		Date currentDt = new Date();
		Date startDt = tiiDo.getStartDt();
		Date endDt = tiiDo.getEndDt();

		if (startDt != null && startDt.after(currentDt)) {
			return "此邀请码尚未生效";
		}
		if (endDt != null && endDt.before(currentDt)) {
			return "此邀请码已过期";
		}

		if (!"1".equals(tiiDo.getInviteStatus())) {
			if ("2".equals(tiiDo.getInviteStatus())) {
				return "此邀请码正被使用中";
			} else if ("3".equals(tiiDo.getInviteStatus())) {
				return "此邀请码已使用";
			} else if ("4".equals(tiiDo.getInviteStatus())) {
				return "此邀请码使用出现错误";
			}
			return "无效的邀请码状态";
		}

		Optional<TaOfficeInfo> opt1 = repo.findById(tiiDo.getSeqNo());
		if (!opt1.isPresent()) {
			return fail(tiiDo, "不存在的全局");
		}
		TaOfficeInfo ta = opt1.get();

		// Validate everything that can be checked locally before claiming the
		// invite. Once claimInvite() succeeds, every later failure must either
		// restore status 1 or explicitly mark the invite as failed.
		String suffix;
		String userPrincipalName;
		String safeUpn;
		List<String> licenseIds = new ArrayList<String>();
		try {
			suffix = normalizeSuffix(tiiDo.getSuffix());
			userPrincipalName = safeNickname + suffix;
			safeUpn = GraphInputValidator.validatePathSegment(userPrincipalName, "userPrincipalName");
			String licenses = tiiDo.getLicenses();
			if (licenses != null && !licenses.trim().isEmpty()) {
				for (String raw : licenses.split(",")) {
					String license = raw.trim();
					if (!license.isEmpty()) {
						licenseIds.add(GraphInputValidator.validateUuid(license, "skuId"));
					}
				}
			}
		} catch (GraphException ex) {
			return fail(tiiDo, "邀请码配置无效，请联系管理员");
		}

		String accessToken;
		try {
			accessToken = vai.fetchAccessToken(ta.getTenantId(), ta.getAppId(), ta.getSecretId());
		} catch (VaultLockedException ex) {
			// No claim has been made yet, so the invite remains reusable.
			throw ex;
		} catch (Exception ex) {
			accessToken = "";
		}
		if (accessToken == null || accessToken.isEmpty()) {
			return fail(tiiDo, "无效的全局");
		}

		// Atomically claim the invite code to prevent TOCTOU double-redemption.
		int claimed = tii.claimInvite(inviteCd, currentDt);
		if (claimed != 1) {
			return "此邀请码正被使用中";
		}
		tiiDo.setInviteStatus("2");

		try {
			OfficeUser ou = new OfficeUser();
			ou.setMailNickname(safeNickname);
			ou.setUserPrincipalName(userPrincipalName);
			ou.setDisplayName(safeDisplayName);
			ou.getPasswordProfile().setPassword(password);
			ou.getPasswordProfile().setForceChangePasswordNextSignIn(true);
			ou.setUsageLocation(goi.getUsageLocation(accessToken));
			String createUserJson = JSON.toJSONString(ou);

			String endpoint = "https://graph.microsoft.com/v1.0/users";
			HttpHeaders headers = new HttpHeaders();
			headers.set(HttpHeaders.USER_AGENT, ua);
			headers.add("Authorization", "Bearer " + accessToken);
			headers.setContentType(MediaType.APPLICATION_JSON);
			HttpEntity<String> requestEntity = new HttpEntity<String>(createUserJson, headers);
			try {
				ResponseEntity<String> response = restTemplate.postForEntity(endpoint, requestEntity, String.class);
				if (response.getStatusCodeValue() != 201) {
					return fail(tiiDo, "创建用户出错");
				}
				Thread.sleep(500);
			} catch (BadRequest ex) {
				String responseBody = ex.getResponseBodyAsString();
				if (responseBody != null && responseBody.indexOf("same value") >= 0) {
					return failReusable(tiiDo, "此前缀已存在，请选择一个另外的前缀");
				}
				return fail(tiiDo, "创建用户出错");
			}

			for (String licenseId : licenseIds) {
				String licenseJson = "{\"addLicenses\": [{\"disabledPlans\": [],\"skuId\": \""
						+ licenseId + "\"}],\"removeLicenses\": []}";
				endpoint = "https://graph.microsoft.com/v1.0/users/" + safeUpn + "/assignLicense";

				HttpHeaders licenseHeaders = new HttpHeaders();
				licenseHeaders.set(HttpHeaders.USER_AGENT, ua);
				licenseHeaders.add("Authorization", "Bearer " + accessToken);
				licenseHeaders.setContentType(MediaType.APPLICATION_JSON);
				HttpEntity<String> licenseRequest = new HttpEntity<String>(licenseJson, licenseHeaders);
				ResponseEntity<String> licenseResponse = restTemplate.postForEntity(endpoint, licenseRequest, String.class);
				if (licenseResponse.getStatusCodeValue() != 200) {
					return fail(tiiDo, "分配订阅时出错");
				}
			}

			success(tiiDo, userPrincipalName);
			return "0|" + userPrincipalName;
		} catch (VaultLockedException ex) {
			failReusable(tiiDo, "加密库已锁定");
			throw ex;
		} catch (Exception ex) {
			return fail(tiiDo, "创建用户出错");
		}
	}

	private String normalizeSuffix(String raw) {
		String value = raw == null ? "" : raw.trim();
		if (value.isEmpty()) {
			throw new GraphException(400, "INVALID_INVITE_SUFFIX", "Invite code has no email suffix");
		}
		if (value.startsWith("@")) {
			value = value.substring(1);
		}
		return "@" + GraphInputValidator.validateDomain(value);
	}

	private String fail(TaInviteInfo invite, String message) {
		invite.setResult(message);
		invite.setInviteStatus("4");
		tii.save(invite);
		return message;
	}

	private String failReusable(TaInviteInfo invite, String message) {
		invite.setResult(message);
		invite.setInviteStatus("1");
		tii.save(invite);
		return message;
	}

	private void success(TaInviteInfo invite, String upn) {
		invite.setResult(upn);
		invite.setInviteStatus("3");
		tii.save(invite);
	}
}
