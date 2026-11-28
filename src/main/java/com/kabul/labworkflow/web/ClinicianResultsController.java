package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.repository.ResultRepository;
import com.kabul.labworkflow.service.ResultAccessPolicy;
import com.kabul.labworkflow.web.dto.ClinicianResultView;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;

/**
 * The clinician's results page: the verified/released/amended results of the orders the
 * logged-in clinician placed. Everything goes through {@link ResultAccessPolicy}, the same
 * object-level rule GraphQL, PDF and FHIR use, so a clinician never sees another clinician's
 * results or anything that is not yet verified. An administrator sees all visible results.
 */
@RestController
@RequestMapping("/api/v1/clinician")
@RequiredArgsConstructor
public class ClinicianResultsController {

    private final ResultRepository resultRepository;

    @PreAuthorize("hasAnyRole('CLINICIAN', 'ADMINISTRATOR')")
    @GetMapping("/my-results")
    public List<ClinicianResultView> myResults() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean administrator = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMINISTRATOR".equals(a.getAuthority()));
        List<Result> candidates = administrator
                ? resultRepository.findAll()
                : resultRepository.findBySpecimen_Order_OrderingClinician(authentication.getName());
        return candidates.stream()
                .filter(ResultAccessPolicy::isAccessible)
                .sorted(Comparator.comparing(Result::getCreatedAt).reversed())
                .map(ClinicianResultView::of)
                .toList();
    }
}
