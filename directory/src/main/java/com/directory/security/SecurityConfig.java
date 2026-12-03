package com.directory.security;

import com.directory.service.PairingService;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/** Every endpoint needs the server-to-server key, except the health check used by Docker and the pairing. */
@Configuration
@ConditionalOnWebApplication // not in the one-shot reset-pairing command
public class SecurityConfig {

    /** No user accounts here (only the server key): replaces Spring's generated default password. */
    @Bean
    UserDetailsService noUsers() {
        return new InMemoryUserDetailsManager();
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, PairingService keys) throws Exception {
        http
                .csrf(c -> c.disable()) // no browser, no cookie: nothing to forge
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(b -> b.disable())
                .formLogin(f -> f.disable())
                .addFilterBefore(new ApiKeyFilter(keys), AnonymousAuthenticationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/health").permitAll()
                        // Pairing: no key yet, the one-time code read in the logs stands for it
                        .requestMatchers(HttpMethod.POST, "/api/v1/pair").permitAll()
                        .requestMatchers("/api/v1/**").hasRole(ApiKeyFilter.ROLE)
                        .anyRequest().denyAll());
        return http.build();
    }
}
