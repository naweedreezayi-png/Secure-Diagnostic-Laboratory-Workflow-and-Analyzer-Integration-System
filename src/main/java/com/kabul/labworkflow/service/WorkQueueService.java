package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.domain.WorkQueueItem;
import com.kabul.labworkflow.repository.WorkQueueItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Routes a received specimen to the work queue matching its ordered test's
 * specimen type (REQ-4.3.1). A simple, deterministic mapping is used for
 * the course demo; a production system might instead route by instrument
 * capability/load.
 */
@Service
@RequiredArgsConstructor
public class WorkQueueService {

    private final WorkQueueItemRepository workQueueItemRepository;

    @Transactional
    public WorkQueueItem enqueue(Specimen specimen) {
        String queueName = resolveQueueName(specimen.getOrder().getTestDefinition().getSpecimenType());
        WorkQueueItem item = new WorkQueueItem(specimen, queueName);
        return workQueueItemRepository.save(item);
    }

    public List<WorkQueueItem> pending(String queueName) {
        return workQueueItemRepository.findByQueueNameAndClaimedFalse(queueName);
    }

    @Transactional
    public void claim(String barcode, String analyzerId) {
        workQueueItemRepository.findBySpecimen_Barcode(barcode).ifPresent(item -> {
            item.setClaimed(true);
            item.setClaimedByAnalyzerId(analyzerId);
            workQueueItemRepository.save(item);
        });
    }

    private String resolveQueueName(String specimenType) {
        return switch (specimenType.toUpperCase()) {
            case "BLOOD", "SERUM", "PLASMA" -> "CHEMISTRY";
            case "WHOLE_BLOOD" -> "HEMATOLOGY";
            case "URINE" -> "UROANALYSIS";
            case "SWAB", "TISSUE" -> "MICROBIOLOGY";
            default -> "MANUAL_BENCH";
        };
    }
}
