package hqr.o365.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Autowired
    private ApiAuthenticationEntryPoint apiAuthenticationEntryPoint;

    @Autowired
    private ApiAccessDeniedHandler apiAccessDeniedHandler;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Origin/Referer validation in SameOriginFilter covers unsafe
                // API requests; CSRF tokens are not used by the JSON client.
                .csrf(AbstractHttpConfigurer::disable)
                .headers(headers -> headers
                        .frameOptions(frame -> frame.sameOrigin())
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
                                        + "img-src 'self' data:; font-src 'self' data:; connect-src 'self'; "
                                        + "object-src 'none'; base-uri 'self'; frame-ancestors 'self'"))
                        .addHeaderWriter(new StaticHeadersWriter("Referrer-Policy", "strict-origin-when-cross-origin")))
                .sessionManagement(session -> session.sessionFixation(fixation -> fixation.changeSessionId()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        // Bundled React UI and public bootstrap/redeem endpoints.
                        .requestMatchers("/", "/app", "/app/**", "/favicon.ico", "/robots.txt", "/error", "/callback").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/setup").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/setup", "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/invitations/register/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/invitations/register").permitAll()
                        // Platform administration.
                        .requestMatchers("/api/v1/platform/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/settings").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/settings").hasRole("ADMIN")
                        .requestMatchers("/api/v1/settings/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/tenants/*/secret/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/tenants/*/users").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/tenants/import/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/tenants", "/api/v1/tenants/*").hasAnyRole("ADMIN", "OPERATOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/tenants/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/tenants/*/applications", "/api/v1/tenants/*/applications/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/tenants/*/applications", "/api/v1/tenants/*/applications/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/tenants/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/tenants/*/domains/*").hasRole("ADMIN")
                        // Authenticated session endpoints.
                        .requestMatchers("/api/v1/auth/**").authenticated()
                        // Reads are available to all authenticated roles.
                        .requestMatchers(HttpMethod.GET, "/api/v1/**").authenticated()
                        // Existing writes remain ADMIN/OPERATOR.
                        .requestMatchers("/api/v1/**").hasAnyRole("ADMIN", "OPERATOR")
                        // No legacy pages or unknown routes.
                        .anyRequest().denyAll())
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(apiAuthenticationEntryPoint)
                        .accessDeniedHandler(apiAccessDeniedHandler));
        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
