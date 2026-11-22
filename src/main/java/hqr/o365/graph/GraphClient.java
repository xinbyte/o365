package hqr.o365.graph;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import hqr.o365.domain.TaOfficeInfo;

/**
 * Minimal, retry-aware Microsoft Graph client. Every request is scoped to an
 * explicit tenant; there is no shared "selected tenant" state.
 */
@Service
public class GraphClient {

    private final RestTemplate restTemplate = createRestTemplate();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static RestTemplate createRestTemplate() {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(90));
        return new RestTemplate(factory);
    }

    @Value("${graph.base-url:https://graph.microsoft.com/v1.0}")
    private String graphBaseUrl;

    @Value("${UA:Mozilla/5.0}")
    private String userAgent;

    public JsonNode get(TaOfficeInfo tenant, String path, Map<String, String> query, boolean consistency) {
        return getUrl(tenant, buildUrl(path, query), consistency);
    }

    public JsonNode getUrl(TaOfficeInfo tenant, String absoluteUrl, boolean consistency) {
        return exchange(tenant, absoluteUrl, HttpMethod.GET, null, consistency, true);
    }

    public String getText(TaOfficeInfo tenant, String path, Map<String, String> query) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + token(tenant));
        headers.set(HttpHeaders.USER_AGENT, userAgent);
        headers.set(HttpHeaders.ACCEPT, "text/csv,application/json");
        HttpEntity<String> request = new HttpEntity<String>(headers);
        try {
            ResponseEntity<byte[]> response = restTemplate.exchange(
                    URI.create(buildUrl(path, query)), HttpMethod.GET, request, byte[].class);
            return response.getBody() == null ? "" : new String(response.getBody(), StandardCharsets.UTF_8);
        } catch (HttpStatusCodeException ex) {
            throw new GraphException(ex.getRawStatusCode(), "GRAPH_REQUEST_FAILED", ex.getResponseBodyAsString());
        } catch (GraphException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new GraphException(502, "GRAPH_REQUEST_FAILED", "Microsoft Graph report request failed: " + ex.getMessage());
        }
    }

    public JsonNode post(TaOfficeInfo tenant, String path, Object body) {
        return exchange(tenant, buildUrl(path, null), HttpMethod.POST, body, false, true);
    }

    public JsonNode patch(TaOfficeInfo tenant, String path, Object body) {
        return exchange(tenant, buildUrl(path, null), HttpMethod.PATCH, body, false, true);
    }

    public void delete(TaOfficeInfo tenant, String path) {
        exchange(tenant, buildUrl(path, null), HttpMethod.DELETE, null, false, false);
    }

    private String buildUrl(String path, Map<String, String> query) {
        String safePath = GraphInputValidator.validateGraphPath(path);
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(graphBaseUrl + safePath);
        if (query != null) {
            for (Map.Entry<String, String> entry : query.entrySet()) {
                if (entry.getValue() != null) builder.queryParam(entry.getKey(), entry.getValue());
            }
        }
        return builder.build().encode().toUriString();
    }

    private JsonNode exchange(TaOfficeInfo tenant, String url, HttpMethod method, Object body,
                              boolean consistency, boolean expectBody) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + token(tenant));
        headers.set(HttpHeaders.USER_AGENT, userAgent);
        if (consistency) headers.add("ConsistencyLevel", "eventual");
        if (body != null) headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<Object> request = new HttpEntity<Object>(body, headers);
        URI uri = URI.create(url);
        int attempts = 0;
        while (true) {
            try {
                ResponseEntity<String> response = restTemplate.exchange(uri, method, request, String.class);
                if (!expectBody || response.getBody() == null || response.getBody().isEmpty()) {
                    return objectMapper.createObjectNode();
                }
                return objectMapper.readTree(response.getBody());
            } catch (HttpStatusCodeException ex) {
                int status = ex.getRawStatusCode();
                if ((status == 429 || status == 503 || status == 504) && attempts < 2) {
                    attempts++;
                    sleep(retryAfter(ex, attempts));
                    continue;
                }
                throw new GraphException(status, "GRAPH_REQUEST_FAILED", ex.getResponseBodyAsString());
            } catch (GraphException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new GraphException(502, "GRAPH_REQUEST_FAILED", "Microsoft Graph request failed: " + ex.getMessage());
            }
        }
    }

    private String token(TaOfficeInfo tenant) {
        return tokenService.getToken(tenant);
    }

    private long retryAfter(HttpStatusCodeException ex, int attempt) {
        String header = ex.getResponseHeaders() == null ? null : ex.getResponseHeaders().getFirst("Retry-After");
        if (header != null) {
            try {
                return Math.min(10_000L, Long.parseLong(header) * 1000L);
            } catch (NumberFormatException ignored) {
                // fall through to exponential backoff
            }
        }
        return Math.min(8_000L, 1000L * (1L << attempt));
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private final GraphTokenService tokenService;

    public GraphClient(GraphTokenService tokenService) {
        this.tokenService = tokenService;
    }
}
