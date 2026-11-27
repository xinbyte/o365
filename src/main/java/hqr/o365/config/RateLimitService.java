package hqr.o365.config;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

/**
 * Bounded in-memory fixed-window limiter for login and step-up attempts.
 */
@Component
public class RateLimitService {

    private static final int MAX_KEYS = 10_000;
    private static final long CLEANUP_INTERVAL_MS = 5_000L;

    private final ConcurrentMap<String, Window> windows = new ConcurrentHashMap<String, Window>();
    private final AtomicLong lastCleanupAt = new AtomicLong(0L);

    public boolean allow(String key, int limit, long windowMillis) {
        long now = System.currentTimeMillis();
        if (windows.size() >= MAX_KEYS && !windows.containsKey(key)) {
            long prev = lastCleanupAt.get();
            if (now - prev >= CLEANUP_INTERVAL_MS && lastCleanupAt.compareAndSet(prev, now)) {
                windows.entrySet().removeIf(entry -> entry.getValue().resetAt <= now);
            }
            if (windows.size() >= MAX_KEYS) {
                return false;
            }
        }
        Window window = windows.compute(key, (ignored, current) -> {
            if (current == null || current.resetAt <= now) {
                return new Window(now + windowMillis, 1);
            }
            current.count++;
            return current;
        });
        return window.count <= limit;
    }

    private static final class Window {
        private final long resetAt;
        private int count;

        private Window(long resetAt, int count) {
            this.resetAt = resetAt;
            this.count = count;
        }
    }
}
