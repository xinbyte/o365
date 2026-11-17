package hqr.o365.service;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * Builds a RestTemplate on the JDK HTTP client. Using the JDK client avoids the
 * retired Apache HttpClient 4 API and keeps proxy handling in one place.
 */
final class RestTemplateFactory {

    private RestTemplateFactory() {
    }

    static RestTemplate create(String proxy) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20));
        if (proxy != null && !proxy.trim().isEmpty()) {
            String[] parts = proxy.trim().split(":");
            if (parts.length >= 2) {
                try {
                    builder.proxy(ProxySelector.of(new InetSocketAddress(parts[0], Integer.parseInt(parts[1]))));
                } catch (RuntimeException ignored) {
                    // Fall back to a direct connection when the stored proxy is invalid.
                }
            }
        }
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(builder.build());
        requestFactory.setReadTimeout(Duration.ofSeconds(60));
        return new RestTemplate(requestFactory);
    }
}
