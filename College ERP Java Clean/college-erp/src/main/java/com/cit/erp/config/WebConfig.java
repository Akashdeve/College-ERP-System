package com.cit.erp.config;

import com.cit.erp.core.ErpCore;
import com.cit.erp.web.AuthInterceptor;
import com.cit.erp.web.PortalTriggerInterceptor;
import com.cit.erp.web.SecurityHeadersInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final ErpCore core;

    public WebConfig(ErpCore core) {
        this.core = core;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SecurityHeadersInterceptor()).addPathPatterns("/**");
        registry.addInterceptor(new AuthInterceptor()).addPathPatterns("/api/**");
        registry.addInterceptor(new PortalTriggerInterceptor(core)).addPathPatterns("/api/**");
    }
}
