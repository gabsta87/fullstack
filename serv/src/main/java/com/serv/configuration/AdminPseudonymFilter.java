package com.serv.configuration;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;

/**
 * Admins write to visitors and advertisers under a pseudonym: until they have chosen one, the admin area is closed
 * to them (403), and only their own account stays open (/account/**, where the pseudonym is set). Same idea as an
 * advertiser's incomplete profile, enforced here and not only by the front.
 */
@Slf4j
class AdminPseudonymFilter extends OncePerRequestFilter {

    /** Their own admin details stay readable (account page). */
    private static final String OWN_DETAILS = "/account/admin/me";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (isAdminArea(path(request)) && missesPseudonym(SecurityContextHolder.getContext().getAuthentication())) {
            log.info("SECURITY admin area refused: no pseudonym yet ({} {})", request.getMethod(), path(request));
            SecurityConfig.writeError(response, HttpServletResponse.SC_FORBIDDEN, "Pseudonym required.");
            return;
        }
        chain.doFilter(request, response);
    }

    static boolean isAdminArea(String path) {
        if (path.equals(OWN_DETAILS)) return false;
        return path.equals("/admin") || path.startsWith("/admin/")
                || path.equals("/account/admin") || path.startsWith("/account/admin/");
    }

    /** Decoded, as the controllers and the authorization rules see it (an encoded "/%61dmin" is "/admin"). */
    private static String path(HttpServletRequest request) {
        return PATHS.getPathWithinApplication(request);
    }

    private static final UrlPathHelper PATHS = new UrlPathHelper();

    private static boolean missesPseudonym(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> VenusJwtAuthenticationConverter.PSEUDONYM_MISSING.equals(a.getAuthority()));
    }
}
