package dev.foodready.common;

import java.util.List;
import java.util.UUID;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

public final class AccountPrincipal extends User {
    private final UUID id;

    public AccountPrincipal(UUID id, String login, String passwordHash, String role) {
        super(login, passwordHash, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        this.id = id;
    }

    public UUID id() {
        return id;
    }

    public boolean isEmployee() {
        return getAuthorities().stream().anyMatch(authority -> authority.getAuthority().equals("ROLE_EMPLOYEE"));
    }
}
