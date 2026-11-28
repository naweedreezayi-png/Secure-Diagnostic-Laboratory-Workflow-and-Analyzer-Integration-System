package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.service.VerificationService;
import com.kabul.labworkflow.web.dto.RejectResultRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** Secure REST resource for result verification and release (REQ-4.5.*). */
@RestController
@RequestMapping("/api/v1/results")
@RequiredArgsConstructor
public class VerificationController {

    private final VerificationService verificationService;

    @PostMapping("/{resultId}/verify")
    public Result verify(@PathVariable Long resultId) {
        return verificationService.verify(resultId);
    }

    @PostMapping("/{resultId}/release")
    public Result release(@PathVariable Long resultId) {
        return verificationService.release(resultId);
    }

    @PostMapping("/{resultId}/reject")
    public Result reject(@PathVariable Long resultId, @Valid @RequestBody RejectResultRequest request) {
        return verificationService.reject(resultId, request.reason());
    }

    @PostMapping("/{resultId}/requeue")
    public VerificationService.RequeueOutcome requeue(@PathVariable Long resultId) {
        return verificationService.requeue(resultId);
    }
}
