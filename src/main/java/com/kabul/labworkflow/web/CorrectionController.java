package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.ResultVersion;
import com.kabul.labworkflow.service.CorrectionService;
import com.kabul.labworkflow.web.dto.CorrectionRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Secure REST resource for versioned result correction (REQ-4.6.*). */
@RestController
@RequestMapping("/api/v1/results")
@RequiredArgsConstructor
public class CorrectionController {

    private final CorrectionService correctionService;

    @PostMapping("/{resultId}/correct")
    public Result correct(@PathVariable Long resultId, @Valid @RequestBody CorrectionRequest request) {
        return correctionService.correct(resultId, request.newValue(), request.reason());
    }

    @GetMapping("/{resultId}/history")
    public List<ResultVersion> history(@PathVariable Long resultId) {
        return correctionService.history(resultId);
    }
}
