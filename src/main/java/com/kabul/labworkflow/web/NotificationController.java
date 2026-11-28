package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.Notification;
import com.kabul.labworkflow.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Read access to in-app notifications (SLA breaches, QC failures, etc.)
 * raised by {@link com.kabul.labworkflow.service.SlaMonitorService} and
 * other services. Live delivery is over WebSocket
 * ({@code /topic/notifications}); this REST resource is for anyone who
 * was offline when the notification was raised, or wants the history.
 * <p>
 * Notification text references internal operational details (specimen
 * barcodes, workflow stages, QC failure reasons), so - mirroring
 * {@link ResultsController}'s rationale - this is restricted to lab
 * staff roles, never to CLINICIAN or PATIENT.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationRepository notificationRepository;

    @PreAuthorize("hasAnyRole('LAB_TECHNICIAN', 'VERIFIER', 'ADMINISTRATOR', 'SECURITY_AUDITOR')")
    @GetMapping
    public Page<Notification> list(
            @RequestParam(defaultValue = "false") boolean unacknowledgedOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return unacknowledgedOnly
                ? notificationRepository.findByAcknowledgedFalseOrderByCreatedAtDesc(pageable)
                : notificationRepository.findAllByOrderByCreatedAtDesc(pageable);
    }

    @PreAuthorize("hasAnyRole('LAB_TECHNICIAN', 'VERIFIER', 'ADMINISTRATOR', 'SECURITY_AUDITOR')")
    @PostMapping("/{id}/acknowledge")
    public ResponseEntity<Notification> acknowledge(@PathVariable Long id) {
        return notificationRepository.findById(id)
                .map(n -> {
                    n.setAcknowledged(true);
                    return ResponseEntity.ok(notificationRepository.save(n));
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
