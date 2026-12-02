package com.example.module1_Api.document.application;

import com.example.module1_Api.document.api.DocumentContracts.*;
import com.example.module1_Api.document.domain.Document;
import com.example.module1_Api.document.domain.DocumentStatus;
import com.example.module1_Api.document.domain.ApprovalEvent;
import com.example.module1_Api.document.persistence.ApprovalEventRepository;
import com.example.module1_Api.document.persistence.DocumentRepository;
import com.example.module1_Api.identity.Role;
import com.example.module1_Api.identity.UserService;
import com.example.module1_Api.security.CurrentUser;
import com.example.module1_Api.shared.error.ApiException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class DocumentService {
    private final DocumentRepository documents;
    private final UserService users;
    private final ApprovalEventRepository events;

    public DocumentService(DocumentRepository documents, UserService users, ApprovalEventRepository events) {
        this.documents = documents;
        this.users = users;
        this.events = events;
    }

    @Transactional
    public DocumentResponse create(CreateDocument request, CurrentUser actor) {
        requireRole(actor, Role.AUTHOR);
        var owner = users.findById(actor.getId()).orElseThrow(DocumentService::notFound);
        return DocumentResponse.from(documents.saveAndFlush(new Document(request.title(), request.content(), owner)));
    }

    public DocumentResponse get(Long id, CurrentUser actor) {
        return DocumentResponse.from(accessible(id, actor));
    }

    public PageResponse<DocumentResponse> list(DocumentStatus status, int page, int size, CurrentUser actor) {
        var result = documents.findAccessible(actor.getId(), status, pageRequest(page, size, Sort.Direction.DESC));
        return PageResponse.from(result.map(DocumentResponse::from));
    }

    @Transactional
    public DocumentResponse update(Long id, UpdateDocument request, CurrentUser actor) {
        requireRole(actor, Role.AUTHOR);
        var document = accessible(id, actor);
        requireOwner(document, actor);
        checkVersion(document, request.version());
        document.editDraft(request.title(), request.content());
        documents.flush(); // Populate the incremented version before constructing the response.
        return DocumentResponse.from(document);
    }

    @Transactional
    public DocumentResponse submit(Long id, SubmitDocument request, CurrentUser actor) {
        requireRole(actor, Role.AUTHOR);
        var document = accessible(id, actor);
        requireOwner(document, actor);
        checkVersion(document, request.version());
        var reviewer = users.findById(request.reviewerId()).orElseThrow(() ->
                new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REVIEWER", "Reviewer does not exist"));
        if (reviewer.getRole() != Role.REVIEWER || reviewer.getId().equals(actor.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REVIEWER", "Choose a different user with the REVIEWER role");
        }
        document.submitTo(reviewer);
        events.save(ApprovalEvent.submitted(document, document.getOwner()));
        documents.flush();
        return DocumentResponse.from(document);
    }

    @Transactional
    public DocumentResponse decide(Long id, DecideDocument request, CurrentUser actor) {
        requireRole(actor, Role.REVIEWER);
        var document = accessible(id, actor);
        if (document.getReviewer() == null || !document.getReviewer().getId().equals(actor.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the assigned reviewer may decide");
        }
        checkVersion(document, request.version());
        document.decide(request.decision(), request.comment());
        events.save(ApprovalEvent.decided(document, document.getReviewer(), request.comment()));
        documents.flush();
        return DocumentResponse.from(document);
    }

    public PageResponse<EventResponse> history(Long id, int page, int size, CurrentUser actor) {
        accessible(id, actor);
        var result = events.findByDocumentIdOrderByCreatedAtAscIdAsc(id, pageRequest(page, size, Sort.Direction.ASC));
        return PageResponse.from(result.map(EventResponse::from));
    }

    private Document accessible(Long id, CurrentUser actor) {
        var document = documents.findById(id).orElseThrow(DocumentService::notFound);
        var reviewer = document.getReviewer();
        if (!document.getOwner().getId().equals(actor.getId())
                && (reviewer == null || !reviewer.getId().equals(actor.getId()))) {
            throw notFound(); // Do not reveal the existence of someone else's document.
        }
        return document;
    }

    private void requireOwner(Document document, CurrentUser actor) {
        if (!document.getOwner().getId().equals(actor.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the owner can perform this operation");
        }
    }

    private void requireRole(CurrentUser actor, Role role) {
        if (actor.getRole() != role) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "This operation requires role " + role);
        }
    }

    private void checkVersion(Document document, Long expected) {
        if (!Objects.equals(document.getVersion(), expected)) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Document changed; fetch it again before retrying");
        }
    }

    private PageRequest pageRequest(int page, int size, Sort.Direction direction) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAGINATION", "page must be nonnegative and size must be between 1 and 100");
        }
        return PageRequest.of(page, size, Sort.by(direction, "createdAt", "id"));
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_FOUND", "Document not found");
    }
}
