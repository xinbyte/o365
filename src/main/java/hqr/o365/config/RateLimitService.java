package hqr.o365.config;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.stereotype.Component;

/**
 * Small in-memory fixed-window limiter for login and step-up attempts.
 * Single-instance deployments only; put a proxy-level limiter in front for
 * multi-instance or Internet-facing deployments.
 */
@Component
public class RateLimitService {

    private static final int MAX_KEYS = 10000;

    private final ConcurrentMap<String, Window> windows = new ConcurrentHashMap<String, Window>();

    public boolean allow(String key, int limit, long windowMillis) {
        long now = System.currentTimeMillis();
        Window window = windows.compute(key, (ignored, current) -> {
            if (current == null || current.resetAt <= now) {
                return new Window(now + windowMillis, 1);
            }
            current.count++;
            return current;
        });
        if (windows.size() > MAX_KEYS) {
            windows.entrySet().removeIf(entry -> entry.getValue().resetAt <= now);
        }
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
