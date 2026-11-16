package hqr.o365.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.http.HttpMethod;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
@EnableWebSecurity
public class SecurityConfig extends WebSecurityConfigurerAdapter {
    @Autowired
    private AuthenticationProvider provider;  //注入我们自己的AuthenticationProvider

    @Autowired
    private ApiAuthenticationEntryPoint apiAuthenticationEntryPoint;

    @Autowired
    private ApiAccessDeniedHandler apiAccessDeniedHandler;

	@Override
	protected void configure(HttpSecurity http) throws Exception {
		http
				// 关闭csrf防护
				.csrf().disable().headers().frameOptions().disable().and();
		http
				// 登录处理
				.formLogin() // 表单方式，或httpBasic
				.loginPage("/loginPage").loginProcessingUrl("/login").defaultSuccessUrl("/home", true) // 成功登陆后跳转页面
				.failureUrl("/error/401.html").permitAll().and();
		http.authorizeRequests() // 授权配置
				// 无需权限访问
				.antMatchers("/h2/**","/*.png","/*.js", "/*.svg", "/jquery-easyui-1.9.14/**", "/", "/index.html", "/loginPage","/reg","/reg.html",
						"/chkUserId","/callback","/refer","/refer.html","/createUserByInviteCd", "/*.jpg",
						"/app", "/app/**", "/api/v1/auth/login").permitAll()
				// 平台级权限
				.antMatchers("/api/v1/platform/**").hasRole("ADMIN")
				.antMatchers(HttpMethod.GET, "/api/v1/settings").authenticated()
				.antMatchers(HttpMethod.PATCH, "/api/v1/settings").hasRole("ADMIN")
				.antMatchers("/api/v1/settings/**").hasRole("ADMIN")
				.antMatchers(HttpMethod.POST, "/api/v1/tenants/*/secret/**").hasRole("ADMIN")
				.antMatchers(HttpMethod.POST, "/api/v1/tenants/*/applications", "/api/v1/tenants/*/applications/**").hasRole("ADMIN")
				.antMatchers(HttpMethod.DELETE, "/api/v1/tenants/*/applications", "/api/v1/tenants/*/applications/**").hasRole("ADMIN")
				.antMatchers(HttpMethod.DELETE, "/api/v1/tenants/*").hasRole("ADMIN")
				.antMatchers(HttpMethod.DELETE, "/api/v1/tenants/*/domains/*").hasRole("ADMIN")
				// 登录/会话端点，任何已登录角色可用
				.antMatchers("/api/v1/auth/**").authenticated()
				// 读取接口：三种角色都可读
				.antMatchers(HttpMethod.GET, "/api/v1/**").authenticated()
				// 写接口：管理员或操作员
				.antMatchers("/api/v1/**").hasAnyRole("ADMIN","OPERATOR")
				// 其他接口需要登录后才能访问
				.anyRequest().authenticated().and();
		http.exceptionHandling().authenticationEntryPoint(apiAuthenticationEntryPoint).accessDeniedHandler(apiAccessDeniedHandler);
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
        auth
                //用户认证处理
                .authenticationProvider(provider);
    }
	
}