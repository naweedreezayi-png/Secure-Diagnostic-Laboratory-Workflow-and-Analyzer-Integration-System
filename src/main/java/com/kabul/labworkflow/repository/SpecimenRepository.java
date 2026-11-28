package com.kabul.labworkflow.repository;

import com.kabul.labworkflow.domain.Specimen;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SpecimenRepository extends JpaRepository<Specimen, Long> {
    Optional<Specimen> findByBarcode(String barcode);
}
