package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.LabOrder;
import com.kabul.labworkflow.domain.Role;
import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.domain.TestDefinition;
import com.kabul.labworkflow.repository.LabOrderRepository;
import com.kabul.labworkflow.repository.SpecimenRepository;
import com.kabul.labworkflow.repository.TestDefinitionRepository;
import com.kabul.labworkflow.repository.UserRepository;
import com.kabul.labworkflow.security.Auditable;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Order intake and specimen barcode generation. Implements REQ-4.2.1 and
 * the "Clinician submits an order" stimulus/response sequence (SRS 4.2.2).
 */
@Service
@RequiredArgsConstructor
public class OrderService {

    private final LabOrderRepository labOrderRepository;
    private final TestDefinitionRepository testDefinitionRepository;
    private final SpecimenRepository specimenRepository;
    private final UserRepository userRepository;

    @PreAuthorize("hasAnyRole('CLINICIAN', 'ADMINISTRATOR')")
    @Auditable(action = "CREATE_ORDER", targetType = "LabOrder")
    @Transactional
    public Specimen placeOrder(String patientReference, String orderingClinician, String testCode,
                                String patientUsername) {
        TestDefinition definition = testDefinitionRepository.findByTestCode(testCode)
                .filter(TestDefinition::isActive)
                .orElseThrow(() -> new IllegalArgumentException("Unknown or inactive test code: " + testCode));

        // Ordering identity comes from the authenticated session, NOT from the
        // request body: otherwise any clinician could place orders in another
        // clinician's name (impersonation), and the per-result ownership check
        // (ResultAccessPolicy) would have nothing trustworthy to compare against.
        // Only an administrator may place an order on behalf of someone else.
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMINISTRATOR"));
        String effectiveClinician = (isAdmin && orderingClinician != null && !orderingClinician.isBlank())
                ? orderingClinician
                : auth.getName();

        // The patient link decides whose portal will show this order's results, so
        // it must point at a real, active PATIENT account. Otherwise a clinician
        // could attach orders to any username (spamming someone's portal, or
        // probing which usernames exist).
        if (patientUsername != null && !patientUsername.isBlank()) {
            boolean validPatient = userRepository.findByUsername(patientUsername)
                    .map(u -> u.getRole() == Role.PATIENT && u.isEnabled())
                    .orElse(false);
            if (!validPatient) {
                throw new IllegalArgumentException("patientUsername must be an existing patient account.");
            }
        }

        String orderNumber = "ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        LabOrder order = new LabOrder(orderNumber, patientReference, effectiveClinician, definition);
        if (patientUsername != null && !patientUsername.isBlank()) {
            order.setPatientUsername(patientUsername);
        }
        labOrderRepository.save(order);

        // REQ-4.2.1: generate a unique, scannable barcode for the specimen.
        String barcode = "SPX-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase();
        Specimen specimen = new Specimen(barcode, order);
        return specimenRepository.save(specimen);
    }
}
