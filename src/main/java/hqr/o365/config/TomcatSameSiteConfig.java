package hqr.o365.config;

import org.apache.tomcat.util.http.CookieProcessor;
import org.apache.tomcat.util.http.Rfc6265CookieProcessor;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Set SameSite explicitly on Tomcat's cookie processor so session cookies
 * are not sent on cross-site browser requests.
 */
@Configuration
public class TomcatSameSiteConfig {

    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> sameSiteCookieCustomizer() {
        return factory -> factory.addContextCustomizers(context -> {
            CookieProcessor processor = context.getCookieProcessor();
            if (!(processor instanceof Rfc6265CookieProcessor)) {
                processor = new Rfc6265CookieProcessor();
                context.setCookieProcessor(processor);
            }
            ((Rfc6265CookieProcessor) processor).setSameSiteCookies("lax");
        });
    }
}
