package com.example.module1_Api.document.domain;

import com.example.module1_Api.identity.UserAccount;
import com.example.module1_Api.identity.Role;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "documents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Document {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String content;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false, updatable = false)
    private UserAccount owner;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewer_id")
    private UserAccount reviewer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DocumentStatus status;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    private Instant submittedAt;
    private Instant decidedAt;

    public Document(String title, String content, UserAccount owner) {
        this.title = Objects.requireNonNull(title).strip();
        this.content = Objects.requireNonNull(content);
        this.owner = Objects.requireNonNull(owner);
        this.status = DocumentStatus.DRAFT;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    public void editDraft(String title, String content) {
        requireStatus(DocumentStatus.DRAFT);
        this.title = Objects.requireNonNull(title).strip();
        this.content = Objects.requireNonNull(content);
        this.updatedAt = Instant.now();
    }

    public void submitTo(UserAccount reviewer) {
        requireStatus(DocumentStatus.DRAFT);
        if (reviewer.getRole() != Role.REVIEWER || reviewer.getId().equals(owner.getId())) {
            throw new IllegalArgumentException("Reviewer must have the REVIEWER role and cannot be the owner");
        }
        this.reviewer = reviewer;
        this.status = DocumentStatus.IN_REVIEW;
        this.submittedAt = Instant.now();
        this.updatedAt = submittedAt;
    }

    public void decide(Decision decision, String comment) {
        requireStatus(DocumentStatus.IN_REVIEW);
        Objects.requireNonNull(decision);
        if (decision == Decision.REJECTED && (comment == null || comment.isBlank())) {
            throw new IllegalArgumentException("Rejection requires a reason");
        }
        if (comment != null && comment.length() > 2000) {
            throw new IllegalArgumentException("Decision comment must not exceed 2000 characters");
        }
        this.status = DocumentStatus.valueOf(decision.name());
        this.decidedAt = Instant.now();
        this.updatedAt = decidedAt;
    }

    private void requireStatus(DocumentStatus expected) {
        if (status != expected) {
            throw new InvalidTransitionException("Document must be " + expected + " for this operation");
        }
    }
}
