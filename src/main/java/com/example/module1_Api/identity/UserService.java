package com.example.module1_Api.identity;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import com.example.module1_Api.shared.error.ApiException;

import java.util.Locale;
import java.util.Optional;
import java.util.List;

@Service
public class UserService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public Optional<UserAccount> findByEmail(String email) {
        return users.findByEmail(email.strip().toLowerCase(Locale.ROOT));
    }

    @Transactional(readOnly = true)
    public Optional<UserAccount> findById(Long id) {
        return users.findById(id);
    }

    @Transactional(readOnly = true)
    public List<ReviewerSummary> reviewers() {
        return users.findByRoleOrderByDisplayNameAscIdAsc(Role.REVIEWER).stream()
                .map(user -> new ReviewerSummary(user.getId(), user.getDisplayName(), user.getEmail())).toList();
    }

    public record ReviewerSummary(Long id, String displayName, String email) { }

    @Transactional
    public UserAccount registerAuthor(String displayName, String email, String password) {
        validatePassword(password);
        var normalized = email.strip().toLowerCase(Locale.ROOT);
        if (users.findByEmail(normalized).isPresent()) throw emailConflict();
        try {
            // The role is deliberately server-owned. Registration never grants review permissions.
            return users.saveAndFlush(new UserAccount(normalized, displayName, passwordEncoder.encode(password), Role.AUTHOR));
        } catch (DataIntegrityViolationException exception) {
            // The database handles the race when simultaneous registrations pass the existence check.
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                        && "app_users_email_key".equals(violation.getConstraintName())) {
                    throw emailConflict();
                }
            }
            throw exception;
        }
    }

    private ApiException emailConflict() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "An account with this email already exists. Sign in instead.");
    }

    @Transactional
    public void seedDevelopmentAccounts(String authorPassword, String reviewerPassword) {
        validatePassword(authorPassword);
        validatePassword(reviewerPassword);
        createIfMissing("author@example.com", "Development Author", Role.AUTHOR, authorPassword);
        createIfMissing("reviewer@example.com", "Development Reviewer", Role.REVIEWER, reviewerPassword);
    }

    private void createIfMissing(String email, String name, Role role, String rawPassword) {
        var existing = users.findByEmail(email);
        if (existing.isPresent()) {
            if (existing.get().getRole() != role) {
                throw new IllegalStateException("Development account has an unexpected role: " + email);
            }
            return; // Restarting must not reset passwords or alter existing accounts.
        }
        users.save(new UserAccount(email, name, passwordEncoder.encode(rawPassword), role));
    }

    private void validatePassword(String password) {
        // BCrypt accepts at most 72 UTF-8 bytes. Fail with a useful message before persisting either account.
        if (password == null || password.isBlank() || password.length() < 12
                || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Passwords must contain at least 12 characters and at most 72 UTF-8 bytes");
        }
    }
}
