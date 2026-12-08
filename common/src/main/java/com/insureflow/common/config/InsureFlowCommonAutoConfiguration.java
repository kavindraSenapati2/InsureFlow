package com.insureflow.common.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.insureflow.common.security.JwtAuthenticationFilter;
import com.insureflow.common.security.JwtProperties;
import com.insureflow.common.security.JwtService;
import com.insureflow.common.security.RestAccessDeniedHandler;
import com.insureflow.common.security.RestAuthenticationEntryPoint;
import com.insureflow.common.web.CorrelationIdFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;

/**
 * Shared auto-configuration providing JWT validation, correlation ID tracking,
 * and consistent security error handlers across all InsureFlow microservices.
 */
@AutoConfiguration
@EnableConfigurationProperties(JwtProperties.class)
public class InsureFlowCommonAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public JwtService jwtService(JwtProperties properties) {
        return new JwtService(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public CorrelationIdFilter correlationIdFilter() {
        return new CorrelationIdFilter();
    }

    @Bean
    @ConditionalOnMissingBean
    public JwtAuthenticationFilter jwtAuthenticationFilter(JwtService jwtService) {
        return new JwtAuthenticationFilter(jwtService);
    }

    /**
     * Prevents Spring Boot from auto-registering JwtAuthenticationFilter on the servlet chain
     * outside Spring Security's filter chain, avoiding duplicate execution per request.
     */
    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration(
            JwtAuthenticationFilter filter
    ) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    @ConditionalOnMissingBean
    public RestAuthenticationEntryPoint restAuthenticationEntryPoint(ObjectMapper objectMapper) {
        return new RestAuthenticationEntryPoint(objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public RestAccessDeniedHandler restAccessDeniedHandler(ObjectMapper objectMapper) {
        return new RestAccessDeniedHandler(objectMapper);
    }
}
