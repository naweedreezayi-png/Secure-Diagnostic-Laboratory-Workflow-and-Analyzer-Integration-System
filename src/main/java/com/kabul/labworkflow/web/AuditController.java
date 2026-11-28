package com.kabul.labworkflow.web;

import com.kabul.labworkflow.domain.AuditLogEntry;
import com.kabul.labworkflow.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

/**
 * Secure REST resource for audit-log review (REQ-4.7.4). Restricted to the
 * Security Auditor / Administrator roles inside {@link AuditService}, not
 * merely at the controller layer - see SecurityConfig comment on
 * defense-in-depth via server-side, not client-side, enforcement.
 * <p>
 * Paginated (default page size 20, capped at 100) so a growing audit log
 * can never be pulled back in a single unbounded response.
 */
@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditService auditService;

    @GetMapping
    public Page<AuditLogEntry> search(
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String targetId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int cappedSize = Math.min(size, 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.max(cappedSize, 1), Sort.unsorted());
        return auditService.search(actor, from, to, targetId, pageable);
    }
}
