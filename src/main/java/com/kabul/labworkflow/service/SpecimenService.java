package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.CustodyEvent;
import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.exception.UnknownSpecimenOrOrderException;
import com.kabul.labworkflow.repository.CustodyEventRepository;
import com.kabul.labworkflow.repository.SpecimenRepository;
import com.kabul.labworkflow.security.Auditable;
import com.kabul.labworkflow.websocket.WorkflowEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Chain-of-custody scanning. Every barcode scan advances the specimen's
 * {@link WorkflowState} by exactly one step, enforced by
 * {@link WorkflowStateMachine} (REQ-4.2.2, REQ-4.2.3, REQ-4.5.4). Custody
 * history is queryable in full (REQ-4.2.4). Each scan is also broadcast
 * live over WebSocket so a work-queue dashboard updates immediately.
 */
@Service
@RequiredArgsConstructor
public class SpecimenService {

    private final SpecimenRepository specimenRepository;
    private final CustodyEventRepository custodyEventRepository;
    private final WorkflowStateMachine stateMachine;
    private final WorkQueueService workQueueService;
    private final WorkflowEventPublisher eventPublisher;

    @PreAuthorize("hasAnyRole('LAB_TECHNICIAN', 'ADMINISTRATOR')")
    @Auditable(action = "SCAN_SPECIMEN", targetType = "Specimen")
    @Transactional
    public Specimen scan(String barcode, WorkflowState targetStage, String location) {
        Specimen specimen = specimenRepository.findByBarcode(barcode)
                .orElseThrow(() -> new UnknownSpecimenOrOrderException("Unknown specimen barcode: " + barcode));

        // REQ-4.2.3 / REQ-4.5.4: reject an out-of-sequence or gapped scan.
        stateMachine.validateTransition(specimen.getState(), targetStage);

        String actor = SecurityContextHolder.getContext().getAuthentication().getName();
        custodyEventRepository.save(new CustodyEvent(specimen, targetStage, actor, location));
        specimen.setState(targetStage);
        specimenRepository.save(specimen);

        // Once a specimen is Received, it is eligible for work-queue routing.
        if (targetStage == WorkflowState.RECEIVED) {
            workQueueService.enqueue(specimen);
        }

        eventPublisher.specimenEvent(barcode, targetStage.name(), actor);
        return specimen;
    }

    /**
     * REQ-4.2.4: full custody history of a specimen, oldest first. Lab staff
     * only - it exposes who handled the specimen and where, internal detail
     * that clinicians/patients have no need for.
     */
    @PreAuthorize("hasAnyRole('LAB_TECHNICIAN', 'VERIFIER', 'ADMINISTRATOR', 'SECURITY_AUDITOR')")
    public List<CustodyEvent> custodyHistory(String barcode) {
        Specimen specimen = specimenRepository.findByBarcode(barcode)
                .orElseThrow(() -> new UnknownSpecimenOrOrderException("Unknown specimen barcode: " + barcode));
        return custodyEventRepository.findBySpecimenOrderByOccurredAtAsc(specimen);
    }
}
