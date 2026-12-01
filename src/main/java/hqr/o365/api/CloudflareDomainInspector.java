package hqr.o365.api;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import hqr.o365.config.SecretCryptoService;
import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.domain.TaMasterCd;

/**
 * Checks whether a tenant domain has an active Cloudflare zone and maintains
 * a bounded, thread-safe positive cache to avoid repeated lookups.
 */
@Component
class CloudflareDomainInspector {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_CLOUDFLARE_CACHE = 512;

    @Autowired(required = false)
    private TaMasterCdRepo masterRepo;

    @Autowired(required = false)
    private SecretCryptoService crypto;

    private final RestTemplate cloudflareRest = cloudflareTemplate();
    private final Map<String, Long> cloudflareCache = new ConcurrentHashMap<String, Long>();
    private final Object cloudflareCacheLock = new Object();

    private static RestTemplate cloudflareTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        return new RestTemplate(factory);
    }

    boolean isActiveZone(String domain) {
        if (masterRepo == null || crypto == null) return false;
        String email = crypto.decrypt(config("CF_AUTH_EMAIL", ""));
        String key = crypto.decrypt(config("CF_AUTH_KEY", ""));
        if (email.isEmpty() || key.isEmpty() || domain == null || domain.isEmpty()) return false;
        String[] parts = domain.split("\\.");
        String zone = parts.length >= 2 ? parts[parts.length - 2] + "." + parts[parts.length - 1] : domain;
        Long cached = cloudflareCache.get(zone);
        long now = System.currentTimeMillis();
        if (cached != null && cached > now) return true;
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.USER_AGENT, config("UA", "Mozilla/5.0"));
            headers.add("X-Auth-Email", email);
            headers.add("X-Auth-Key", key);
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> request = new HttpEntity<String>("", headers);
            String endpoint = "https://api.cloudflare.com/client/v4/zones?name=" + zone;
            ResponseEntity<String> response = cloudflareRest.exchange(endpoint, HttpMethod.GET, request, String.class);
            JsonNode body = response.getBody() == null ? null : JSON.readTree(response.getBody());
            if (body != null && body.path("success").asBoolean(false)) {
                JsonNode result = body.path("result");
                if (result.isArray()) {
                    for (JsonNode item : result) {
                        if ("active".equalsIgnoreCase(item.path("status").asText(""))) {
                            cacheZone(zone, now + 300000L, now);
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Cloudflare is optional; a failed lookup is rendered as not connected.
        }
        return false;
    }

    void cacheZone(String zone, long expiresAt, long now) {
        synchronized (cloudflareCacheLock) {
            if (!cloudflareCache.containsKey(zone) && cloudflareCache.size() >= MAX_CLOUDFLARE_CACHE) {
                cloudflareCache.entrySet().removeIf(e -> e.getValue() <= now);
                if (cloudflareCache.size() >= MAX_CLOUDFLARE_CACHE) {
                    cloudflareCache.clear();
                }
            }
            cloudflareCache.put(zone, expiresAt);
        }
    }

    int cacheSize() {
        return cloudflareCache.size();
    }

    private String config(String key, String fallback) {
        Optional<TaMasterCd> opt = masterRepo.findById(key);
        if (!opt.isPresent() || opt.get().getCd() == null || opt.get().getCd().isEmpty()) return fallback;
        return opt.get().getCd();
    }
}
