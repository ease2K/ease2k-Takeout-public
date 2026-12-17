package com.ease2k.cache;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 单实例失效队列。任务随商品事务持久化，未确认删除的键禁止读取和回填。
 */
@Slf4j
public final class CacheInvalidations {
    private final JdbcTemplate jdbc;
    private final CacheProtection protection;
    // 同键的多次更新独立确认，避免先完成的旧任务解除新任务的保护。
    private final Map<String, Set<String>> pending = new ConcurrentHashMap<>();
    private final Map<String, Predicate<String>> removers = new ConcurrentHashMap<>();

    /**
     * 启动时先恢复全部未完成标记，包含尚未到重试时间的任务。
     * @param jdbc 业务数据源
     * @param protection 缓存保护与指标
     * @param metrics 应用指标注册表
     */
    public CacheInvalidations(JdbcTemplate jdbc, CacheProtection protection, MeterRegistry metrics) {
        this.jdbc = jdbc;
        this.protection = protection;
        jdbc.query("SELECT id, cache_name, cache_key FROM cache_invalidation", row -> {
            mark(row.getString(2), row.getString(3), row.getString(1));
        });
        metrics.gauge("takeout.cache.pending", pending,
                map -> map.values().stream().mapToInt(Set::size).sum());
    }

    /**
     * 注册真实删除动作，重试时不重复创建任务。
     * @param name 缓存名
     * @param remover 返回是否成功的删除动作
     */
    public void register(String name, Predicate<String> remover) {
        removers.put(name, remover);
    }

    /**
     * 检查键是否处于待补偿状态。
     * @param name 缓存名
     * @param key 业务键
     * @return 是否需要绕开缓存
     */
    public boolean blocked(String name, Object key) {
        return pending.containsKey(name + "::" + key);
    }

    /**
     * 将任务加入对应键的待处理集合。
     * @param name 缓存名
     * @param key 业务键
     * @param id 任务编号
     */
    private void mark(String name, String key, String id) {
        pending.compute(name + "::" + key, (ignored, ids) -> {
            if (ids == null) {
                ids = ConcurrentHashMap.newKeySet();
            }
            ids.add(id);
            return ids;
        });
    }

    /**
     * 仅在最后一个任务完成后解除保护。
     * @param name 缓存名
     * @param key 业务键
     * @param id 任务编号
     */
    private void unmark(String name, String key, String id) {
        pending.computeIfPresent(name + "::" + key, (ignored, ids) -> {
            ids.remove(id);
            return ids.isEmpty() ? null : ids;
        });
    }

    /**
     * 在业务事务内写任务，回滚撤销标记，提交后立即尝试删除。
     * @param name 缓存名
     * @param key 业务键
     */
    public void enqueue(String name, String key) {
        String id = UUID.randomUUID().toString();
        mark(name, key, id);
        try {
            jdbc.update("INSERT INTO cache_invalidation(id, cache_name, cache_key) VALUES (?,?,?)", id, name, key);
        } catch (RuntimeException failure) {
            unmark(name, key, id);
            throw failure;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            attempt(name, key, id);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /**
             * 事务结果确定后处理，未知结果保留保护等待数据库确认。
             * @param status 事务完成状态
             */
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    attempt(name, key, id);
                } else if (status == STATUS_ROLLED_BACK) {
                    unmark(name, key, id);
                }
            }
        });
    }

    /**
     * 已提交的业务不因缓存故障返回失败。
     * @param name 缓存名
     * @param key 业务键
     * @param id 任务编号
     * @return 删除是否成功
     */
    private boolean attempt(String name, String key, String id) {
        try {
            if (removers.get(name).test(key)) {
                unmark(name, key, id);
                return true;
            }
        } catch (RuntimeException failure) {
            log.warn("缓存失效待重试，缓存={}，异常={}", name, failure.getClass().getSimpleName());
        }
        protection.count(name, "eviction_failed");
        return false;
    }

    /**
     * 分批清理已完成任务，失败按 1 至 64 秒指数退避。
     */
    @Scheduled(fixedDelay = 1000)
    public void retry() {
        var rows = jdbc.queryForList("SELECT id, cache_name, cache_key FROM cache_invalidation "
                + "WHERE retry_at <= NOW(3) ORDER BY retry_at, id LIMIT 100");
        for (var row : rows) {
            String id = (String) row.get("id");
            String name = (String) row.get("cache_name");
            String key = (String) row.get("cache_key");
            // 已在提交回调中解除标记的任务只需清理数据库记录。
            if (!pending.getOrDefault(name + "::" + key, Set.of()).contains(id) || attempt(name, key, id)) {
                jdbc.update("DELETE FROM cache_invalidation WHERE id = ?", id);
            } else {
                jdbc.update("UPDATE cache_invalidation SET retry_at = TIMESTAMPADD(SECOND, "
                        + "1 << LEAST(attempts, 6), NOW(3)), attempts = attempts + 1 WHERE id = ?", id);
            }
        }
    }
}
