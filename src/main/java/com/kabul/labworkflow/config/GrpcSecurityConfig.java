package com.kabul.labworkflow.config;

import com.kabul.labworkflow.grpc.AnalyzerAuthInterceptor;
import io.grpc.ServerInterceptor;
import net.devh.boot.grpc.server.interceptor.GrpcGlobalServerInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * Registers {@link AnalyzerAuthInterceptor} as a global gRPC server
 * interceptor, so every analyzer call must present the analyzer API key.
 * <p>
 * Configure the key with the {@code ANALYZER_API_KEY} environment variable
 * (24+ random characters). If it is not set, a random key is generated for
 * this run and printed once in the console.
 */
@Configuration
public class GrpcSecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(GrpcSecurityConfig.class);

    @Bean
    @GrpcGlobalServerInterceptor
    public ServerInterceptor analyzerAuthInterceptor(@Value("${app.analyzer.api-key:}") String configuredKey) {
        String key = configuredKey == null ? "" : configuredKey.trim();
        if (key.isEmpty()) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            key = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            log.warn("\n==================== ANALYZER API KEY ====================\n"
                    + "ANALYZER_API_KEY is not set, so a random key was generated for this run:\n"
                    + "  {}\n"
                    + "Analyzers must send it in the gRPC header  x-analyzer-key\n"
                    + "Set the ANALYZER_API_KEY environment variable to use a fixed key.\n"
                    + "==========================================================", key);
        } else if (key.length() < 24) {
            throw new IllegalStateException("ANALYZER_API_KEY must be at least 24 characters long.");
        }
        return new AnalyzerAuthInterceptor(key);
    }
}
