package com.kabul.labworkflow.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * An immutable, historical snapshot of a {@link Result}'s value. A new row
 * is appended every time a released result is corrected; existing rows are
 * never updated or deleted (REQ-4.6.2). {@link #versionNumber} 1 is always
 * the originally released value.
 */
@Entity
@Table(name = "result_version")
@Getter
@Setter
@NoArgsConstructor
public class ResultVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // @JsonIgnore breaks the Result <-> ResultVersion cycle - see the same
    // note on CustodyEvent.specimen.
    @JsonIgnore
    @ManyToOne(optional = false)
    private Result result;

    @Column(nullable = false)
    private int versionNumber;

    @Column(name = "result_value", nullable = false)
    private String value;

    /** Mandatory justification for any version beyond the first (REQ-4.6.1). */
    private String reason;

    /** Base64 RSA signature over the correction action, for non-repudiation. */
    @Column(length = 512)
    private String signature;

    @Column(nullable = false)
    private String recordedByUsername;

    @Column(nullable = false)
    private Instant recordedAt;

    public ResultVersion(Result result, int versionNumber, String value, String reason, String recordedByUsername) {
        this.result = result;
        this.versionNumber = versionNumber;
        this.value = value;
        this.reason = reason;
        this.recordedByUsername = recordedByUsername;
        this.recordedAt = Instant.now();
    }
}
