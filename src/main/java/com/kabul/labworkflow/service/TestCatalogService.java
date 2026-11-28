package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.TestDefinition;
import com.kabul.labworkflow.exception.DuplicateTestCodeException;
import com.kabul.labworkflow.exception.TestCodeInUseException;
import com.kabul.labworkflow.repository.LabOrderRepository;
import com.kabul.labworkflow.repository.TestDefinitionRepository;
import com.kabul.labworkflow.security.Auditable;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Test catalog management. Implements REQ-4.1.1 - REQ-4.1.3.
 * Only an Administrator may modify the catalog (SRS 5.5, REQ-4.1.1).
 */
@Service
@RequiredArgsConstructor
public class TestCatalogService {

    private final TestDefinitionRepository testDefinitionRepository;
    private final LabOrderRepository labOrderRepository;

    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Auditable(action = "CREATE_TEST_DEFINITION", targetType = "TestDefinition")
    @Transactional
    public TestDefinition createTest(String testCode, String testName, String specimenType,
                                      String refLow, String refHigh, String unit, int turnaroundMinutes) {
        if (testDefinitionRepository.existsByTestCode(testCode)) {
            throw new DuplicateTestCodeException("Test code already exists: " + testCode);
        }
        TestDefinition definition = new TestDefinition(testCode, testName, specimenType,
                refLow, refHigh, unit, turnaroundMinutes);
        return testDefinitionRepository.save(definition);
    }

    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Auditable(action = "DEACTIVATE_TEST_DEFINITION", targetType = "TestDefinition")
    @Transactional
    public void deactivateTest(String testCode) {
        TestDefinition definition = testDefinitionRepository.findByTestCode(testCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown test code: " + testCode));
        if (labOrderRepository.existsByTestDefinition_TestCode(testCode)) {
            throw new TestCodeInUseException(
                    "Cannot deactivate " + testCode + ": referenced by an existing order.");
        }
        definition.setActive(false);
        testDefinitionRepository.save(definition);
    }

    public List<TestDefinition> listActive() {
        return testDefinitionRepository.findAll().stream().filter(TestDefinition::isActive).toList();
    }
}
