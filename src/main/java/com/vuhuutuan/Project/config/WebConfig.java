package com.vuhuutuan.Project.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final SessionAuthInterceptor sessionAuthInterceptor;
    private final AuditLogInterceptor auditLogInterceptor;

    public WebConfig(SessionAuthInterceptor sessionAuthInterceptor, AuditLogInterceptor auditLogInterceptor) {
        this.sessionAuthInterceptor = sessionAuthInterceptor;
        this.auditLogInterceptor = auditLogInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Nhật ký đăng ký trước để vẫn biết người dùng khi phiên bị hủy lúc đăng xuất.
        registry.addInterceptor(auditLogInterceptor).addPathPatterns("/**").excludePathPatterns("/css/**");
        registry.addInterceptor(sessionAuthInterceptor).addPathPatterns("/**");
    }
}
