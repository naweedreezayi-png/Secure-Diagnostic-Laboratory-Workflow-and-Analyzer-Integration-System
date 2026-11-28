package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.TestDefinition;
import com.kabul.labworkflow.service.TestCatalogService;
import com.kabul.labworkflow.web.dto.CreateTestRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Secure REST resource for test catalog administration (REQ-4.1.*). */
@RestController
@RequestMapping("/api/v1/catalog")
@RequiredArgsConstructor
public class TestCatalogController {

    private final TestCatalogService testCatalogService;

    @PostMapping
    public ResponseEntity<TestDefinition> create(@Valid @RequestBody CreateTestRequest request) {
        TestDefinition created = testCatalogService.createTest(
                request.testCode(), request.testName(), request.specimenType(),
                request.referenceRangeLow(), request.referenceRangeHigh(),
                request.unit(), request.turnaroundTargetMinutes());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/{testCode}")
    public ResponseEntity<Void> deactivate(@PathVariable String testCode) {
        testCatalogService.deactivateTest(testCode);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    public List<TestDefinition> list() {
        return testCatalogService.listActive();
    }
}
