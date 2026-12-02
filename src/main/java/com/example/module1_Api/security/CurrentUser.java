package com.example.module1_Api.security;

import com.example.module1_Api.identity.Role;
import com.example.module1_Api.identity.UserAccount;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.List;

// A detached security principal, not a JPA entity. User erases its password after authentication.
public class CurrentUser extends User {
    private final Long id;
    private final String displayName;
    private final Role role;

    public CurrentUser(UserAccount account) {
        super(account.getEmail(), account.getPasswordHash(),
                List.of(new SimpleGrantedAuthority("ROLE_" + account.getRole().name())));
        this.id = account.getId();
        this.displayName = account.getDisplayName();
        this.role = account.getRole();
    }

    public Long getId() { return id; }
    public String getDisplayName() { return displayName; }
    public Role getRole() { return role; }
}
