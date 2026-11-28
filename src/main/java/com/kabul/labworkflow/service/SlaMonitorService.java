package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Notification;
import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.repository.NotificationRepository;
import com.kabul.labworkflow.repository.SpecimenRepository;
import com.kabul.labworkflow.websocket.WorkflowEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Periodically scans for specimens that have been sitting in a
 * non-terminal workflow stage longer than their ordered test's
 * turnaround-time target (SRS 5.1 performance requirements /
 * {@code turnaroundTargetMinutes} on {@link com.kabul.labworkflow.domain.TestDefinition}),
 * and raises a {@link Notification} - pushed live over WebSocket and also
 * persisted so it is visible to anyone who reconnects later.
 * <p>
 * Runs on a fixed delay (default 60s, {@code app.sla.check-interval-ms}),
 * which is simple and adequate for a course demo; a production system
 * with a large specimen volume would instead index and query only
 * specimens updated since the last scan.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SlaMonitorService {

    private static final Set<WorkflowState> TERMINAL_STATES =
            Set.of(WorkflowState.RELEASED, WorkflowState.AMENDED);

    private final SpecimenRepository specimenRepository;
    private final NotificationRepository notificationRepository;
    private final WorkflowEventPublisher eventPublisher;

    @Scheduled(fixedDelayString = "${app.sla.check-interval-ms:60000}")
    @Transactional
    public void checkForBreaches() {
        List<Specimen> specimens = specimenRepository.findAll();
        Instant now = Instant.now();

        for (Specimen specimen : specimens) {
            if (TERMINAL_STATES.contains(specimen.getState())) {
                continue;
            }
            int targetMinutes = specimen.getOrder().getTestDefinition().getTurnaroundTargetMinutes();
            long elapsedMinutes = Duration.between(specimen.getCreatedAt(), now).toMinutes();

            if (elapsedMinutes > targetMinutes) {
                boolean alreadyFlagged = notificationRepository
                        .existsByRelatedSpecimenBarcodeAndCategoryAndAcknowledgedFalse(
                                specimen.getBarcode(), "SLA_BREACH");
                if (!alreadyFlagged) {
                    String message = "Specimen " + specimen.getBarcode() + " has been in stage "
                            + specimen.getState() + " for " + elapsedMinutes + " min, exceeding the "
                            + targetMinutes + " min target for test "
                            + specimen.getOrder().getTestDefinition().getTestCode() + ".";
                    Notification notification = new Notification(
                            "WARNING", "SLA_BREACH", message, specimen.getBarcode(), "VERIFIER");
                    notificationRepository.save(notification);
                    eventPublisher.notification("WARNING", "SLA_BREACH", message, specimen.getBarcode());
                    log.warn(message);
                }
            }
        }
    }
}
