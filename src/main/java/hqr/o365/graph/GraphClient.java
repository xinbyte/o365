package hqr.o365.graph;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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
 * Minimal, retry-aware Microsoft Graph client.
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

    @Value("${UA:O365Admin/2.1.0}")
    private String userAgent;

    public JsonNode get(TaOfficeInfo tenant, String path, Map<String, String> query, boolean consistency) {
        return getUrl(tenant, buildUrl(path, query), consistency);
    }

    public JsonNode getUrl(TaOfficeInfo tenant, String absoluteUrl, boolean consistency) {
        validateGraphUrl(absoluteUrl);
        return exchange(tenant, absoluteUrl, HttpMethod.GET, null, consistency, true);
    }

    public static final class PageResult {
        private final List<JsonNode> items;
        private final boolean truncated;

        public PageResult(List<JsonNode> items, boolean truncated) {
            this.items = items;
            this.truncated = truncated;
        }

        public List<JsonNode> getItems() {
            return items;
        }

        public boolean isTruncated() {
            return truncated;
        }
    }

    public PageResult getAllPagesResult(TaOfficeInfo tenant, String path, Map<String, String> query,
                                        boolean consistency, int maxPages) {
        List<JsonNode> items = new ArrayList<JsonNode>();
        String nextUrl = buildUrl(path, query);
        int page = 0;
        int limit = Math.max(1, maxPages);
        while (nextUrl != null && !nextUrl.isEmpty() && page < limit) {
            JsonNode root = getUrl(tenant, nextUrl, consistency);
            JsonNode values = root.path("value");
            if (values.isArray()) {
                for (JsonNode item : values) {
                    items.add(item);
                }
            }
            nextUrl = root.path("@odata.nextLink").asText(null);
            page++;
        }
        boolean truncated = nextUrl != null && !nextUrl.isEmpty();
        return new PageResult(items, truncated);
    }

    public List<JsonNode> getAllPages(TaOfficeInfo tenant, String path, Map<String, String> query,
                                      boolean consistency, int maxPages) {
        return getAllPagesResult(tenant, path, query, consistency, maxPages).getItems();
    }

    public String getText(TaOfficeInfo tenant, String path, Map<String, String> query) {
        String url = buildUrl(path, query);
        URI uri = URI.create(url);
        int attempts = 0;
        boolean refreshed = false;
        while (true) {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + token(tenant));
            headers.set(HttpHeaders.USER_AGENT, userAgent);
            headers.set(HttpHeaders.ACCEPT, "text/csv,application/json");
            HttpEntity<String> request = new HttpEntity<String>(headers);
            try {
                ResponseEntity<byte[]> response = restTemplate.exchange(uri, HttpMethod.GET, request, byte[].class);
                return response.getBody() == null ? "" : new String(response.getBody(), StandardCharsets.UTF_8);
            } catch (HttpStatusCodeException ex) {
                int status = ex.getRawStatusCode();
                if (status == 401 && !refreshed) {
                    refreshed = true;
                    tokenService.invalidate(tenant);
                    continue;
                }
                if ((status == 429 || status == 503 || status == 504) && attempts < 2) {
                    attempts++;
                    sleep(retryAfter(ex, attempts));
                    continue;
                }
                throw new GraphException(status, "GRAPH_REQUEST_FAILED", ex.getResponseBodyAsString());
            } catch (GraphException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new GraphException(502, "GRAPH_REQUEST_FAILED", "Microsoft Graph report request failed: " + ex.getMessage());
            }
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

    private void validateGraphUrl(String absoluteUrl) {
        if (absoluteUrl == null || absoluteUrl.isEmpty()) {
            throw new GraphException(400, "INVALID_GRAPH_URL", "Empty Microsoft Graph URL");
        }
        String base = graphBaseUrl == null ? "https://graph.microsoft.com/v1.0" : graphBaseUrl;
        if (!absoluteUrl.startsWith(base) && !absoluteUrl.startsWith("https://graph.microsoft.com/")) {
            throw new GraphException(400, "INVALID_GRAPH_URL", "Untrusted Microsoft Graph URL");
        }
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
        URI uri = URI.create(url);
        int attempts = 0;
        boolean refreshed = false;
        while (true) {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + token(tenant));
            headers.set(HttpHeaders.USER_AGENT, userAgent);
            if (consistency) headers.add("ConsistencyLevel", "eventual");
            if (body != null) headers.setContentType(MediaType.APPLICATION_JSON);

            HttpEntity<Object> request = new HttpEntity<Object>(body, headers);
            try {
                ResponseEntity<String> response = restTemplate.exchange(uri, method, request, String.class);
                if (!expectBody || response.getBody() == null || response.getBody().isEmpty()) {
                    return objectMapper.createObjectNode();
                }
                return objectMapper.readTree(response.getBody());
            } catch (HttpStatusCodeException ex) {
                int status = ex.getRawStatusCode();
                if (status == 401 && !refreshed) {
                    refreshed = true;
                    tokenService.invalidate(tenant);
                    continue;
                }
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
            throw new GraphException(503, "REQUEST_INTERRUPTED", "Graph request interrupted");
        }
    }

    private final GraphTokenService tokenService;

    public GraphClient(GraphTokenService tokenService) {
        this.tokenService = tokenService;
    }
}
