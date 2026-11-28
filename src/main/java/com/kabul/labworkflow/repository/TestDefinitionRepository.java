package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.TestDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TestDefinitionRepository extends JpaRepository<TestDefinition, Long> {
    Optional<TestDefinition> findByTestCode(String testCode);
    boolean existsByTestCode(String testCode);
}
