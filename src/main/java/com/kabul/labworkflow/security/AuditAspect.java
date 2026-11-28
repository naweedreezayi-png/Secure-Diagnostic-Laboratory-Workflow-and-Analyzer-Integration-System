package com.kabul.labworkflow.security;

import com.kabul.labworkflow.service.AuditService;
import io.micrometer.tracing.Tracer;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Cross-cutting audit logging for every {@link Auditable} service method.
 * Writes exactly one append-only audit entry per invocation, whether the
 * call succeeds, is denied by Spring Security, or fails validation
 * (REQ-4.7.1, REQ-4.7.2). This guarantees audit coverage independent of
 * any single controller remembering to log manually.
 */
@Aspect
@Component
@RequiredArgsConstructor
public class AuditAspect {

    private final AuditService auditService;
    private final Tracer tracer;

    @Around("@annotation(auditable)")
    public Object audit(ProceedingJoinPoint joinPoint, Auditable auditable) throws Throwable {
        String actor = currentUsername();
        String targetId = firstArgAsString(joinPoint.getArgs());
        String traceId = tracer.currentSpan() != null
                ? tracer.currentSpan().context().traceId()
                : "n/a";
        try {
            Object result = joinPoint.proceed();
            auditService.record(actor, auditable.action(), auditable.targetType(), targetId,
                    true, null, String.valueOf(result), traceId);
            return result;
        } catch (AccessDeniedException denied) {
            auditService.record(actor, auditable.action(), auditable.targetType(), targetId,
                    false, null, "ACCESS_DENIED: " + denied.getMessage(), traceId);
            throw denied;
        } catch (Exception ex) {
            auditService.record(actor, auditable.action(), auditable.targetType(), targetId,
                    false, null, "ERROR: " + ex.getMessage(), traceId);
            throw ex;
        }
    }

    private String currentUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null ? authentication.getName() : "anonymous";
    }

    private String firstArgAsString(Object[] args) {
        if (args == null || args.length == 0 || args[0] == null) {
            return null;
        }
        return String.valueOf(args[0]);
    }
}
