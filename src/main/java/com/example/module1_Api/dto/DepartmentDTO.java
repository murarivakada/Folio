package com.example.module1_Api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class DepartmentDTO {
    private Long id;

    @NotBlank(message = "Department title is required")
    @Size(min = 2, max = 100, message = "Title must contain between 2 and 100 characters")
    private String title;

    @NotNull(message = "Active status is required")
    private Boolean isActive;

    private LocalDateTime createdAt;
}
