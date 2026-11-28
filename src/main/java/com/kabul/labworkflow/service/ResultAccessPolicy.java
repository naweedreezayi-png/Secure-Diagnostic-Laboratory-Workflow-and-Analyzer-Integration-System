package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;

/**
 * Object-level authorization for single-result read endpoints (PDF
 * report, FHIR export, GraphQL). {@link ResultVisibilityPolicy} only
 * answers "is this result in a state that may ever be shown to someone
 * outside the lab" - it says nothing about *which* outside person. Without
 * this additional check, any authenticated CLINICIAN or PATIENT could
 * request {@code /api/v1/results/{id}/report.pdf} (or the FHIR/GraphQL
 * equivalent) for an arbitrary id and read a stranger's lab result -
 * a textbook Broken Object Level Authorization / IDOR vulnerability
 * (OWASP API Security Top 10, #1: API1:2023), and exactly the class of
 * bug an access-control attack test specifically looks for.
 * <p>
 * Access rules:
 * <ul>
 *   <li>Lab staff (LAB_TECHNICIAN, VERIFIER, ADMINISTRATOR, SECURITY_AUDITOR) -
 *       any visible result, matching {@link com.kabul.labworkflow.web.ResultsController}.</li>
 *   <li>PATIENT - only a result whose order is linked to their username
 *       ({@code LabOrder.patientUsername}), matching
 *       {@link com.kabul.labworkflow.web.PatientPortalController}.</li>
 *   <li>CLINICIAN - only a result for an order they themselves placed
 *       ({@code LabOrder.orderingClinician} equals their username).</li>
 * </ul>
 * Every branch funnels through the same "looks like not found" exception
 * as an invisible result (see {@link ResultVisibilityPolicy}), so a denied
 * request never reveals whether the id exists at all, let alone who it
 * belongs to.
 */
public final class ResultAccessPolicy {

    private static final Logger log = LoggerFactory.getLogger(ResultAccessPolicy.class);

    private static final Set<String> LAB_STAFF_AUTHORITIES = Set.of(
            "ROLE_LAB_TECHNICIAN", "ROLE_VERIFIER", "ROLE_ADMINISTRATOR", "ROLE_SECURITY_AUDITOR");

    private ResultAccessPolicy() {
    }

    public static boolean isAccessible(Result result) {
        if (!ResultVisibilityPolicy.isVisible(result)) {
            return false;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        boolean isLabStaff = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(LAB_STAFF_AUTHORITIES::contains);
        if (isLabStaff) {
            return true;
        }

        String username = auth.getName();
        String patientUsername = result.getSpecimen().getOrder().getPatientUsername();
        String orderingClinician = result.getSpecimen().getOrder().getOrderingClinician();

        boolean ownedByPatient = patientUsername != null && username.equals(patientUsername);
        boolean ownedByClinician = orderingClinician != null && username.equals(orderingClinician);
        boolean accessible = ownedByPatient || ownedByClinician;

        if (!accessible) {
            log.warn("Blocked access attempt: user '{}' requested result id={} belonging to another party "
                            + "(order patientUsername={}, orderingClinician={}) - possible IDOR probe.",
                    username, result.getId(), patientUsername, orderingClinician);
        }
        return accessible;
    }

    /** Throws (as "not found") unless {@link #isAccessible} is true. */
    public static void requireAccessible(Result result) {
        if (result == null || !isAccessible(result)) {
            throw new UnknownSpecimenOrOrderException("No visible result for that id.");
        }
    }
}
