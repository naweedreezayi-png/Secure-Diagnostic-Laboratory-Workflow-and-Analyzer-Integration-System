package com.kabul.labworkflow.service;

import com.kabul.labworkflow.domain.Result;
import com.kabul.labworkflow.domain.WorkflowState;
import com.kabul.labworkflow.repository.ResultRepository;
import com.kabul.labworkflow.repository.WorkQueueItemRepository;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Aggregate lab-performance metrics for the analytics dashboard: average
 * turnaround time, QC failure rate, and per-analyzer workload. Read-only
 * and side-effect-free, so results are cached briefly (see
 * {@code @Cacheable}) - backed by Redis under the "docker" profile, or the
 * simple in-memory cache otherwise (see application.yml). The cache has no
 * built-in expiry (neither the "simple" manager nor a plain Redis cache
 * without extra config apply a TTL), so {@link #evictPeriodically()} clears
 * both caches every 30s to bound staleness instead of relying on a manual
 * restart.
 */
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private final ResultRepository resultRepository;
    private final WorkQueueItemRepository workQueueItemRepository;

    /**
     * A regular (non-final) class rather than a record on purpose: it is stored
     * in the Redis cache as typed JSON, and Jackson's default typing skips
     * final classes (all records are final), which would make a cache hit
     * deserialize into a plain map and fail with a ClassCastException.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AnalyticsSummary {
        private double averageTurnaroundMinutes;
        private double qcFailureRatePercent;
        private long totalResults;
        private long pendingVerificationCount;
        private long releasedCount;
        private Map<String, Long> workloadByAnalyzer;
    }

    @Cacheable("analyticsSummary")
    public AnalyticsSummary summary() {
        List<Result> all = resultRepository.findAll();

        List<Result> released = all.stream().filter(r -> r.getReleasedAt() != null).toList();
        double avgTurnaround = released.stream()
                .mapToLong(r -> Duration.between(r.getCreatedAt(), r.getReleasedAt()).toMinutes())
                .average()
                .orElse(0.0);

        long qcFailures = all.stream().filter(r -> r.getState() == WorkflowState.QC_FAILED).count();
        double qcFailureRate = all.isEmpty() ? 0.0 : (qcFailures * 100.0) / all.size();

        long pendingVerification = all.stream()
                .filter(r -> r.getState() == WorkflowState.PENDING_VERIFICATION).count();

        Map<String, Long> workload = all.stream()
                .collect(Collectors.groupingBy(Result::getAnalyzerId, Collectors.counting()));

        return new AnalyticsSummary(
                round(avgTurnaround), round(qcFailureRate), all.size(),
                pendingVerification, released.size(), workload);
    }

    /** Current depth of each work queue, for a simple operational widget. */
    @Cacheable("queueDepths")
    public Map<String, Long> queueDepthsByName() {
        return workQueueItemRepository.findAll().stream()
                .filter(item -> !item.isClaimed())
                .collect(Collectors.groupingBy(item -> item.getQueueName(), Collectors.counting()));
    }

    @Scheduled(fixedDelay = 30000)
    @CacheEvict(value = {"analyticsSummary", "queueDepths"}, allEntries = true)
    public void evictPeriodically() {
        // Body intentionally empty - @CacheEvict does the work. Keeping this
        // as a real method (rather than only annotating summary()/queueDepthsByName()
        // themselves) lets the cache serve fast repeated reads between ticks
        // while still bounding staleness to ~30s.
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
