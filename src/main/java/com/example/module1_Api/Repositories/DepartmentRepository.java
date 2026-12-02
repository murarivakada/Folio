package com.example.module1_Api.Repositories;

import com.example.module1_Api.entities.DepartmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepartmentRepository  extends JpaRepository<DepartmentEntity, Long> {
}
