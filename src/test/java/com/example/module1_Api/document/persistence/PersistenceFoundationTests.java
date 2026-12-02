package com.example.module1_Api.document.persistence;

import com.example.module1_Api.document.domain.ApprovalAction;
import com.example.module1_Api.document.domain.Document;
import com.example.module1_Api.document.domain.DocumentStatus;
import com.example.module1_Api.identity.Role;
import com.example.module1_Api.identity.UserAccount;
import com.example.module1_Api.identity.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PersistenceFoundationTests {
    @Autowired UserRepository users;
    @Autowired DocumentRepository documents;
    @Autowired ApprovalEventRepository events;
    @Autowired EntityManager entityManager;
    @Autowired JdbcTemplate jdbc;

    @Test
    void flywayAppliesBothMigrationsOnPostgres() {
        assertThat(jdbc.queryForObject("select version()", String.class)).contains("PostgreSQL");
        assertThat(jdbc.queryForObject(
                "select count(*) from flyway_schema_history where success = true and version in ('1', '2')",
                Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from departments", Integer.class)).isZero();
    }

    @Test
    void persistsDraftWithOwnerVersionAndUtcTimestamps() {
        var author = author();
        var draft = documents.saveAndFlush(new Document(" Travel policy ", "Policy text", author));
        var id = draft.getId();
        entityManager.clear();

        var loaded = documents.findById(id).orElseThrow();
        assertThat(loaded.getTitle()).isEqualTo("Travel policy");
        assertThat(loaded.getContent()).isEqualTo("Policy text");
        assertThat(loaded.getStatus()).isEqualTo(DocumentStatus.DRAFT);
        assertThat(loaded.getVersion()).isZero();
        assertThat(loaded.getOwner().getId()).isEqualTo(author.getId());
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isEqualTo(loaded.getCreatedAt());
        assertThat(loaded.getReviewer()).isNull();
        assertThat(loaded.getSubmittedAt()).isNull();
        assertThat(loaded.getDecidedAt()).isNull();
        assertThat(users.findByEmail("author@example.com")).isPresent();
    }

    @Test
    void rejectsDuplicateNormalizedEmail() {
        author();
        assertThatThrownBy(() -> users.saveAndFlush(
                new UserAccount(" AUTHOR@example.com ", "Another author", "encoded-test-placeholder", Role.AUTHOR)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "title = '   '",
            "content = ''",
            "content = repeat('x', 50001)",
            "status = 'UNKNOWN'",
            "version = -1",
            "status = 'IN_REVIEW'",
            "reviewer_id = owner_id",
            "decided_at = current_timestamp",
            "owner_id = -1"
    })
    void databaseRejectsInvalidDocumentRows(String assignment) {
        var draft = documents.saveAndFlush(new Document("Policy", "Text", author()));
        // SQL fragments are fixed test cases, never caller input.
        assertThatThrownBy(() -> jdbc.update("update documents set " + assignment + " where id = ?", draft.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void preventsDeletingReferencedOwner() {
        var owner = author();
        documents.saveAndFlush(new Document("Policy", "Text", owner));
        assertThatThrownBy(() -> jdbc.update("delete from app_users where id = ?", owner.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void loadsHistoryInStableOrderWithMappedRelationships() {
        var author = author();
        var reviewer = users.saveAndFlush(new UserAccount("reviewer@example.com", "Reviewer", "encoded-test-placeholder", Role.REVIEWER));
        var draft = documents.saveAndFlush(new Document("Policy", "Text", author));
        jdbc.update("""
                update documents set reviewer_id = ?, status = 'APPROVED',
                submitted_at = created_at, decided_at = created_at where id = ?
                """, reviewer.getId(), draft.getId());
        insertEvent(draft.getId(), author.getId(), "SUBMITTED", "DRAFT", "IN_REVIEW", null);
        insertEvent(draft.getId(), reviewer.getId(), "APPROVED", "IN_REVIEW", "APPROVED", "Looks good");
        entityManager.clear();

        var history = events.findByDocumentIdOrderByCreatedAtAscIdAsc(draft.getId(), PageRequest.of(0, 20));
        assertThat(history.getTotalElements()).isEqualTo(2);
        assertThat(history.getContent()).extracting(event -> event.getAction())
                .containsExactly(ApprovalAction.SUBMITTED, ApprovalAction.APPROVED);
        assertThat(history.getContent().get(1).getActor().getId()).isEqualTo(reviewer.getId());
        assertThat(history.getContent().get(1).getDocument().getStatus()).isEqualTo(DocumentStatus.APPROVED);
        assertThat(history.getContent().get(1).getComment()).isEqualTo("Looks good");
    }

    @ParameterizedTest
    @ValueSource(strings = {"NULL", "''", "'   '"})
    void rejectionRequiresNonblankReason(String comment) {
        var author = author();
        var draft = documents.saveAndFlush(new Document("Policy", "Text", author));
        assertThatThrownBy(() -> jdbc.update("""
                insert into approval_events(document_id, actor_id, action, from_status, to_status, comment, created_at)
                values (?, ?, 'REJECTED', 'IN_REVIEW', 'REJECTED', %s, current_timestamp)
                """.formatted(comment), draft.getId(), author.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsInvalidHistoryTransition() {
        var author = author();
        var draft = documents.saveAndFlush(new Document("Policy", "Text", author));
        assertThatThrownBy(() -> insertEvent(draft.getId(), author.getId(), "APPROVED", "DRAFT", "APPROVED", null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private UserAccount author() {
        return users.saveAndFlush(new UserAccount(" Author@example.com ", "Author", "encoded-test-placeholder", Role.AUTHOR));
    }

    private void insertEvent(Long documentId, Long actorId, String action, String from, String to, String comment) {
        jdbc.update("""
                insert into approval_events(document_id, actor_id, action, from_status, to_status, comment, created_at)
                values (?, ?, ?, ?, ?, ?, current_timestamp)
                """, documentId, actorId, action, from, to, comment);
    }
}
