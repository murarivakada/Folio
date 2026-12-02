package com.example.module1_Api.document.persistence;

import com.example.module1_Api.document.domain.ApprovalEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

// Append and read only: no update or delete operation is exposed.
public interface ApprovalEventRepository extends Repository<ApprovalEvent, Long> {
    ApprovalEvent save(ApprovalEvent event);
    Page<ApprovalEvent> findByDocumentIdOrderByCreatedAtAscIdAsc(Long documentId, Pageable pageable);
}
