package hqr.o365.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.dao.TaInviteInfoRepo;
import hqr.o365.dao.TaOfficeInfoRepo;
import hqr.o365.domain.OfficeUser;
import hqr.o365.domain.TaInviteInfo;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphClient;
import hqr.o365.graph.GraphException;
import hqr.o365.graph.GraphInputValidator;
import hqr.o365.graph.GraphTokenService;

@Service
public class CreateOfficeUserByInviteCd {

	@Autowired
	private TaOfficeInfoRepo repo;

	@Autowired
	private GraphTokenService graphTokenService;

	@Autowired
	private GraphClient graphClient;

	@Autowired
	private TaInviteInfoRepo tii;

	@Autowired
	private GetOrganizationInfo goi;

	@Autowired
	private SecretCryptoService crypto;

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
			if (ta.getTenantId() == null || ta.getTenantId().trim().isEmpty()
					|| ta.getAppId() == null || ta.getAppId().trim().isEmpty()
					|| ta.getSecretId() == null || ta.getSecretId().trim().isEmpty()) {
				return fail(tiiDo, "无效的全局");
			}
			GraphInputValidator.validateTenantId(ta.getTenantId());
		} catch (GraphException ex) {
			return fail(tiiDo, "邀请码配置无效，请联系管理员");
		}

		String accessToken;
		try {
			accessToken = graphTokenService.getToken(ta);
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

			try {
				graphClient.post(ta, "/users", ou);
			} catch (GraphException ex) {
				String responseBody = ex.getMessage();
				if (ex.getStatus() == 400 && responseBody != null && responseBody.indexOf("same value") >= 0) {
					return failReusable(tiiDo, "此前缀已存在，请选择一个另外的前缀");
				}
				return fail(tiiDo, "创建用户出错");
			}

			for (String licenseId : licenseIds) {
				Map<String, Object> licenseItem = new LinkedHashMap<String, Object>();
				licenseItem.put("disabledPlans", Collections.emptyList());
				licenseItem.put("skuId", licenseId);
				Map<String, Object> payload = new LinkedHashMap<String, Object>();
				payload.put("addLicenses", Collections.singletonList(licenseItem));
				payload.put("removeLicenses", Collections.emptyList());
				try {
					graphClient.post(ta, "/users/" + safeUpn + "/assignLicense", payload);
				} catch (GraphException ex) {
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
