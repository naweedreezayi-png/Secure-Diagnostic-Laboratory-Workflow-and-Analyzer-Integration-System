package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.WorkflowState;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ResultRepository extends JpaRepository<Result, Long> {
    Optional<Result> findBySpecimen_Barcode(String barcode);
    List<Result> findBySpecimen_Order_OrderNumber(String orderNumber);
    List<Result> findBySpecimen_Order_PatientUsername(String patientUsername);
    List<Result> findBySpecimen_Order_OrderingClinician(String orderingClinician);

    /** Paginated listing used by the dashboard/work-queue views. */
    Page<Result> findByStateOrderByCreatedAtDesc(WorkflowState state, Pageable pageable);
    Page<Result> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByState(WorkflowState state);
}
