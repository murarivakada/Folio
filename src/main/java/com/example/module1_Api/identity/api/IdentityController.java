package com.example.module1_Api.identity.api;

import com.example.module1_Api.identity.Role;
import com.example.module1_Api.identity.UserService;
import java.util.List;
import com.example.module1_Api.security.CurrentUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class IdentityController {
    private final UserService users;

    public IdentityController(UserService users) { this.users = users; }

    @GetMapping("/reviewers")
    public List<UserService.ReviewerSummary> reviewers() { return users.reviewers(); }

    @GetMapping("/me")
    public CurrentUserResponse me(@AuthenticationPrincipal CurrentUser user) {
        return new CurrentUserResponse(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole());
    }

    public record CurrentUserResponse(Long id, String email, String displayName, Role role) { }
}
