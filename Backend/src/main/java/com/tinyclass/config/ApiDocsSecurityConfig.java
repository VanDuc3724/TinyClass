package com.tinyclass.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration(proxyBeanMethods = false)
@Profile("api-docs & !production")
class ApiDocsSecurityConfig {
    private static final String[] PATHS = {"/v3/api-docs", "/v3/api-docs.yaml"};
    private static final RequestMatcher LOOPBACK = new OrRequestMatcher(
            new IpAddressMatcher("127.0.0.0/8"), new IpAddressMatcher("::1"));

    @Bean
    @Order(1)
    SecurityFilterChain apiDocsSecurity(HttpSecurity http) throws Exception {
        return http.securityMatcher(PATHS)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, PATHS)
                        .access((authentication, context) -> new AuthorizationDecision(LOOPBACK.matches(context.getRequest())))
                        .anyRequest().denyAll())
                .requestCache(AbstractHttpConfigurer::disable)
                .build();
    }
}
