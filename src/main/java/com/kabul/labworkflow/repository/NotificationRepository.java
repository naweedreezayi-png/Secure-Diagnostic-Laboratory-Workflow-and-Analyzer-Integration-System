package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    Page<Notification> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<Notification> findByAcknowledgedFalseOrderByCreatedAtDesc(Pageable pageable);
    boolean existsByRelatedSpecimenBarcodeAndCategoryAndAcknowledgedFalse(String barcode, String category);
}
