package com.kabul.labworkflow.websocket;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * Thin wrapper around {@link SimpMessagingTemplate} used by the service
 * layer to push live updates to connected dashboards, so users see specimen
 * and result state changes immediately instead of polling.
 */
@Component
@RequiredArgsConstructor
public class WorkflowEventPublisher {

    private final SimpMessagingTemplate messagingTemplate;

    public void specimenEvent(String barcode, String stage, String actor) {
        messagingTemplate.convertAndSend("/topic/work-queue", Map.of(
                "barcode", barcode,
                "stage", stage,
                "actor", actor,
                "at", Instant.now().toString()));
    }

    public void resultEvent(Long resultId, String state, String barcode) {
        messagingTemplate.convertAndSend("/topic/results", Map.of(
                "resultId", resultId,
                "state", state,
                "barcode", barcode,
                "at", Instant.now().toString()));
    }

    public void notification(String severity, String category, String message, String barcode) {
        messagingTemplate.convertAndSend("/topic/notifications", Map.of(
                "severity", severity,
                "category", category,
                "message", message,
                "barcode", barcode == null ? "" : barcode,
                "at", Instant.now().toString()));
    }
}
