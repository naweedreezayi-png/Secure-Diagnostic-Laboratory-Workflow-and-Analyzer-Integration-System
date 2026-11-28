package com.kabul.labworkflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Secure Diagnostic Laboratory Workflow and Analyzer Integration System.
 * <p>
 * Course project - Kabul University, Faculty of Computer Science,
 * Information Systems Department. Implements the SRS "Secure Diagnostic
 * Laboratory Workflow and Analyzer Integration" (Healthcare, Advanced+).
 * <p>
 * {@code @EnableCaching} backs {@link com.kabul.labworkflow.service.AnalyticsService}
 * (simple in-memory cache by default; Redis under the "docker" profile).
 * {@code @EnableScheduling} drives {@link com.kabul.labworkflow.service.SlaMonitorService}.
 */
@SpringBootApplication
@EnableAsync
@EnableCaching
@EnableScheduling
public class LabWorkflowApplication {

    public static void main(String[] args) {
        SpringApplication.run(LabWorkflowApplication.class, args);
    }
}
