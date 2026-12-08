package com.serv.configuration;

import com.serv.services.CityAlertService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.UUID;

/**
 * After an advertiser changed something on their own profile ({@code /account/worker/**}, any method but GET,
 * success only, so after the commit), checks whether the profile just arrived in a zone visitors are watching
 * (city alerts). A failure here never affects the advertiser's request.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CityArrivalInterceptor implements HandlerInterceptor {

    private final CityAlertService cityAlertService;

    @Override
    public void afterCompletion(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                @NonNull Object handler, Exception ex) {
        if ("GET".equalsIgnoreCase(request.getMethod()) || ex != null) return;
        if (response.getStatus() < 200 || response.getStatus() >= 300) return;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt && jwt.getClaimAsString("userId") != null) {
            try {
                cityAlertService.checkArrival(UUID.fromString(jwt.getClaimAsString("userId")));
            } catch (RuntimeException e) {
                log.error("City alert check failed for worker {}", jwt.getClaimAsString("userId"), e);
            }
        }
    }
}
