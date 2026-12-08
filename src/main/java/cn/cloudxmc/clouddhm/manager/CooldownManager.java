package cn.cloudxmc.clouddhm.manager;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 兑换冷却与连续错误锁定；使用线程安全集合，避免聊天线程并发修改。
 */
public final class CooldownManager {

    private static final long ATTEMPT_EXPIRE_MILLIS = 10L * 60L * 1000L;

    private final Map<UUID, Long> lastAttempt = new ConcurrentHashMap<>();
    private final Map<UUID, Attempt> attempts = new ConcurrentHashMap<>();

    /**
     * 距下次可尝试兑换的剩余毫秒；0 表示可以尝试。
     */
    public long cooldownRemaining(UUID uniqueId, long cooldownMillis) {
        Long last = lastAttempt.get(uniqueId);
        if (last == null || cooldownMillis <= 0L) {
            return 0L;
        }
        long remaining = last + cooldownMillis - System.currentTimeMillis();
        return Math.max(0L, remaining);
    }

    /**
     * 距解除锁定的剩余毫秒；0 表示未锁定。
     */
    public long lockRemaining(UUID uniqueId) {
        Attempt attempt = attempts.get(uniqueId);
        if (attempt == null || attempt.lockUntil() <= 0L) {
            return 0L;
        }
        long remaining = attempt.lockUntil() - System.currentTimeMillis();
        if (remaining <= 0L) {
            attempts.remove(uniqueId);
            return 0L;
        }
        return remaining;
    }

    /**
     * 记录一次兑换尝试时间。
     */
    public void markAttempt(UUID uniqueId) {
        lastAttempt.put(uniqueId, System.currentTimeMillis());
    }

    /**
     * 记录一次失败；达到阈值后进入锁定。
     */
    public void recordFailure(UUID uniqueId, int maxFailures, int lockSeconds) {
        long now = System.currentTimeMillis();
        attempts.compute(uniqueId, (key, old) -> {
            int failures = (old == null ? 0 : old.failures()) + 1;
            if (failures >= maxFailures) {
                return new Attempt(0, now + lockSeconds * 1000L);
            }
            return new Attempt(failures, 0L);
        });
    }

    /**
     * 成功兑换后清空错误计数。
     */
    public void clear(UUID uniqueId) {
        attempts.remove(uniqueId);
    }

    /**
     * 清理过期记录，防止长期运行后 Map 无限增长。
     */
    public void cleanup() {
        long now = System.currentTimeMillis();
        attempts.entrySet().removeIf(entry -> {
            Attempt attempt = entry.getValue();
            return attempt.lockUntil() > 0L && attempt.lockUntil() <= now;
        });
        lastAttempt.entrySet().removeIf(entry -> now - entry.getValue() > ATTEMPT_EXPIRE_MILLIS);
    }

    private record Attempt(int failures, long lockUntil) {
    }
}
