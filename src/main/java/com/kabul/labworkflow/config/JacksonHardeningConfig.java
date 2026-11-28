package com.kabul.labworkflow.config;

import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Configuration;

/**
 * Tightens JSON parsing limits against "JSON bomb" denial-of-service
 * payloads (extremely deep nesting that overflows the stack, or enormous
 * strings/numbers that exhaust memory/CPU).
 * <p>
 * Jackson's defaults are generous (e.g. 20 million characters per string,
 * nesting depth 1000). Every request body this API legitimately accepts is
 * a tiny flat object, so far smaller limits lose nothing and make
 * oversized-input attacks fail fast with a 400 before they cost anything.
 * <p>
 * Applied to the single shared, auto-configured {@link ObjectMapper} that
 * Spring MVC uses to read request bodies.
 */
@Configuration
public class JacksonHardeningConfig {

    public JacksonHardeningConfig(ObjectMapper objectMapper) {
        objectMapper.getFactory().setStreamReadConstraints(StreamReadConstraints.builder()
                .maxNestingDepth(32)
                .maxStringLength(20_000)
                .maxNumberLength(50)
                .maxDocumentLength(200_000)
                .build());
    }
}
