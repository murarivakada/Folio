package com.example.module1_Api.identity.api;

import com.example.module1_Api.identity.UserService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/auth")
public class RegistrationController {
    private final UserService users;

    public RegistrationController(UserService users) { this.users = users; }

    @PostMapping("/register")
    public ResponseEntity<IdentityController.CurrentUserResponse> register(@Valid @RequestBody RegistrationRequest request) {
        var user = users.registerAuthor(request.displayName(), request.email(), request.password());
        return ResponseEntity.created(URI.create("/api/v1/me")).cacheControl(CacheControl.noStore())
                .body(new IdentityController.CurrentUserResponse(user.getId(), user.getEmail(), user.getDisplayName(), user.getRole()));
    }
}
