package com.example.module1_Api.document.api;

import com.example.module1_Api.document.api.DocumentContracts.*;
import com.example.module1_Api.document.application.DocumentService;
import com.example.module1_Api.document.domain.DocumentStatus;
import com.example.module1_Api.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {
    private final DocumentService documents;

    public DocumentController(DocumentService documents) { this.documents = documents; }

    @PostMapping
    public ResponseEntity<DocumentResponse> create(@Valid @RequestBody CreateDocument request,
                                                  @AuthenticationPrincipal CurrentUser actor) {
        var response = documents.create(request, actor);
        return ResponseEntity.created(URI.create("/api/v1/documents/" + response.id())).body(response);
    }

    @GetMapping("/{id}")
    public DocumentResponse get(@PathVariable Long id, @AuthenticationPrincipal CurrentUser actor) {
        return documents.get(id, actor);
    }

    @GetMapping
    public PageResponse<DocumentResponse> list(@RequestParam(required = false) DocumentStatus status,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size,
                                               @AuthenticationPrincipal CurrentUser actor) {
        return documents.list(status, page, size, actor);
    }

    @PutMapping("/{id}")
    public DocumentResponse update(@PathVariable Long id, @Valid @RequestBody UpdateDocument request,
                                   @AuthenticationPrincipal CurrentUser actor) {
        return documents.update(id, request, actor);
    }

    @PostMapping("/{id}/submit")
    public DocumentResponse submit(@PathVariable Long id, @Valid @RequestBody SubmitDocument request,
                                   @AuthenticationPrincipal CurrentUser actor) {
        return documents.submit(id, request, actor);
    }

    @PostMapping("/{id}/decision")
    public DocumentResponse decide(@PathVariable Long id, @Valid @RequestBody DecideDocument request,
                                   @AuthenticationPrincipal CurrentUser actor) {
        return documents.decide(id, request, actor);
    }

    @GetMapping("/{id}/history")
    public PageResponse<EventResponse> history(@PathVariable Long id,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size,
                                               @AuthenticationPrincipal CurrentUser actor) {
        return documents.history(id, page, size, actor);
    }
}
