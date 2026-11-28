package com.kabul.labworkflow;

import com.kabul.labworkflow.security.RegistrationRateLimiter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plain unit test of the per-IP limit on public patient registrations. */
class RegistrationRateLimiterTest {

    @Test
    void blocksAnAddressThatUsedUpItsQuota() {
        RegistrationRateLimiter limiter = new RegistrationRateLimiter(2);
        assertTrue(limiter.tryAcquire("10.0.0.1"));
        assertTrue(limiter.tryAcquire("10.0.0.1"));
        assertFalse(limiter.tryAcquire("10.0.0.1"));
    }

    @Test
    void otherAddressesAreNotAffected() {
        RegistrationRateLimiter limiter = new RegistrationRateLimiter(1);
        assertTrue(limiter.tryAcquire("10.0.0.1"));
        assertFalse(limiter.tryAcquire("10.0.0.1"));
        assertTrue(limiter.tryAcquire("10.0.0.2"));
    }
}
