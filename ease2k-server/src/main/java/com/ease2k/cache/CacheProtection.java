package com.ease2k.cache;

import com.ease2k.exception.CacheBusyException;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 单实例缓存保护。仅在 Redis 调用边界识别连接故障，回源异常原样传递。
 */
public final class CacheProtection {
    private final MeterRegistry metrics;
    // 各组与全局共用一次等待预算，销量额外限制为单路聚合。
    private final Semaphore global;
    private final Semaphore menu;
    private final Semaphore reports;
    private final Semaphore sales = new Semaphore(1);
    private final long waitNanos;
    private final int threshold;
    private final long cooldownNanos;
    // 代次隔离熔断前迟到的响应，状态值 0 正常、1 熔断、2 探测。
    private long generation;
    private volatile int state;
    private long openedAt;
    private int failures;
    private int successes;
    private boolean probing;

    /**
     * 初始化实例级并发及熔断指标。
     * @param metrics 应用指标注册表
     * @param total 全局并发上限
     * @param menuLimit 菜单并发上限
     * @param reportLimit 报表并发上限
     * @param waitMillis 许可等待毫秒数
     * @param threshold 连续失败阈值
     * @param cooldownMillis 熔断冷却毫秒数
     */
    public CacheProtection(MeterRegistry metrics, int total, int menuLimit, int reportLimit,
                           long waitMillis, int threshold, long cooldownMillis) {
        this.metrics = metrics;
        global = new Semaphore(total);
        menu = new Semaphore(menuLimit);
        reports = new Semaphore(reportLimit);
        waitNanos = TimeUnit.MILLISECONDS.toNanos(waitMillis);
        this.threshold = threshold;
        cooldownNanos = TimeUnit.MILLISECONDS.toNanos(cooldownMillis);
        metrics.gauge("takeout.cache.breaker.state", this, protection -> protection.state);
    }

    /**
     * 熔断冷却结束后一次只放行一个真实请求。
     * @return 调用代次，负数表示直接降级
     */
    private synchronized long enter() {
        if (state == 1 && System.nanoTime() - openedAt >= cooldownNanos) {
            state = 2;
        }
        if (state == 1 || probing) {
            return -1;
        }
        probing = state == 2;
        return generation;
    }

    /**
     * 半开时连续两次成功恢复，探测失败则重启冷却。
     * @param ticket 请求代次
     * @param failed 是否为连接或超时故障
     */
    private synchronized void finish(long ticket, boolean failed) {
        if (ticket != generation) {
            return;
        }
        probing = false;
        if (!failed) {
            failures = 0;
            if (state == 2 && ++successes >= 2) {
                state = 0;
            }
        } else if (state == 2 || ++failures >= threshold) {
            state = 1;
            generation++;
            openedAt = System.nanoTime();
            successes = 0;
        }
    }

    /**
     * 单独计时 Redis 操作，避免把业务异常当作缓存故障。
     * @param name 缓存名
     * @param operation 操作类型
     * @param action Redis 调用
     * @param fallback 降级结果
     * @param <T> 操作结果类型
     * @return 正常或降级结果
     */
    public <T> T redis(String name, String operation, Supplier<T> action, T fallback) {
        long ticket = enter();
        if (ticket < 0) {
            count(name, "bypass");
            return fallback;
        }
        boolean failed = false;
        try {
            return metrics.timer("takeout.cache.redis", "cache", name, "operation", operation).record(action);
        } catch (RedisConnectionFailureException | QueryTimeoutException failure) {
            failed = true;
            count(name, "failure");
            return fallback;
        } finally {
            finish(ticket, failed);
        }
    }

    /**
     * 同时约束分组和全局在途查询，所有退出路径释放许可。
     * @param name 缓存名
     * @param query 实际数据库查询
     * @param <T> 查询结果类型
     * @return 业务数据
     * @throws CacheBusyException 容量耗尽或等待中断
     */
    public <T> T load(String name, Supplier<T> query) {
        Semaphore group = name.startsWith("report:") ? reports : name.startsWith("menu:sales") ? sales : menu;
        long start = System.nanoTime();
        boolean local = false;
        boolean acquired = false;
        try {
            local = group.tryAcquire(waitNanos, TimeUnit.NANOSECONDS);
            acquired = local && global.tryAcquire(Math.max(0, waitNanos - (System.nanoTime() - start)), TimeUnit.NANOSECONDS);
            if (acquired) {
                return metrics.timer("takeout.cache.load", "cache", name).record(query);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            if (acquired) {
                global.release();
            }
            if (local) {
                group.release();
            }
        }
        count(name, "rejected");
        throw new CacheBusyException();
    }

    /**
     * 按固定缓存名记录事件，排除商品编号、日期及用户信息。
     * @param name 缓存名
     * @param event 事件类型
     */
    public void count(String name, String event) {
        metrics.counter("takeout.cache.events", "cache", name, "event", event).increment();
    }
}
