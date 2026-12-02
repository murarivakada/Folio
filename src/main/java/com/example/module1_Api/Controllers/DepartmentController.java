package com.example.module1_Api.Controllers;

import com.example.module1_Api.Execption.ResourceNotFoundExecption;
import com.example.module1_Api.Service.DepartmentService;
import com.example.module1_Api.dto.DepartmentDTO;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/departments")
public class DepartmentController {
   private final DepartmentService departmentService;

    public DepartmentController(DepartmentService departmentService) {
        this.departmentService = departmentService;
    }

    @GetMapping("/{departmentId}")
    public ResponseEntity<DepartmentDTO> getDepartmentById(
            @PathVariable("departmentId") Long departmentId) {
        Optional<DepartmentDTO> department = departmentService.getDepartmentById(departmentId);
        return department.map(ResponseEntity::ok).orElseThrow(() -> new ResourceNotFoundExecption(
                "Department with ID " + departmentId + " does not exist."));
    }
    @PostMapping
    public ResponseEntity<DepartmentDTO> createDepartment(@Valid @RequestBody DepartmentDTO departmentDTO) {
       DepartmentDTO saveddepartment=departmentService.setDepartment(departmentDTO);
       return new ResponseEntity<>(saveddepartment, HttpStatus.CREATED);
    }
    @GetMapping
    public ResponseEntity<List<DepartmentDTO>> getAllDepartments() {
        return ResponseEntity.ok(departmentService.getAllDepartments());
    }

    @PutMapping(path = "/{departmentId}")
    public ResponseEntity<DepartmentDTO> updateDepartment(
            @PathVariable("departmentId") Long departmentId,
            @Valid @RequestBody DepartmentDTO departmentDTO) {
        return ResponseEntity.ok(departmentService.updateDepartmentById(departmentId, departmentDTO));
    }
    @DeleteMapping(path = "/{departmentId}")
    public ResponseEntity<Boolean> deleteDepartment(@PathVariable Long departmentId) {
        boolean gotDeleted=departmentService.deleteDepartmentById(departmentId);
        if (gotDeleted) return ResponseEntity.ok(true);
        return ResponseEntity.notFound().build();
    }
    @PatchMapping(path = "/{departmentId}")
    public ResponseEntity<DepartmentDTO> updatePartialDepartmentById(
            @RequestBody Map<String, Object> updates,
            @PathVariable("departmentId") Long departmentId) {
        DepartmentDTO departmentDTO=departmentService.updatePartialDepartmentById(departmentId, updates);
        if(departmentDTO==null) return ResponseEntity.ok().build();
        return ResponseEntity.ok(departmentDTO);
    }
}
