package com.kabul.labworkflow.domain;

/**
 * User roles, per SRS section 2.3 (User Classes and Characteristics).
 * Ordinal order roughly reflects increasing privilege for readability only;
 * actual authorization checks are explicit, never ordinal-based.
 */
public enum Role {
    CLINICIAN,          // places orders, views released results only
    LAB_TECHNICIAN,     // collects/scans specimens, operates analyzers
    VERIFIER,           // lab supervisor: verifies/releases/corrects results
    ADMINISTRATOR,      // manages test catalog, users, analyzer configuration
    SECURITY_AUDITOR,   // read-only access to the audit log
    PATIENT             // patient portal: read-only access to own released results
}
