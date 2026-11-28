package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.LabOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LabOrderRepository extends JpaRepository<LabOrder, Long> {
    Optional<LabOrder> findByOrderNumber(String orderNumber);
    boolean existsByTestDefinition_TestCode(String testCode);
    List<LabOrder> findByPatientUsername(String patientUsername);
}
