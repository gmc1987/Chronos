package com.chronos;

import com.chronos.catering.tenancy.CateringTenantAccess;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class CateringPlatformConfiguration implements WebMvcConfigurer {
    private static final Set<String> SHARED_ENDPOINTS = Set.of(
            "/auth/login", "/auth/refresh", "/auth/revoke", "/auth/account/change-password",
            "/auth/mfa/enroll", "/auth/mfa/verify", "/public/industry/context", "/api/public/industry/context");
    private final JdbcTemplate jdbc;

    CateringPlatformConfiguration(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    void provisionIamBaseline() {
        // IAM tables are available after Hibernate and the shared initial administrator have run.
        // Claiming the version in the same transaction keeps restart and concurrent startup safe.
        if (jdbc.update("""
                INSERT INTO catering_seed_version(version) VALUES ('iam-baseline-v1')
                ON CONFLICT DO NOTHING
                """) == 0) return;
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("catering/iam-baseline.sql"));
            return null;
        });
    }

    @Bean
    ObjectMapper cateringObjectMapper() {
        return new ObjectMapper().findAndRegisterModules();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (!(handler instanceof HandlerMethod method)) return true;
                var actor = SecurityContextHolder.getContext().getAuthentication();
                var route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                // Global IAM administration belongs to the platform operator. Members enter through scoped APIs.
                if (CateringTenantAccess.isOperator(actor) || SHARED_ENDPOINTS.contains(String.valueOf(route))
                        || method.getBeanType().getPackageName().startsWith("com.chronos.catering.")) return true;
                throw new AccessDeniedException("请通过餐饮供应链工作台访问业务");
            }
        });
    }
}
