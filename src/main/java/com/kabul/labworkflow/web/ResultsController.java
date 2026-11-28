package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.repository.ResultRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Paginated result listing, primarily for the verifier's work list (e.g.
 * "show me everything pending verification") and general dashboards. This
 * exposes internal-state results (unlike the GraphQL result view, which
 * only ever shows verified/released/amended results per REQ-4.8.2) so it
 * is restricted to lab staff roles, never to CLINICIAN or PATIENT.
 */
@RestController
@RequestMapping("/api/v1/results")
@RequiredArgsConstructor
public class ResultsController {

    private final ResultRepository resultRepository;

    @PreAuthorize("hasAnyRole('LAB_TECHNICIAN', 'VERIFIER', 'ADMINISTRATOR', 'SECURITY_AUDITOR')")
    @GetMapping
    public Page<Result> list(
            @RequestParam(required = false) WorkflowState state,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return state != null
                ? resultRepository.findByStateOrderByCreatedAtDesc(state, pageable)
                : resultRepository.findAllByOrderByCreatedAtDesc(pageable);
    }
}
