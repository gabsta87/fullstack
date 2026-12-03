package com.directory.security;

import com.directory.service.PairingService;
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
import java.util.List;

/** Authenticates the Venus backend by its key in {@code X-Directory-Key} (see PairingService). */
@Slf4j
public class ApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Directory-Key";
    static final String ROLE = "VENUS";

    private final PairingService keys;

    public ApiKeyFilter(PairingService keys) {
        this.keys = keys;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String given = request.getHeader(HEADER);
        if (keys.isValidKey(given)) {
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    "venus", null, List.of(new SimpleGrantedAuthority("ROLE_" + ROLE))));
        } else if (given != null) {
            log.warn("SECURITY wrong directory key on {} {}", request.getMethod(), request.getRequestURI());
        }
        chain.doFilter(request, response);
    }
}
