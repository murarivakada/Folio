package com.example.module1_Api.document;

import com.example.module1_Api.identity.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@org.springframework.context.annotation.Import(com.example.module1_Api.security.CsrfTestConfiguration.class)
class DocumentApiTests {
    static final String PASSWORD = "Document-test-password!";
    static String hash;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    Long reviewerId;

    @BeforeEach
    void accounts() {
        if (hash == null) { hash = encoder.encode(PASSWORD); }
        users.save(new UserAccount("owner@test.com", "Owner", hash, Role.AUTHOR));
        users.save(new UserAccount("other@test.com", "Other author", hash, Role.AUTHOR));
        reviewerId = users.save(new UserAccount("reviewer@test.com", "Reviewer", hash, Role.REVIEWER)).getId();
        users.save(new UserAccount("other-reviewer@test.com", "Other reviewer", hash, Role.REVIEWER));
        users.flush();
    }

    @Test
    void createsAndReadsDraftWithServerControlledIdentity() throws Exception {
        var result = mvc.perform(asOwner(post("/api/v1/documents"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Policy\",\"content\":\"Text\",\"ownerId\":-1,\"status\":\"APPROVED\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.ownerId").value(users.findByEmail("owner@test.com").orElseThrow().getId()))
                .andExpect(jsonPath("$.version").value(0)).andReturn();
        var body = mapper.readTree(result.getResponse().getContentAsString());
        mvc.perform(asOwner(get(result.getResponse().getHeader("Location"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(body.get("id").asLong()));
    }

    @Test
    void editsDraftAndRejectsStaleClientVersion() throws Exception {
        var id = createDraft();
        mvc.perform(asOwner(put("/api/v1/documents/" + id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Updated\",\"content\":\"Updated text\",\"version\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        mvc.perform(asOwner(put("/api/v1/documents/" + id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Stale\",\"content\":\"Text\",\"version\":0}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        mvc.perform(asOwner(get("/api/v1/documents/" + id)))
                .andExpect(jsonPath("$.title").value("Updated"));
    }

    @Test
    void hidesOtherAuthorsDocumentsForReadAndEdit() throws Exception {
        var id = createDraft();
        mvc.perform(get("/api/v1/documents/" + id).with(httpBasic("other@test.com", PASSWORD)))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/documents/" + id).with(httpBasic("other@test.com", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Stolen\",\"content\":\"Text\",\"version\":0}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/documents/" + id).with(httpBasic("reviewer@test.com", PASSWORD)))
                .andExpect(status().isNotFound());
    }

    @Test
    void listsOnlyAccessibleDocumentsAndFiltersStatus() throws Exception {
        createDraft();
        createDraft();
        mvc.perform(asOwner(get("/api/v1/documents?status=DRAFT&page=0&size=1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/v1/documents").with(httpBasic("other@test.com", PASSWORD)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(asOwner(get("/api/v1/documents?status=APPROVED")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"title\":\"\",\"content\":\"text\"}", "{\"title\":\"Policy\",\"content\":\"   \"}"})
    void validatesDraftFields(String body) throws Exception {
        mvc.perform(asOwner(post("/api/v1/documents")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101", "status=INVALID", "page=abc"})
    void validatesQueryParameters(String query) throws Exception {
        mvc.perform(asOwner(get("/api/v1/documents?" + query))).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMalformedJsonAndMissingUpdateVersion() throws Exception {
        mvc.perform(asOwner(post("/api/v1/documents")).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(asOwner(put("/api/v1/documents/" + createDraft())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Policy\",\"content\":\"Text\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void submissionAssignsReviewerAndRecordsHistory() throws Exception {
        var id = createDraft();
        mvc.perform(asOwner(post("/api/v1/documents/" + id + "/submit")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewerId\":" + reviewerId + ",\"version\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.reviewerId").value(reviewerId)).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.submittedAt").isString());
        mvc.perform(get("/api/v1/documents/" + id).with(httpBasic("reviewer@test.com", PASSWORD)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/documents?status=IN_REVIEW").with(httpBasic("reviewer@test.com", PASSWORD)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "select count(*) from approval_events where document_id = ? and action = 'SUBMITTED'", Integer.class, id))
                .isEqualTo(1);
    }

    @Test
    void submittedDocumentsCannotBeEditedOrSubmittedAgain() throws Exception {
        var id = submittedDraft();
        mvc.perform(asOwner(put("/api/v1/documents/" + id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Changed\",\"content\":\"Text\",\"version\":1}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        mvc.perform(asOwner(post("/api/v1/documents/" + id + "/submit")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewerId\":" + reviewerId + ",\"version\":1}"))
                .andExpect(status().isConflict());
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "select count(*) from approval_events where document_id = ?", Integer.class, id)).isEqualTo(1);
    }

    @Test
    void rejectsMissingWrongRoleAndSelfReviewerWithoutMutatingDraft() throws Exception {
        var id = createDraft();
        var ownerId = users.findByEmail("owner@test.com").orElseThrow().getId();
        var otherId = users.findByEmail("other@test.com").orElseThrow().getId();
        for (long invalid : new long[]{-999, ownerId, otherId}) {
            mvc.perform(asOwner(post("/api/v1/documents/" + id + "/submit")).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reviewerId\":" + invalid + ",\"version\":0}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(asOwner(get("/api/v1/documents/" + id))).andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.version").value(0));
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "select count(*) from approval_events where document_id = ?", Integer.class, id)).isZero();
    }

    @Test
    void onlyOwnerCanSubmitAndStaleSubmissionConflicts() throws Exception {
        var id = createDraft();
        mvc.perform(post("/api/v1/documents/" + id + "/submit").with(httpBasic("other@test.com", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reviewerId\":" + reviewerId + ",\"version\":0}"))
                .andExpect(status().isNotFound());
        mvc.perform(asOwner(post("/api/v1/documents/" + id + "/submit")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewerId\":" + reviewerId + ",\"version\":99}"))
                .andExpect(status().isConflict());
    }

    @ParameterizedTest
    @ValueSource(strings = {"APPROVED", "REJECTED"})
    void assignedReviewerDecidesAndBothParticipantsCanReadHistory(String decision) throws Exception {
        var id = submittedDraft();
        mvc.perform(post("/api/v1/documents/" + id + "/decision").with(httpBasic("reviewer@test.com", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"" + decision + "\",\"comment\":\" Needs explanation \" ,\"version\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(decision))
                .andExpect(jsonPath("$.version").value(2)).andExpect(jsonPath("$.decidedAt").isString());
        mvc.perform(asOwner(get("/api/v1/documents/" + id + "/history")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].action").value("SUBMITTED"))
                .andExpect(jsonPath("$.items[1].action").value(decision))
                .andExpect(jsonPath("$.items[1].comment").value("Needs explanation"));
        mvc.perform(get("/api/v1/documents/" + id + "/history?size=1&page=1").with(httpBasic("reviewer@test.com", PASSWORD)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.items[0].action").value(decision));
        mvc.perform(post("/api/v1/documents/" + id + "/decision").with(httpBasic("reviewer@test.com", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVED\",\"version\":2}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        mvc.perform(asOwner(put("/api/v1/documents/" + id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Changed\",\"content\":\"Text\",\"version\":2}"))
                .andExpect(status().isConflict());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"decision\":\"REJECTED\",\"version\":1}",
            "{\"decision\":\"REJECTED\",\"comment\":\"   \",\"version\":1}",
            "{\"decision\":\"DRAFT\",\"version\":1}",
            "{\"decision\":\"APPROVED\"}"
    })
    void invalidDecisionLeavesDocumentInReview(String json) throws Exception {
        var id = submittedDraft();
        mvc.perform(post("/api/v1/documents/" + id + "/decision").with(httpBasic("reviewer@test.com", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest());
        mvc.perform(asOwner(get("/api/v1/documents/" + id)))
                .andExpect(jsonPath("$.status").value("IN_REVIEW")).andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void onlyAssignedReviewerCanDecideAndUnrelatedUsersCannotReadHistory() throws Exception {
        var id = submittedDraft();
        mvc.perform(post("/api/v1/documents/" + id + "/decision").with(httpBasic("other-reviewer@test.com", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVED\",\"version\":1}"))
                .andExpect(status().isNotFound());
        mvc.perform(asOwner(post("/api/v1/documents/" + id + "/decision")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVED\",\"version\":1}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/documents/" + id + "/history").with(httpBasic("other@test.com", PASSWORD)))
                .andExpect(status().isNotFound());
        mvc.perform(asOwner(get("/api/v1/documents/" + id + "/history?size=101")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void staleDecisionVersionDoesNotAppendHistory() throws Exception {
        var id = submittedDraft();
        mvc.perform(post("/api/v1/documents/" + id + "/decision").with(httpBasic("reviewer@test.com", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVED\",\"version\":0}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        mvc.perform(asOwner(get("/api/v1/documents/" + id + "/history")))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    long submittedDraft() throws Exception {
        var id = createDraft();
        mvc.perform(asOwner(post("/api/v1/documents/" + id + "/submit")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewerId\":" + reviewerId + ",\"version\":0}"))
                .andExpect(status().isOk());
        return id;
    }

    long createDraft() throws Exception {
        return body(mvc.perform(asOwner(post("/api/v1/documents")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Policy\",\"content\":\"Text\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    JsonNode body(String json) { return mapper.readTree(json); }
    MockHttpServletRequestBuilder asOwner(MockHttpServletRequestBuilder request) {
        return request.with(httpBasic("owner@test.com", PASSWORD));
    }
}
