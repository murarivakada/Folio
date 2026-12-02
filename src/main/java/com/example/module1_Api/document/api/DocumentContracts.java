package com.example.module1_Api.document.api;

import com.example.module1_Api.document.domain.Document;
import com.example.module1_Api.document.domain.DocumentStatus;
import com.example.module1_Api.document.domain.Decision;
import com.example.module1_Api.document.domain.ApprovalEvent;
import com.example.module1_Api.document.domain.ApprovalAction;
import jakarta.validation.constraints.*;
import org.springframework.data.domain.Page;

import java.time.Instant;
import java.util.List;

public final class DocumentContracts {
    private DocumentContracts() { }

    public record CreateDocument(@NotBlank @Size(max = 200) String title,
                                 @NotBlank @Size(max = 50000) String content) { }

    public record UpdateDocument(@NotBlank @Size(max = 200) String title,
                                 @NotBlank @Size(max = 50000) String content,
                                 @NotNull @PositiveOrZero Long version) { }

    public record SubmitDocument(@NotNull @Positive Long reviewerId,
                                 @NotNull @PositiveOrZero Long version) { }

    public record DecideDocument(@NotNull Decision decision, @Size(max = 2000) String comment,
                                 @NotNull @PositiveOrZero Long version) {
        @AssertTrue(message = "Rejection requires a nonblank comment")
        public boolean isRejectionReasonValid() {
            return decision != Decision.REJECTED || (comment != null && !comment.isBlank());
        }
    }

    public record EventResponse(Long id, Long actorId, ApprovalAction action, DocumentStatus fromStatus,
                                DocumentStatus toStatus, String comment, Instant createdAt) {
        public static EventResponse from(ApprovalEvent event) {
            return new EventResponse(event.getId(), event.getActor().getId(), event.getAction(),
                    event.getFromStatus(), event.getToStatus(), event.getComment(), event.getCreatedAt());
        }
    }

    public record DocumentResponse(Long id, String title, String content, DocumentStatus status,
                                   Long ownerId, Long reviewerId, Long version, Instant createdAt,
                                   Instant updatedAt, Instant submittedAt, Instant decidedAt) {
        public static DocumentResponse from(Document document) {
            return new DocumentResponse(document.getId(), document.getTitle(), document.getContent(),
                    document.getStatus(), document.getOwner().getId(),
                    document.getReviewer() == null ? null : document.getReviewer().getId(),
                    document.getVersion(), document.getCreatedAt(), document.getUpdatedAt(),
                    document.getSubmittedAt(), document.getDecidedAt());
        }
    }

    public record PageResponse<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
        public static <T> PageResponse<T> from(Page<T> page) {
            return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                    page.getTotalElements(), page.getTotalPages());
        }
    }
}
