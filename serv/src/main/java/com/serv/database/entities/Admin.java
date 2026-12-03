package com.serv.database.entities;

import com.serv.common.AdminRight;
import com.serv.common.TableNames;
import com.serv.common.UserRole;
import com.serv.database.converters.AdminRightsConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Table;
import jakarta.persistence.Entity;
import lombok.NoArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** An admin of the site. What they may do depends on their rights (see AdminRight). */
@NoArgsConstructor
@DiscriminatorValue("ADMIN")
@Entity
@Table(name = TableNames.ADMINS)
public class Admin extends VenusUser{

    public Admin(String username, Email email, String password) {
        super(email ,password, username);
    }

    /** Explicit rights; NULL for admins created before the rights existed (they get the defaults). */
    @Column(name = "rights", length = 64)
    @Convert(converter = AdminRightsConverter.class)
    private Set<AdminRight> rights;

    /**
     * True from the invitation until the first password is set: only then does setting a password lift the lock.
     * A lock put by a staff manager is lifted by a staff manager only.
     */
    @Column(name = "pending_activation")
    private Boolean pendingActivation;

    public boolean isPendingActivation() {
        return Boolean.TRUE.equals(pendingActivation);
    }

    public void setPendingActivation(boolean pendingActivation) {
        this.pendingActivation = pendingActivation;
    }

    public boolean isAdmin(){
        return true;
    }

    /**
     * Admins sign their messages to visitors and advertisers with a pseudonym, never with their address:
     * not empty and not an email address. Invited admins start with their address as name, so they choose one first.
     */
    public static boolean isPseudonym(String name) {
        return name != null && !name.isBlank() && name.indexOf('@') < 0;
    }

    /** Without a pseudonym an admin reaches only their own account, where they choose one (AdminPseudonymFilter). */
    public boolean hasPseudonym() {
        return isPseudonym(username);
    }

    public Set<AdminRight> getRights() {
        return rights;
    }

    public void setRights(Set<AdminRight> rights) {
        this.rights = rights == null ? null : (rights.isEmpty() ? EnumSet.noneOf(AdminRight.class) : EnumSet.copyOf(rights));
    }

    /** What this admin may do: every right for a super admin, the defaults for an admin without explicit rights. */
    public Set<AdminRight> effectiveRights() {
        if (isSuperAdmin()) return EnumSet.allOf(AdminRight.class);
        if (rights == null) return AdminRight.defaults();
        return rights.isEmpty() ? EnumSet.noneOf(AdminRight.class) : EnumSet.copyOf(rights);
    }

    public boolean hasRight(AdminRight right) {
        return effectiveRights().contains(right);
    }

    @Override
    public List<GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> authorities = super.getAuthorities();
        authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
        effectiveRights().forEach(right -> authorities.add(new SimpleGrantedAuthority(right.authority())));
        return authorities;
    }

    public UserRole getRole(){
        return UserRole.ADMIN;
    }
}
