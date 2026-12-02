package com.example.module1_Api.security;

import com.example.module1_Api.identity.Role;
import com.example.module1_Api.identity.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(CsrfTestConfiguration.class)
@Transactional
class RegistrationApiTests {
    static final String PASSWORD = "New-account-password!";
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired ObjectMapper mapper;

    @Test
    void anonymousUserRegistersAsAuthorAndCanImmediatelyAuthenticate() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("displayName", " New Author ", "email", " NEW@EXAMPLE.COM ",
                                "password", PASSWORD, "role", "REVIEWER"))))
                .andExpect(status().isCreated()).andExpect(header().string("Location", "/api/v1/me"))
                .andExpect(jsonPath("$.role").value("AUTHOR")).andExpect(jsonPath("$.email").value("new@example.com"))
                .andExpect(jsonPath("$.displayName").value("New Author"))
                .andExpect(jsonPath("$.password").doesNotExist()).andExpect(jsonPath("$.passwordHash").doesNotExist());
        var stored = users.findByEmail("new@example.com").orElseThrow();
        assertThat(stored.getRole()).isEqualTo(Role.AUTHOR);
        assertThat(stored.getPasswordHash()).startsWith("{bcrypt}").isNotEqualTo(PASSWORD);
        assertThat(encoder.matches(PASSWORD, stored.getPasswordHash())).isTrue();
        mvc.perform(get("/api/v1/me").with(httpBasic("new@example.com", PASSWORD)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(stored.getId()));
        mvc.perform(post("/api/v1/documents").with(httpBasic("new@example.com", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"First draft\",\"content\":\"My proposal\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.ownerId").value(stored.getId()));
        mvc.perform(post("/api/v1/documents/1/decision").with(httpBasic("new@example.com", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVED\",\"version\":0}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void duplicateNormalizedEmailConflictsWithoutChangingExistingPassword() throws Exception {
        var body = mapper.writeValueAsString(Map.of("displayName", "Author", "email", "same@example.com", "password", PASSWORD));
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("displayName", "Another", "email", " SAME@EXAMPLE.COM ", "password", "Different-password!"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));
        assertThat(encoder.matches(PASSWORD, users.findByEmail("same@example.com").orElseThrow().getPasswordHash())).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"displayName\":\"   \",\"email\":\"new@example.com\",\"password\":\"New-account-password!\"}",
            "{\"displayName\":\"New\",\"email\":\"invalid\",\"password\":\"New-account-password!\"}",
            "{\"displayName\":\"New\",\"email\":\"new@example.com\",\"password\":\"short\"}",
            "{\"displayName\":\"New\",\"email\":\"new@example.com\",\"password\":\"            \"}"
    })
    void invalidRegistrationReturnsFieldErrorsAndCreatesNothing(String body) throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(users.findByEmail("new@example.com")).isEmpty();
    }

    @Test
    void rejectsOverlongUtf8PasswordRatherThanTruncatingIt() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("displayName", "Author", "email", "new@example.com", "password", "密".repeat(25)))))
                .andExpect(status().isBadRequest());
        assertThat(users.findByEmail("new@example.com")).isEmpty();
    }
}
