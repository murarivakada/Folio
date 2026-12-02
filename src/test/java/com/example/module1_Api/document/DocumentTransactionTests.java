package com.example.module1_Api.document;

import com.example.module1_Api.document.api.DocumentContracts.*;
import com.example.module1_Api.document.application.DocumentService;
import com.example.module1_Api.document.domain.*;
import com.example.module1_Api.document.persistence.*;
import com.example.module1_Api.identity.*;
import com.example.module1_Api.security.CurrentUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class DocumentTransactionTests {
    @Autowired DocumentService service;
    @Autowired DocumentRepository documents;
    @Autowired ApprovalEventRepository events;
    @Autowired UserRepository users;
    @Autowired PlatformTransactionManager manager;
    @Autowired JdbcTemplate jdbc;
    TransactionTemplate tx;
    CurrentUser owner;
    CurrentUser reviewer;
    Long documentId;

    @BeforeEach
    void committedFixture() {
        tx = new TransactionTemplate(manager);
        tx.executeWithoutResult(status -> {
            var suffix = UUID.randomUUID().toString();
            owner = new CurrentUser(users.saveAndFlush(new UserAccount(suffix + "@author.test", "Owner", "unused-test-hash", Role.AUTHOR)));
            reviewer = new CurrentUser(users.saveAndFlush(new UserAccount(suffix + "@reviewer.test", "Reviewer", "unused-test-hash", Role.REVIEWER)));
        });
        documentId = service.create(new CreateDocument("Policy", "Text"), owner).id();
    }

    @AfterEach
    void removeOnlyThisTestsCommittedFixture() {
        if (documentId != null) {
            jdbc.update("delete from approval_events where document_id = ?", documentId);
            jdbc.update("delete from documents where id = ?", documentId);
        }
        if (owner != null) { jdbc.update("delete from app_users where id = ?", owner.getId()); }
        if (reviewer != null) { jdbc.update("delete from app_users where id = ?", reviewer.getId()); }
    }

    @Test
    void rollbackRemovesBothFlushedStateAndHistory() {
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            service.submit(documentId, new SubmitDocument(reviewer.getId(), 0L), owner);
            assertThat(eventCount()).isEqualTo(1);
            throw new IllegalStateException("Simulated failure after state and history were flushed");
        })).isInstanceOf(IllegalStateException.class);
        var document = service.get(documentId, owner);
        assertThat(document.status()).isEqualTo(DocumentStatus.DRAFT);
        assertThat(document.version()).isZero();
        assertThat(eventCount()).isZero();
    }

    @Test
    void twoCompetingDecisionsCommitOnlyOneDecisionAndItsHistory() throws Exception {
        service.submit(documentId, new SubmitDocument(reviewer.getId(), 0L), owner);
        var barrier = new CyclicBarrier(2);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> compete(Decision.APPROVED, barrier));
            var second = executor.submit(() -> compete(Decision.REJECTED, barrier));
            var outcomes = java.util.List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
            assertThat(outcomes).containsExactlyInAnyOrder("COMMITTED", "CONFLICT");
            var result = service.get(documentId, owner);
            assertThat(result.version()).isEqualTo(2);
            assertThat(result.status()).isIn(DocumentStatus.APPROVED, DocumentStatus.REJECTED);
            assertThat(eventCount()).isEqualTo(2); // Submission plus only the winning decision.
            assertThat(jdbc.queryForObject("select to_status from approval_events where document_id = ? and action <> 'SUBMITTED'",
                    String.class, documentId)).isEqualTo(result.status().name());
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private String compete(Decision decision, CyclicBarrier barrier) {
        try {
            tx.executeWithoutResult(status -> {
                var document = documents.findById(documentId).orElseThrow();
                try {
                    barrier.await(10, TimeUnit.SECONDS); // Both transactions read the same version first.
                } catch (Exception exception) {
                    throw new IllegalStateException("Concurrent transaction did not reach barrier", exception);
                }
                document.decide(decision, "Decision reason");
                events.save(ApprovalEvent.decided(document, document.getReviewer(), "Decision reason"));
                documents.flush();
            });
            return "COMMITTED";
        } catch (OptimisticLockingFailureException exception) {
            return "CONFLICT";
        }
    }

    private int eventCount() {
        return jdbc.queryForObject("select count(*) from approval_events where document_id = ?", Integer.class, documentId);
    }
}
