package hqr.o365.config;

import org.apache.tomcat.util.http.CookieProcessor;
import org.apache.tomcat.util.http.Rfc6265CookieProcessor;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring Boot 2.4 does not expose SameSite in server.servlet.session.cookie,
 * so configure Tomcat's cookie processor directly.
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
