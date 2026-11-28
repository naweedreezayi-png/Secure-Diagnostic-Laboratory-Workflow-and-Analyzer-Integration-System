package com.kabul.labworkflow.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a service method as a "sensitive action" whose invocation - whether
 * it succeeds or is denied/throws - must be written to the audit log
 * (REQ-4.7.2). Picked up by {@link AuditAspect}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Auditable {
    /** Short action name recorded in the audit log, e.g. "VERIFY_RESULT". */
    String action();

    /** Logical type of the entity being acted on, e.g. "Result". */
    String targetType() default "";
}
