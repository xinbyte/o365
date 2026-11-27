package hqr.o365.graph;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.config.VaultLockedException;
import hqr.o365.domain.TaOfficeInfo;

/**
 * Thread-safe, bounded per-tenant app-only token cache.
 */
@Service
public class GraphTokenService {

    private static final int MAX_CACHE_ENTRIES = 1024;

    private static final class CachedToken {
        private final String accessToken;
        private final long expiresAt;

        private CachedToken(String accessToken, long expiresAt) {
            this.accessToken = accessToken;
            this.expiresAt = expiresAt;
        }
    }

    private final RestTemplate restTemplate = tokenRestTemplate();

    private static RestTemplate tokenRestTemplate() {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(30));
        return new RestTemplate(factory);
    }

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, CachedToken> cache = new ConcurrentHashMap<String, CachedToken>();
    private final Map<String, Object> locks = new ConcurrentHashMap<String, Object>();

    @Autowired
    private SecretCryptoService crypto;

    @Value("${graph.login-base-url:https://login.microsoftonline.com}")
    private String loginBaseUrl;

    public String getToken(TaOfficeInfo tenant) {
        if (!crypto.isUnlocked()) {
            throw new VaultLockedException("Encryption vault is locked. An administrator must sign in to unlock it.");
        }
        String safeTenantId = GraphInputValidator.validateTenantId(tenant.getTenantId());
        String key = cacheKey(safeTenantId, tenant.getAppId());
        CachedToken cached = cache.get(key);
        long now = System.currentTimeMillis();
        if (cached != null && cached.expiresAt > now + 60_000L) {
            return cached.accessToken;
        }
        if (locks.size() > MAX_CACHE_ENTRIES) {
            locks.clear();
        }
        Object lock = locks.computeIfAbsent(key, k -> new Object());
        synchronized (lock) {
            long innerNow = System.currentTimeMillis();
            cached = cache.get(key);
            if (cached != null && cached.expiresAt > innerNow + 60_000L) {
                return cached.accessToken;
            }
            if (cache.size() >= MAX_CACHE_ENTRIES) {
                cache.entrySet().removeIf(entry -> entry.getValue().expiresAt <= innerNow);
                if (cache.size() >= MAX_CACHE_ENTRIES) {
                    cache.clear();
                }
            }
            CachedToken fresh = requestToken(tenant, safeTenantId);
            cache.put(key, fresh);
            return fresh.accessToken;
        }
    }

    public void invalidate(TaOfficeInfo tenant) {
        if (tenant == null) return;
        String safeTenantId = tenant.getTenantId() == null ? "" : tenant.getTenantId().trim();
        String key = cacheKey(safeTenantId, tenant.getAppId());
        cache.remove(key);
    }

    private String cacheKey(String tenantId, String appId) {
        return tenantId + "|" + (appId == null ? "" : appId.trim());
    }

    private CachedToken requestToken(TaOfficeInfo tenant, String safeTenantId) {
        String url = UriComponentsBuilder.fromHttpUrl(loginBaseUrl)
                .pathSegment(safeTenantId, "oauth2", "v2.0", "token")
                .toUriString();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("client_id", tenant.getAppId());
        form.add("client_secret", crypto.decrypt(tenant.getSecretId()));
        form.add("grant_type", "client_credentials");
        form.add("scope", "https://graph.microsoft.com/.default");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<MultiValueMap<String, String>>(form, headers);
        int attempts = 0;
        while (true) {
            try {
                ResponseEntity<String> response = restTemplate.postForEntity(url, request, String.class);
                JsonNode body = objectMapper.readTree(response.getBody());
                String accessToken = body.path("access_token").asText(null);
                long expiresIn = body.path("expires_in").asLong(3600);
                if (accessToken == null || accessToken.isEmpty()) {
                    throw new GraphException(502, "TOKEN_MISSING", "Microsoft identity platform returned no access token");
                }
                return new CachedToken(accessToken, System.currentTimeMillis() + expiresIn * 1000L);
            } catch (HttpStatusCodeException ex) {
                int status = ex.getRawStatusCode();
                if ((status == 429 || status == 503 || status == 504) && attempts < 2) {
                    attempts++;
                    try {
                        Thread.sleep(1000L * attempts);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new GraphException(503, "TOKEN_INTERRUPTED", "Token request interrupted");
                    }
                    continue;
                }
                throw new GraphException(status, "TOKEN_REQUEST_FAILED", ex.getResponseBodyAsString());
            } catch (GraphException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new GraphException(502, "TOKEN_REQUEST_FAILED", "Unable to obtain a Microsoft Graph token: " + ex.getMessage());
            }
        }
    }
}
