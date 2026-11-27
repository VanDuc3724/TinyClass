package com.tinyclass.config;

import com.tinyclass.common.web.ApiErrorWriter;
import com.tinyclass.auth.*;
import com.tinyclass.auth.google.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.authentication.*;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.crypto.password.*;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.session.*;
import org.springframework.security.web.context.*;
import org.springframework.security.web.csrf.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.session.web.http.DefaultCookieSerializer;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Configuration(proxyBeanMethods = false)
public class SecurityConfig {
    private static final Pattern SESSION_ID = Pattern.compile("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ApiErrorWriter errors,
            UserAccountRepository users, SecurityContextRepository contexts,
            CsrfTokenRepository csrfTokens, SessionAuthenticationStrategy sessions, SessionLifetime lifetime,
            ObjectProvider<ClientRegistrationRepository> registrations, GoogleLoginHandlers googleHandlers) throws Exception {
        http.authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf", "/api/v1/auth/setup-status", "/api/v1/auth/providers",
                                "/api/v1/auth/google/authorize", "/api/v1/auth/google/callback", "/api/v1/auth/google/result").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/setup", "/api/v1/auth/register",
                                "/api/v1/auth/invitations/preview", "/api/v1/auth/email-verifications/confirm",
                                "/api/v1/auth/password-reset-requests", "/api/v1/auth/password-resets", "/api/v1/auth/google/start").permitAll()
                        .requestMatchers("/api/v1/auth/me", "/api/v1/auth/logout").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/child-mode/email-code", "/api/v1/auth/child-mode/unlock").hasRole("PARENT")
                        .requestMatchers("/api/v1/notifications", "/api/v1/notifications/**").hasAnyRole("TEACHER","PARENT")
                        .requestMatchers("/api/v1/game-attempts/**").hasAnyRole("TEACHER","PARENT")
                        .requestMatchers("/api/v1/games", "/api/v1/games/**", "/api/v1/game-assignments", "/api/v1/game-assignments/**").hasRole("TEACHER")
                        .requestMatchers("/api/v1/announcements", "/api/v1/announcements/**").hasRole("TEACHER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/email-verifications").authenticated()
                        .requestMatchers("/api/v1/auth/methods", "/api/v1/auth/reauthenticate",
                                "/api/v1/auth/identities/*/unlink", "/api/v1/auth/password-setup-requests", "/api/v1/auth/password-setups").authenticated()
                        .requestMatchers("/api/v1/family/**", "/api/v1/guardian-invitations/accept").hasRole("PARENT")
                        .requestMatchers(HttpMethod.PATCH,"/api/v1/submissions/*").hasRole("PARENT")
                        .requestMatchers(HttpMethod.POST,"/api/v1/submissions/*/submit").hasRole("PARENT")
                        .requestMatchers("/api/v1/submissions", "/api/v1/submissions/**", "/api/v1/assignment-items/*/students/*/reopen").hasRole("TEACHER")
                        .requestMatchers("/api/v1/guardian-invitations/*/revoke", "/api/v1/student-guardians/*/revoke").hasRole("TEACHER")
                        .requestMatchers("/api/v1/classes", "/api/v1/classes/**", "/api/v1/students",
                                "/api/v1/students/**", "/api/v1/enrollments/**").hasRole("TEACHER")
                        .requestMatchers("/api/v1/files", "/api/v1/files/**", "/api/v1/storage-connections", "/api/v1/storage-connections/**").hasRole("TEACHER")
                        .requestMatchers("/api/v1/topics", "/api/v1/topics/**", "/api/v1/lessons", "/api/v1/lessons/**", "/api/v1/courses", "/api/v1/courses/**").hasRole("TEACHER")
                        .requestMatchers("/api/v1/assignments", "/api/v1/assignments/**", "/api/v1/dashboard").hasRole("TEACHER")
                        .requestMatchers("/api/v1/schedule-rules/**", "/api/v1/sessions", "/api/v1/sessions/**").hasRole("TEACHER")
                        .requestMatchers("/api/v1/attendance", "/api/v1/attendance/**").hasRole("TEACHER")
                        .requestMatchers("/api/v1/student-notes", "/api/v1/student-notes/**").hasRole("TEACHER")
                        .requestMatchers("/api/v1/tuition-agreements", "/api/v1/tuition-agreements/**").hasRole("TEACHER")
                        .requestMatchers("/api/v1/billing/**", "/api/v1/invoices", "/api/v1/invoices/**").hasRole("TEACHER")
                        .requestMatchers("/api/v1/payments", "/api/v1/payments/**").hasRole("TEACHER")
                        .anyRequest().denyAll())
                .securityContext(context -> context.securityContextRepository(contexts))
                .sessionManagement(session -> session.sessionAuthenticationStrategy(sessions))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens))
                .requestCache(AbstractHttpConfigurer::disable)
                .addFilterBefore(new SessionAccountFilter(users, errors, lifetime), AuthorizationFilter.class)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> errors.write(
                                request, response, HttpStatus.UNAUTHORIZED,
                                "UNAUTHENTICATED", "Vui lòng đăng nhập để tiếp tục."))
                        .accessDeniedHandler((request, response, exception) -> errors.write(
                                request, response, HttpStatus.FORBIDDEN,
                                "ACCESS_DENIED", "Bạn không có quyền thực hiện thao tác này.")));
        var clients = registrations.getIfAvailable();
        if (clients != null && clients.findByRegistrationId("google-login") != null) {
            var requests = new GoogleFlowRequests(clients);
            var oidc = new OidcUserService();
            oidc.setRetrieveUserInfo(request -> false);
            http.oauth2Login(oauth -> oauth.clientRegistrationRepository(clients)
                    .authorizedClientRepository(new DiscardingLoginClients())
                    .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(requests).authorizationRequestRepository(requests))
                    .redirectionEndpoint(endpoint -> endpoint.baseUri("/api/v1/auth/google/callback"))
                    .userInfoEndpoint(info -> info.oidcUserService(oidc))
                    .successHandler(googleHandlers).failureHandler(googleHandlers));
        }
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        var algorithm = Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256;
        var current = new Pbkdf2PasswordEncoder("", 16, 600000, algorithm);
        var encoder = new DelegatingPasswordEncoder("pbkdf2-sha256-600k", Map.of("pbkdf2-sha256-600k", current));
        encoder.setDefaultPasswordEncoderForMatches(new Pbkdf2PasswordEncoder("", 16, 310000, algorithm));
        return encoder;
    }

    @Bean
    AuthenticationManager authenticationManager(DatabaseUserDetailsService users, PasswordEncoder passwords,
            PasswordHashUpgradeService upgrades) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(passwords);
        provider.setUserDetailsPasswordService(upgrades);
        return new ProviderManager(provider);
    }

    @Bean
    DefaultCookieSerializer cookieSerializer(@Value("${server.servlet.session.cookie.secure:false}") boolean secure) {
        var cookies = new DefaultCookieSerializer() {
            @Override
            public List<String> readCookieValues(HttpServletRequest request) {
                return super.readCookieValues(request).stream().filter(id -> SESSION_ID.matcher(id).matches()).toList();
            }

            @Override
            public void writeCookieValue(CookieValue value) {
                if (value.getCookieMaxAge() < 0) {
                    value.setCookieMaxAge(SessionLifetime.cookieMaxAge(value.getRequest().getSession(false)));
                }
                super.writeCookieValue(value);
            }
        };
        cookies.setCookieName("JSESSIONID");
        cookies.setUseHttpOnlyCookie(true);
        cookies.setUseSecureCookie(secure);
        cookies.setSameSite("Lax");
        return cookies;
    }

    @Bean
    SecurityContextRepository securityContextRepository() { return new HttpSessionSecurityContextRepository(); }

    @Bean
    CsrfTokenRepository csrfTokenRepository() { return new HttpSessionCsrfTokenRepository(); }

    @Bean
    SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository tokens) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(tokens)));
    }
}
