package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.CustodyEvent;
import com.kabul.labworkflow.domain.Specimen;
import com.kabul.labworkflow.service.SpecimenService;
import com.kabul.labworkflow.web.dto.ScanRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Secure REST resource for specimen scanning and custody history
 * (REQ-4.2.2 - REQ-4.2.4).
 */
@RestController
@RequestMapping("/api/v1/specimens")
@RequiredArgsConstructor
public class SpecimenController {

    private final SpecimenService specimenService;

    @PostMapping("/{barcode}/scan")
    public Specimen scan(@PathVariable String barcode, @Valid @RequestBody ScanRequest request) {
        return specimenService.scan(barcode, request.targetStage(), request.location());
    }

    @GetMapping("/{barcode}/custody-history")
    public List<CustodyEvent> custodyHistory(@PathVariable String barcode) {
        return specimenService.custodyHistory(barcode);
    }
}
