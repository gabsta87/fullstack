package com.directory.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/** Authenticates the Venus backend by the shared key in {@code X-Directory-Key} (compared in constant time). */
@Slf4j
public class ApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Directory-Key";
    static final String ROLE = "VENUS";

    private final byte[] expected;

    public ApiKeyFilter(String apiKey) {
        this.expected = apiKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String given = request.getHeader(HEADER);
        if (given != null && MessageDigest.isEqual(expected, given.getBytes(StandardCharsets.UTF_8))) {
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    "venus", null, List.of(new SimpleGrantedAuthority("ROLE_" + ROLE))));
        } else if (given != null) {
            log.warn("SECURITY wrong directory key on {} {}", request.getMethod(), request.getRequestURI());
        }
        chain.doFilter(request, response);
    }
}
