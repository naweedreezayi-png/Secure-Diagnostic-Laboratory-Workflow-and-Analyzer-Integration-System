package com.kabul.labworkflow.web;

import com.kabul.labworkflow.service.AnalyticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Analytics dashboard endpoints: average turnaround time, QC failure
 * rate, per-analyzer workload, and live queue depths. Restricted to
 * roles with an operational or oversight need to see lab-wide metrics.
 */
@RestController
@RequestMapping("/api/v1/analytics")
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @PreAuthorize("hasAnyRole('ADMINISTRATOR', 'VERIFIER', 'SECURITY_AUDITOR')")
    @GetMapping("/summary")
    public AnalyticsService.AnalyticsSummary summary() {
        return analyticsService.summary();
    }

    @PreAuthorize("hasAnyRole('ADMINISTRATOR', 'VERIFIER', 'LAB_TECHNICIAN')")
    @GetMapping("/queue-depths")
    public Map<String, Long> queueDepths() {
        return analyticsService.queueDepthsByName();
    }
}
