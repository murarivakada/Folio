package com.example.module1_Api.security;

import com.example.module1_Api.identity.DevelopmentAccountSeeder;
import com.example.module1_Api.identity.Role;
import com.example.module1_Api.identity.UserAccount;
import com.example.module1_Api.identity.UserRepository;
import com.example.module1_Api.identity.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@org.springframework.context.annotation.Import(CsrfTestConfiguration.class)
class SecurityIntegrationTests {
    private static final String AUTHOR_PASSWORD = "Author-test-password-21!";
    private static final String REVIEWER_PASSWORD = "Reviewer-test-password-21!";

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired ApplicationContext context;
    @Autowired ObjectMapper mapper;
    @Autowired org.springframework.web.context.WebApplicationContext webContext;

    @Test
    void browserMutationWithoutCsrfIsRejectedEvenWithValidCredentials() throws Exception {
        var rawMvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(webContext)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        rawMvc.perform(request(HttpMethod.POST, "/api/v1/documents").with(httpBasic("author@example.com", AUTHOR_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Policy\",\"content\":\"Text\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void csrfBootstrapIsPublicAndNotCached() throws Exception {
        var rawMvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(webContext)
                .apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity()).build();
        rawMvc.perform(get("/api/v1/csrf")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.headerName").isString())
                .andExpect(jsonPath("$.token").isString());
    }

    @Test
    void onlyAuthorsCanChooseReviewersAndHashesAreNeverExposed() throws Exception {
        mvc.perform(get("/api/v1/reviewers").with(httpBasic("author@example.com", AUTHOR_PASSWORD)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].email").value("reviewer@example.com"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
        mvc.perform(get("/api/v1/reviewers").with(httpBasic("reviewer@example.com", REVIEWER_PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @BeforeEach
    void createAccounts() {
        userService.seedDevelopmentAccounts(AUTHOR_PASSWORD, REVIEWER_PASSWORD);
        users.flush();
    }

    @Test
    void missingCredentialsReturnsProblemAndBasicChallenge() throws Exception {
        mvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Basic realm=\"document-approval\""))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
    }

    @ParameterizedTest
    @CsvSource({"author@example.com,wrong-password", "unknown@example.com,wrong-password"})
    void badCredentialsReturnSameGenericError(String email, String password) throws Exception {
        mvc.perform(get("/api/v1/me").with(httpBasic(email, password)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Valid HTTP Basic credentials are required"));
    }

    @ParameterizedTest
    @CsvSource({"author@example.com,Author-test-password-21!,AUTHOR", "reviewer@example.com,Reviewer-test-password-21!,REVIEWER"})
    void realCredentialsReturnOnlyPublicIdentityFields(String email, String password, String role) throws Exception {
        mvc.perform(get("/api/v1/me").with(httpBasic(email, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value(role))
                .andExpect(jsonPath("$.displayName").isString())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void loginNormalizesEmail() throws Exception {
        mvc.perform(get("/api/v1/me").with(httpBasic(" AUTHOR@EXAMPLE.COM ", AUTHOR_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("author@example.com"));
    }

    @Test
    void successfulAuthenticationDoesNotCreateOrReuseLoginSession() throws Exception {
        var result = mvc.perform(get("/api/v1/me").with(httpBasic("author@example.com", AUTHOR_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @CsvSource({
            "POST,/api/v1/documents,author@example.com,Author-test-password-21!,201",
            "POST,/api/v1/documents,reviewer@example.com,Reviewer-test-password-21!,403",
            "PUT,/api/v1/documents/42,author@example.com,Author-test-password-21!,404",
            "PUT,/api/v1/documents/42,reviewer@example.com,Reviewer-test-password-21!,403",
            "POST,/api/v1/documents/42/submit,author@example.com,Author-test-password-21!,404",
            "POST,/api/v1/documents/42/submit,reviewer@example.com,Reviewer-test-password-21!,403",
            "POST,/api/v1/documents/42/decision,reviewer@example.com,Reviewer-test-password-21!,404",
            "POST,/api/v1/documents/42/decision,author@example.com,Author-test-password-21!,403"
    })
    void roleRulesProtectPlannedWorkflowRoutes(String method, String path, String email, String password, int expectedStatus)
            throws Exception {
        var result = mvc.perform(request(HttpMethod.valueOf(method), path).with(httpBasic(email, password))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Policy\",\"content\":\"Text\",\"version\":0,\"reviewerId\":1,\"decision\":\"APPROVED\"}"))
                .andExpect(status().is(expectedStatus));
        if (expectedStatus == 403) {
            result.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
    }

    @Test
    void anonymousMutationReturns401RatherThan403() throws Exception {
        mvc.perform(request(HttpMethod.POST, "/api/v1/documents"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void existingDepartmentEndpointsNowRequireAuthentication() throws Exception {
        mvc.perform(get("/departments")).andExpect(status().isUnauthorized());
        mvc.perform(get("/departments").with(httpBasic("author@example.com", AUTHOR_PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void seedStoresSaltedHashesAndDoesNotResetExistingPasswords() {
        var original = users.findByEmail("author@example.com").orElseThrow();
        assertThat(original.getPasswordHash()).startsWith("{bcrypt}").isNotEqualTo(AUTHOR_PASSWORD);
        assertThat(encoder.matches(AUTHOR_PASSWORD, original.getPasswordHash())).isTrue();
        assertThat(encoder.encode(AUTHOR_PASSWORD)).isNotEqualTo(original.getPasswordHash());

        userService.seedDevelopmentAccounts("Changed-author-password!", "Changed-reviewer-password!");
        users.flush();
        assertThat(users.count()).isEqualTo(2);
        assertThat(users.findByEmail("author@example.com").orElseThrow().getPasswordHash())
                .isEqualTo(original.getPasswordHash());
        assertThat(context.getBeansOfType(DevelopmentAccountSeeder.class)).isEmpty();
    }

    @Test
    void principalCredentialsCanBeErasedAndEntitySerializationOmitsHash() {
        var account = users.findByEmail("author@example.com").orElseThrow();
        var principal = new CurrentUser(account);
        principal.eraseCredentials();
        assertThat(principal.getPassword()).isNull();
        assertThat(principal.getId()).isEqualTo(account.getId());
        assertThat(mapper.writeValueAsString(account)).doesNotContain("passwordHash", "bcrypt");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"short", "            ", "これは長すぎる開発用パスワードこれは長すぎる開発用パスワードこれは長すぎる開発用パスワード"})
    void seedRejectsInvalidPasswordBeforeChangingData(String password) {
        assertThatThrownBy(() -> userService.seedDevelopmentAccounts(password, REVIEWER_PASSWORD))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(users.count()).isEqualTo(2);
    }

}
