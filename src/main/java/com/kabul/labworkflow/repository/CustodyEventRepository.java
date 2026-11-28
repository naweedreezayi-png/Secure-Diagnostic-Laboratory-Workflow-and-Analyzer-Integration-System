package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.CustodyEvent;
import com.kabul.labworkflow.domain.Specimen;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustodyEventRepository extends JpaRepository<CustodyEvent, Long> {
    List<CustodyEvent> findBySpecimenOrderByOccurredAtAsc(Specimen specimen);
}
