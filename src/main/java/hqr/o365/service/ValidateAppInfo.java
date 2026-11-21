package hqr.o365.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import hqr.o365.config.VaultLockedException;
import hqr.o365.domain.TaOfficeInfo;
import hqr.o365.graph.GraphInputValidator;
import hqr.o365.graph.GraphTokenService;

/**
 * Thread-safe adapter for exchanging application credentials for an app-only
 * Microsoft Graph token. Delegates to GraphTokenService and keeps legacy
 * getAccessToken() calls isolated per thread so concurrent multi-tenant
 * operations cannot bleed tokens across threads.
 */
@Service
public class ValidateAppInfo {

	@Autowired
	private GraphTokenService graphTokenService;

	private final ThreadLocal<String> accessToken = ThreadLocal.withInitial(() -> "");

	public String getAccessToken() {
		String token = accessToken.get();
		return token == null ? "" : token;
	}

	public void setAccessToken(String token) {
		if (token == null || token.isEmpty()) {
			accessToken.remove();
		} else {
			accessToken.set(token);
		}
	}

	public String fetchAccessToken(String tenantId, String appId, String secretId) {
		String safeTenantId = GraphInputValidator.validateTenantId(tenantId);
		TaOfficeInfo tenant = new TaOfficeInfo();
		tenant.setTenantId(safeTenantId);
		tenant.setAppId(appId);
		tenant.setSecretId(secretId);
		return graphTokenService.getToken(tenant);
	}

	public boolean checkAndGet(String tenantId, String appId, String secretId) {
		try {
			String token = fetchAccessToken(tenantId, appId, secretId);
			if (token != null && !token.isEmpty()) {
				accessToken.set(token);
				return true;
			}
			accessToken.remove();
			return false;
		} catch (VaultLockedException e) {
			accessToken.remove();
			throw e;
		} catch (Exception e) {
			accessToken.remove();
			return false;
		}
	}
}
