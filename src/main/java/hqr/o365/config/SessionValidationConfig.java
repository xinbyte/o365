package hqr.o365.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class SessionValidationConfig implements WebMvcConfigurer {

    @Autowired
    private SessionUserValidationInterceptor sessionUserValidationInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(sessionUserValidationInterceptor).addPathPatterns("/api/v1/**");
    }
}
