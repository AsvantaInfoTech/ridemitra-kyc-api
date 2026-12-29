package com.asvanta.ridemitra.kyc.service;

import com.asvanta.ridemitra.kyc.config.KycProperties;
import com.asvanta.ridemitra.kyc.web.ApiException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Real lookups cost money, so cap them per user. In memory: resets on restart. */
@Component
public class RateLimiter {

    private final Map<String, Deque<Instant>> calls = new ConcurrentHashMap<>();
    private final int limit;

    public RateLimiter(KycProperties properties) {
        this.limit = properties.mode() == KycProperties.Mode.MOCK ? 0 : properties.hourlyLimit();
    }

    public void check(String userId) {
        if (limit <= 0) {
            return;
        }
        Deque<Instant> times = calls.computeIfAbsent(userId, id -> new ArrayDeque<>());
        synchronized (times) {
            Instant cutoff = Instant.now().minusSeconds(3600);
            while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
                times.removeFirst();
            }
            if (times.size() >= limit) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again in an hour.");
            }
            times.addLast(Instant.now());
        }
    }
}
