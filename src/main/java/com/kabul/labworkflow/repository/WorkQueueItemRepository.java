package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.WorkQueueItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WorkQueueItemRepository extends JpaRepository<WorkQueueItem, Long> {
    List<WorkQueueItem> findByQueueNameAndClaimedFalse(String queueName);
    Optional<WorkQueueItem> findBySpecimen_Barcode(String barcode);
}
