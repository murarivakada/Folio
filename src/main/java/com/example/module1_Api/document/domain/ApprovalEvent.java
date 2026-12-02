package com.example.module1_Api.document.domain;

import com.example.module1_Api.identity.UserAccount;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

@Entity
@Table(name = "approval_events")
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ApprovalEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    private Document document;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "actor_id", nullable = false)
    private UserAccount actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ApprovalAction action;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DocumentStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DocumentStatus toStatus;

    @Column(length = 2000)
    private String comment;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public static ApprovalEvent submitted(Document document, UserAccount actor) {
        if (document.getStatus() != DocumentStatus.IN_REVIEW || !actor.getId().equals(document.getOwner().getId())) {
            throw new IllegalArgumentException("Submission history requires the owner and a submitted document");
        }
        return new ApprovalEvent(document, actor, ApprovalAction.SUBMITTED, DocumentStatus.DRAFT, null);
    }

    public static ApprovalEvent decided(Document document, UserAccount actor, String comment) {
        if ((document.getStatus() != DocumentStatus.APPROVED && document.getStatus() != DocumentStatus.REJECTED)
                || document.getReviewer() == null || !actor.getId().equals(document.getReviewer().getId())) {
            throw new IllegalArgumentException("Decision history requires the assigned reviewer and a decided document");
        }
        if (document.getStatus() == DocumentStatus.REJECTED && (comment == null || comment.isBlank())) {
            throw new IllegalArgumentException("Rejection requires a reason");
        }
        return new ApprovalEvent(document, actor, ApprovalAction.valueOf(document.getStatus().name()),
                DocumentStatus.IN_REVIEW, comment == null ? null : comment.strip());
    }

    private ApprovalEvent(Document document, UserAccount actor, ApprovalAction action,
                          DocumentStatus fromStatus, String comment) {
        this.document = document;
        this.actor = actor;
        this.action = action;
        this.fromStatus = fromStatus;
        this.toStatus = document.getStatus();
        this.comment = comment;
        this.createdAt = document.getUpdatedAt();
    }
}
