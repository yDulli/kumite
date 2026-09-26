package gg.kumite.core.web;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Requests per client and minute, as a token bucket: every client may send {@code perMinute} requests at once and
 * gets them back evenly over a minute. Thread-safe; clients that were quiet for a while are forgotten.
 */
public final class RateLimiter {

    private static final long MINUTE_NANOS = 60_000_000_000L;
    /** Above this many tracked clients, full (idle) buckets are dropped. */
    private static final int CLEANUP_AT = 10_000;

    private static final class Bucket {
        private double tokens;
        private long updated;

        Bucket(double tokens, long updated) {
            this.tokens = tokens;
            this.updated = updated;
        }
    }

    private final int perMinute;
    private final LongSupplier nanoTime;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /**
     * @param perMinute requests per client and minute; 0 or less = no limit
     * @param nanoTime  clock ({@link System#nanoTime} outside of tests)
     */
    public RateLimiter(int perMinute, LongSupplier nanoTime) {
        this.perMinute = perMinute;
        this.nanoTime = nanoTime;
    }

    public RateLimiter(int perMinute) {
        this(perMinute, System::nanoTime);
    }

    /** Whether the client may send one more request now (and counts it). */
    public boolean tryAcquire(String client) {
        if (perMinute <= 0) {
            return true;
        }
        long now = nanoTime.getAsLong();
        if (buckets.size() > CLEANUP_AT) {
            forgetIdle(now);
        }
        Bucket bucket = buckets.computeIfAbsent(client, key -> new Bucket(perMinute, now));
        synchronized (bucket) {
            refill(bucket, now);
            if (bucket.tokens < 1) {
                return false;
            }
            bucket.tokens -= 1;
            return true;
        }
    }

    /** Seconds until the client may send the next request (for the Retry-After header). */
    public long retryAfterSeconds(String client) {
        Bucket bucket = buckets.get(client);
        if (bucket == null || perMinute <= 0) {
            return 0;
        }
        synchronized (bucket) {
            refill(bucket, nanoTime.getAsLong());
            double missing = 1 - bucket.tokens;
            return missing <= 0 ? 0 : (long) Math.ceil(missing * 60.0 / perMinute);
        }
    }

    private void refill(Bucket bucket, long now) {
        double earned = (now - bucket.updated) * (double) perMinute / MINUTE_NANOS;
        bucket.tokens = Math.min(perMinute, bucket.tokens + earned);
        bucket.updated = now;
    }

    private void forgetIdle(long now) {
        Iterator<Map.Entry<String, Bucket>> entries = buckets.entrySet().iterator();
        while (entries.hasNext()) {
            Bucket bucket = entries.next().getValue();
            synchronized (bucket) {
                refill(bucket, now);
                if (bucket.tokens >= perMinute) {
                    entries.remove();
                }
            }
        }
    }

    /** Number of clients currently tracked (for tests). */
    int tracked() {
        return buckets.size();
    }
}
