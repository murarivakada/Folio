package com.example.module1_Api.document;

import com.example.module1_Api.identity.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class DocumentHttpWorkflowTests {
    private static final String PASSWORD = "Http-workflow-password!";
    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    UserAccount owner;
    UserAccount reviewer;
    Long documentId;
    String csrfToken;

    @BeforeEach
    void createCommittedUsers() {
        var suffix = UUID.randomUUID().toString();
        var hash = encoder.encode(PASSWORD);
        owner = users.saveAndFlush(new UserAccount(suffix + "@owner.test", "HTTP Owner", hash, Role.AUTHOR));
        reviewer = users.saveAndFlush(new UserAccount(suffix + "@reviewer.test", "HTTP Reviewer", hash, Role.REVIEWER));
    }

    @AfterEach
    void cleanup() {
        if (documentId != null) {
            jdbc.update("delete from approval_events where document_id = ?", documentId);
            jdbc.update("delete from documents where id = ?", documentId);
        }
        if (owner != null) { jdbc.update("delete from app_users where id = ?", owner.getId()); }
        if (reviewer != null) { jdbc.update("delete from app_users where id = ?", reviewer.getId()); }
    }

    @Test
    void approvalWorkflowCommitsAcrossRealHttpRequests() throws Exception {
        try (var client = HttpClient.newBuilder().cookieHandler(new java.net.CookieManager(null, java.net.CookiePolicy.ACCEPT_ALL))
                .connectTimeout(Duration.ofSeconds(5)).build()) {
            var unauthenticated = client.send(HttpRequest.newBuilder(uri("/me")).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertThat(unauthenticated.statusCode()).isEqualTo(401);
            assertThat(json(send(client, "GET", "/me", null, reviewer)).get("id").asLong()).isEqualTo(reviewer.getId());

            var created = send(client, "POST", "/documents", "{\"title\":\"Policy\",\"content\":\"Text\"}", owner);
            assertThat(created.statusCode()).isEqualTo(201);
            var draft = json(created);
            documentId = draft.get("id").asLong();
            var path = "/documents/" + documentId;
            assertThat(created.headers().firstValue("Location")).hasValue("/api/v1" + path);
            assertThat(draft.get("version").asLong()).isZero();

            var edited = send(client, "PUT", path, "{\"title\":\"Updated policy\",\"content\":\"Updated text\",\"version\":0}", owner);
            assertThat(edited.statusCode()).isEqualTo(200);
            assertThat(json(edited).get("version").asLong()).isEqualTo(1);
            var stale = send(client, "PUT", path, "{\"title\":\"Stale\",\"content\":\"Text\",\"version\":0}", owner);
            assertThat(stale.statusCode()).isEqualTo(409);

            var submitted = send(client, "POST", path + "/submit", "{\"reviewerId\":" + reviewer.getId() + ",\"version\":1}", owner);
            assertThat(submitted.statusCode()).isEqualTo(200);
            assertThat(json(submitted).get("status").asString()).isEqualTo("IN_REVIEW");
            assertThat(json(submitted).get("version").asLong()).isEqualTo(2);

            var approved = send(client, "POST", path + "/decision", "{\"decision\":\"APPROVED\",\"version\":2}", reviewer);
            assertThat(approved.statusCode()).isEqualTo(200);
            assertThat(json(approved).get("status").asString()).isEqualTo("APPROVED");
            assertThat(json(approved).get("version").asLong()).isEqualTo(3);
            assertThat(json(send(client, "GET", path, null, owner)).get("title").asString()).isEqualTo("Updated policy");

            var history = json(send(client, "GET", path + "/history", null, owner));
            assertThat(history.get("totalElements").asLong()).isEqualTo(2);
            assertThat(history.get("items").get(0).get("action").asString()).isEqualTo("SUBMITTED");
            assertThat(history.get("items").get(1).get("action").asString()).isEqualTo("APPROVED");
        }
    }

    private HttpResponse<String> send(HttpClient client, String method, String path, String body, UserAccount account)
            throws Exception {
        String csrfHeader = null;
        if (body != null) {
            var bootstrap = client.send(HttpRequest.newBuilder(uri("/csrf")).GET().build(), HttpResponse.BodyHandlers.ofString());
            csrfToken = json(bootstrap).get("token").asString();
            csrfHeader = json(bootstrap).get("headerName").asString();
            assertThat(csrfHeader).isEqualTo("X-XSRF-TOKEN");
        }
        var credentials = Base64.getEncoder().encodeToString((account.getEmail() + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));
        var request = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(10))
                .header("Authorization", "Basic " + credentials).header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) { request.header(csrfHeader, csrfToken); }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode json(HttpResponse<String> response) { return mapper.readTree(response.body()); }
    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + "/api/v1" + path); }
}
