package hqr.o365.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

@Configuration
@EnableWebSecurity
public class SecurityConfig extends WebSecurityConfigurerAdapter {

    @Autowired
    private AuthenticationProvider provider;

    @Autowired
    private ApiAuthenticationEntryPoint apiAuthenticationEntryPoint;

    @Autowired
    private ApiAccessDeniedHandler apiAccessDeniedHandler;

    @Override
    protected void configure(HttpSecurity http) throws Exception {
        http
                // Origin/Referer validation in SameOriginFilter covers unsafe
                // API requests; CSRF tokens are not used by the JSON client.
                .csrf().disable()
                .headers()
                    .frameOptions().sameOrigin()
                    .contentSecurityPolicy("default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'self'")
                    .and()
                    .addHeaderWriter(new StaticHeadersWriter("Referrer-Policy", "strict-origin-when-cross-origin"))
                    .and()
                .sessionManagement()
                    .sessionFixation().changeSessionId()
                    .and()
                .formLogin().disable()
                .httpBasic().disable()
                .logout().disable()
                .authorizeRequests()
                    // Bundled React UI and public bootstrap/redeem endpoints.
                    .antMatchers("/", "/app", "/app/**", "/favicon.ico", "/robots.txt", "/error", "/callback").permitAll()
                    .antMatchers(HttpMethod.GET, "/api/v1/auth/setup").permitAll()
                    .antMatchers(HttpMethod.POST, "/api/v1/auth/setup", "/api/v1/auth/login").permitAll()
                    .antMatchers(HttpMethod.GET, "/api/v1/invitations/register/**").permitAll()
                    .antMatchers(HttpMethod.POST, "/api/v1/invitations/register").permitAll()
                    // Platform administration.
                    .antMatchers("/api/v1/platform/**").hasRole("ADMIN")
                    .antMatchers(HttpMethod.GET, "/api/v1/settings").authenticated()
                    .antMatchers(HttpMethod.PATCH, "/api/v1/settings").hasRole("ADMIN")
                    .antMatchers("/api/v1/settings/**").hasRole("ADMIN")
                    .antMatchers(HttpMethod.POST, "/api/v1/tenants/*/secret/**").hasRole("ADMIN")
                    .antMatchers(HttpMethod.POST, "/api/v1/tenants", "/api/v1/tenants/*").hasAnyRole("ADMIN", "OPERATOR")
                    .antMatchers(HttpMethod.PATCH, "/api/v1/tenants/*").hasRole("ADMIN")
                    .antMatchers(HttpMethod.POST, "/api/v1/tenants/*/applications", "/api/v1/tenants/*/applications/**").hasRole("ADMIN")
                    .antMatchers(HttpMethod.DELETE, "/api/v1/tenants/*/applications", "/api/v1/tenants/*/applications/**").hasRole("ADMIN")
                    .antMatchers(HttpMethod.DELETE, "/api/v1/tenants/*").hasRole("ADMIN")
                    .antMatchers(HttpMethod.DELETE, "/api/v1/tenants/*/domains/*").hasRole("ADMIN")
                    // Authenticated session endpoints.
                    .antMatchers("/api/v1/auth/**").authenticated()
                    // Reads are available to all authenticated roles.
                    .antMatchers(HttpMethod.GET, "/api/v1/**").authenticated()
                    // Existing writes remain ADMIN/OPERATOR.
                    .antMatchers("/api/v1/**").hasAnyRole("ADMIN", "OPERATOR")
                    // No legacy pages or unknown routes.
                    .anyRequest().denyAll()
                    .and()
                .exceptionHandling()
                    .authenticationEntryPoint(apiAuthenticationEntryPoint)
                    .accessDeniedHandler(apiAccessDeniedHandler);
    }

    @Bean
    @Override
    public AuthenticationManager authenticationManagerBean() throws Exception {
        return super.authenticationManagerBean();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Override
    public void configure(AuthenticationManagerBuilder auth) throws Exception {
        auth.authenticationProvider(provider);
    }
}
