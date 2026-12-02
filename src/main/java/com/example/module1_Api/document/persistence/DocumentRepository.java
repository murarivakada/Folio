package com.example.module1_Api.document.persistence;

import com.example.module1_Api.document.domain.Document;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.example.module1_Api.document.domain.DocumentStatus;

public interface DocumentRepository extends JpaRepository<Document, Long> {
    @Query("""
            select d from Document d
            where (d.owner.id = :userId or d.reviewer.id = :userId)
            and (:status is null or d.status = :status)
            """)
    Page<Document> findAccessible(Long userId, DocumentStatus status, Pageable pageable);
}
