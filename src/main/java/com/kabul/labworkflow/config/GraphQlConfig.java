package com.kabul.labworkflow.config;

import graphql.analysis.MaxQueryComplexityInstrumentation;
import graphql.analysis.MaxQueryDepthInstrumentation;
import graphql.execution.instrumentation.Instrumentation;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Query-cost limits for the GraphQL result API (REQ-4.8.3).
 * <ul>
 *   <li><b>Depth</b> - rejects absurdly nested queries.</li>
 *   <li><b>Complexity</b> - counts every selected field, aliases included.
 *       This is what stops "alias batching": one HTTP request carrying
 *       hundreds of aliased lookups
 *       ({@code a1: result(id:1){..} a2: result(id:2){..} ...}) would
 *       otherwise bypass the per-request rate limit and let an attacker probe
 *       or hammer the server at hundreds of times the allowed rate. A normal
 *       full result view costs roughly 20; the limit leaves room for a few
 *       legitimate lookups per request and nothing more.</li>
 * </ul>
 * Schema introspection (mapping the whole API with {@code __schema}) is
 * switched off in application.yml.
 */
@Configuration
public class GraphQlConfig {

    private static final int MAX_QUERY_DEPTH = 10;
    private static final int MAX_QUERY_COMPLEXITY = 100;

    @Bean
    public Instrumentation maxQueryDepthInstrumentation() {
        return new MaxQueryDepthInstrumentation(MAX_QUERY_DEPTH);
    }

    @Bean
    public Instrumentation maxQueryComplexityInstrumentation() {
        return new MaxQueryComplexityInstrumentation(MAX_QUERY_COMPLEXITY);
    }
}
