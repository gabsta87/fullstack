package com.serv.configuration;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.serv.common.AdminRight;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationManagerResolver;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.util.List;

/**
 * The security chain: stateless JWT sessions, the rule per URL and per role or admin right (the single place where
 * admin rights are checked by URL), CORS, and the password encoder (bcrypt). Every new endpoint goes in
 * AuthorizationMatrixTest.
 */
@Configuration
@RequiredArgsConstructor
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String ADMIN = "ADMIN";
    private static final String SUPER_ADMIN = "SUPER_ADMIN";

    private static String right(AdminRight right) {
        return right.authority();
    }

    private final VenusJwtAuthenticationConverter jwtAuthenticationConverter;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder) throws Exception {
        http
                .cors(Customizer.withDefaults())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                // Stateless bearer-token API: no cookie-based authentication, so CSRF does not apply.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .contentTypeOptions(Customizer.withDefaults())
                        .frameOptions(frame -> frame.deny()))

                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationManagerResolver(authenticationManagerResolver(jwtDecoder))
                        .bearerTokenResolver(bearerTokenResolver())
                        .authenticationEntryPoint((request, response, e) ->
                                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired token."))
                        .accessDeniedHandler((request, response, e) ->
                                writeError(response, HttpServletResponse.SC_FORBIDDEN, "Access denied."))
                )

                // An admin without a pseudonym reaches only their own account (where they choose one)
                .addFilterAfter(new AdminPseudonymFilter(), BearerTokenAuthenticationFilter.class)

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/error").permitAll()

                        // Payments are not part of the free version of the site.
                        .requestMatchers("/payment/**").denyAll()

                        // Public endpoints
                        .requestMatchers("/auth/session-check").authenticated()
                        .requestMatchers("/auth/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/common/**", "/workers/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/media/**").permitAll()

                        // Admin area. Reading the dashboard: every admin. Each change needs a right (AdminRight,
                        // super admins hold them all); acting on accounts is refined by the controller (target's kind).
                        .requestMatchers(HttpMethod.GET, "/admin/stream", "/admin/logs", "/admin/settings",
                                "/admin/regions-flat", "/admin/admins", "/admin/legal",
                                "/admin/legal/*/*").hasAnyRole(ADMIN, SUPER_ADMIN)
                        .requestMatchers(HttpMethod.PUT, "/admin/settings").hasAuthority(right(AdminRight.SITE))
                        // Mail server, SMS provider: reading included (hosts and account names)
                        .requestMatchers("/admin/config/**").hasAuthority(right(AdminRight.SITE))
                        .requestMatchers(HttpMethod.POST, "/admin/service", "/admin/region").hasAuthority(right(AdminRight.SITE))
                        .requestMatchers(HttpMethod.DELETE, "/admin/services/**", "/admin/regions/**").hasAuthority(right(AdminRight.SITE))
                        .requestMatchers(HttpMethod.POST, "/admin/legal").hasAuthority(right(AdminRight.LEGAL))
                        .requestMatchers(HttpMethod.POST, "/admin/invite").hasAuthority(right(AdminRight.STAFF))
                        .requestMatchers(HttpMethod.PUT, "/admin/admins/*/rights").hasAuthority(right(AdminRight.STAFF))
                        .requestMatchers(HttpMethod.POST, "/admin/profiles/*/status")
                                .hasAnyAuthority(right(AdminRight.MODERATION), right(AdminRight.STAFF))
                        .requestMatchers(HttpMethod.DELETE, "/admin/users/*")
                                .hasAnyAuthority(right(AdminRight.MODERATION), right(AdminRight.STAFF))
                        .requestMatchers("/admin/**").hasAuthority(right(AdminRight.MODERATION))
                        .requestMatchers("/account/admin/**").hasAnyRole(ADMIN, SUPER_ADMIN)
                        .requestMatchers("/account/worker/**").hasRole("WORKER")
                        .requestMatchers("/account/client/**").hasRole("CLIENT")
                        // Support messages: visitors and advertisers write, admins answer from /admin/support
                        .requestMatchers("/account/support/**").hasAnyRole("CLIENT", "WORKER")
                        .requestMatchers("/account/**").authenticated()

                        // Anything not listed above is closed.
                        .anyRequest().denyAll()
                )

                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, e) ->
                                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Authentication required."))
                        .accessDeniedHandler((request, response, e) ->
                                writeError(response, HttpServletResponse.SC_FORBIDDEN, "Access denied."))
                );

        return http.build();
    }

    /**
     * Public pages (browsing profiles, login, registration...) must keep working for a visitor whose
     * browser still holds an expired, revoked or foreign token (e.g. issued before a key change):
     * on those routes an invalid token is ignored and the request continues as anonymous.
     * Everywhere else an invalid token is rejected with 401.
     */
    AuthenticationManagerResolver<HttpServletRequest> authenticationManagerResolver(JwtDecoder jwtDecoder) {
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(jwtDecoder);
        provider.setJwtAuthenticationConverter(jwtAuthenticationConverter);
        AuthenticationManager strict = new ProviderManager(provider);
        AuthenticationManager lenient = authentication -> {
            try {
                return strict.authenticate(authentication);
            } catch (AuthenticationException e) {
                return new AnonymousAuthenticationToken("public-route", "anonymousUser",
                        AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
            }
        };
        return request -> isPublicRequest(request) ? lenient : strict;
    }

    /** Routes open to anonymous visitors (keep in sync with authorizeHttpRequests above). */
    static boolean isPublicRequest(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String method = request.getMethod();
        if (HttpMethod.OPTIONS.matches(method) || path.equals("/error")) return true;
        if (path.startsWith("/auth/")) return !path.equals("/auth/session-check");
        return HttpMethod.GET.matches(method)
                && (path.startsWith("/common/") || path.equals("/workers") || path.startsWith("/workers/")
                    || path.startsWith("/media/"));
    }

    /**
     * Reads the token from the Authorization header. The {@code ?token=} query parameter is only
     * accepted for Server-Sent Events streams, because EventSource cannot send headers; everywhere
     * else it would leak tokens into logs and browser history.
     */
    @Bean
    public BearerTokenResolver bearerTokenResolver() {
        return (HttpServletRequest request) -> {
            String header = request.getHeader("Authorization");
            if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
                String token = header.substring(7).trim();
                return token.isEmpty() ? null : token;
            }
            if (isStreamRequest(request)) {
                String token = request.getParameter("token");
                return (token == null || token.isBlank()) ? null : token;
            }
            return null;
        };
    }

    private static boolean isStreamRequest(HttpServletRequest request) {
        if (!HttpMethod.GET.matches(request.getMethod())) return false;
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.equals("/account/stream") || path.equals("/admin/stream");
    }

    static void writeError(HttpServletResponse response, int status, String message) throws IOException {
        if (response.isCommitted()) return;
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\": \"" + message + "\"}");
        response.getWriter().flush();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        configuration.setAllowedOrigins(List.of(
                "http://localhost:4200",
                "http://nas:8888",
                "http://venustest.synology.me",
                "https://venustest.synology.me"
        ));
        configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of(com.serv.controllers.AccountController.NEW_TOKEN_HEADER));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
