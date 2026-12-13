package com.serv.configuration;

import com.serv.common.UserRole;
import com.serv.database.entities.Admin;
import com.serv.database.entities.VenusUser;
import com.serv.database.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.jspecify.annotations.NonNull;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Turns a cryptographically valid JWT into an authenticated principal, but only after checking
 * the current state of the account in the database:
 * <ul>
 *   <li>the account still exists,</li>
 *   <li>it is not banned,</li>
 *   <li>the token has not been revoked (token version matches).</li>
 * </ul>
 * Roles and admin rights are never trusted from the token: they come from the stored account, so a change of
 * rights applies to the next request.
 */
@lombok.extern.slf4j.Slf4j
@Component
@RequiredArgsConstructor
public class VenusJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    /** Given to an admin without a pseudonym: the admin area stays closed to them (AdminPseudonymFilter). */
    public static final String PSEUDONYM_MISSING = "ADMIN_PSEUDONYM_MISSING";

    private final UserRepository userRepository;

    @Override
    public AbstractAuthenticationToken convert(@NonNull Jwt jwt) {
        VenusUser user = findUser(jwt)
                .orElseThrow(() -> new InvalidBearerTokenException("Unknown account."));

        if (user.isBanned()) {
            log.info("SECURITY token of banned account {} refused", user.getId());
            throw new InvalidBearerTokenException("Account banned.");
        }

        if (user instanceof com.serv.database.entities.Worker w && w.isClosed()) {
            log.info("SECURITY token of closed account {} refused", user.getId());
            throw new InvalidBearerTokenException("Account closed.");
        }

        if (user.isAdmin() && user.isLocked()) {
            log.info("SECURITY token of locked admin {} refused", user.getId());
            throw new InvalidBearerTokenException("Account locked.");
        }

        if (tokenVersionOf(jwt) != user.getTokenVersion()) {
            log.info("SECURITY revoked token of account {} refused", user.getId());
            throw new InvalidBearerTokenException("Token revoked.");
        }

        return new JwtAuthenticationToken(jwt, authoritiesOf(user), user.getEmail().getValue());
    }

    private Optional<VenusUser> findUser(Jwt jwt) {
        String userId = jwt.getClaimAsString(JwtProvider.CLAIM_USER_ID);
        if (userId == null) {
            return Optional.empty();
        }
        try {
            Optional<VenusUser> user = userRepository.findById(UUID.fromString(userId));
            // The subject must still match: an email change invalidates older tokens.
            return user.filter(u -> u.getEmail() != null && u.getEmail().getValue().equals(jwt.getSubject()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static int tokenVersionOf(Jwt jwt) {
        Object claim = jwt.getClaims().get(JwtProvider.CLAIM_TOKEN_VERSION);
        if (claim instanceof Number n) {
            return n.intValue();
        }
        return claim == null ? 0 : -1;
    }

    /** Role (a super admin is also an admin) and, for admins, their rights as RIGHT_* authorities. */
    static List<GrantedAuthority> authoritiesOf(VenusUser user) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        UserRole role = user.getRole();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        if (role == UserRole.SUPER_ADMIN) {
            authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
        }
        if (user instanceof Admin admin) {
            admin.effectiveRights().forEach(right -> authorities.add(new SimpleGrantedAuthority(right.authority())));
            if (!admin.hasPseudonym()) {
                authorities.add(new SimpleGrantedAuthority(PSEUDONYM_MISSING));
            }
        }
        return authorities;
    }
}
