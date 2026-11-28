package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.LabOrder;
import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.repository.LabOrderRepository;
import com.kabul.labworkflow.repository.ResultRepository;
import com.kabul.labworkflow.service.ResultVisibilityPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Patient portal: a PATIENT-role account may view only the released (or
 * amended) results of orders explicitly linked to their username via
 * {@link LabOrder#getPatientUsername()} - set by an administrator or
 * clinician when the order is created/updated. Visibility is delegated to
 * {@link ResultVisibilityPolicy}, the same rule the GraphQL, PDF, and FHIR
 * endpoints use (REQ-4.8.2), scoped further here to "and only this
 * patient's own orders".
 */
@RestController
@RequestMapping("/api/v1/patient-portal")
@RequiredArgsConstructor
public class PatientPortalController {

    private final LabOrderRepository labOrderRepository;
    private final ResultRepository resultRepository;

    @PreAuthorize("hasRole('PATIENT')")
    @GetMapping("/my-results")
    public List<Result> myResults() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return resultRepository.findBySpecimen_Order_PatientUsername(username).stream()
                .filter(ResultVisibilityPolicy::isVisible)
                .toList();
    }

    @PreAuthorize("hasRole('PATIENT')")
    @GetMapping("/my-orders")
    public List<LabOrder> myOrders() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return labOrderRepository.findByPatientUsername(username);
    }
}
