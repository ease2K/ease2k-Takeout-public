package com.ease2k.cache;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 显式启用的本机菜单 HTTP 压测，交替开关一级缓存，保留完整响应校验。
 */
@EnabledIfSystemProperty(named = "menu.benchmark", matches = "true")
class MenuBenchmarkIT {
    // 每个客户端等待响应后再发起下一次请求。
    private static final int CLIENTS = 16;

    /**
     * 两组反向配对，分别预热 JVM 与应用缓存。
     * @throws Exception 服务启动、并发或 HTTP 请求失败
     */
    @Test
    void compare() throws Exception {
        byte[] expected = null;
        for (boolean enabled : new boolean[]{false, true, true, false}) {
            try (var app = CacheApplicationIT.start(enabled); var client = HttpClient.newHttpClient()) {
                var port = app.getEnvironment().getRequiredProperty("local.server.port");
                var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/user/menu"))
                        .timeout(Duration.ofSeconds(10)).build();
                var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                var body = JsonMapper.builder().build().readTree(response.body());
                assertEquals(1, body.path("code").asInt());
                assertEquals(100, body.path("data").path("dishes").size());
                if (expected == null) {
                    expected = response.body();
                }
                assertArrayEquals(expected, response.body());
                var metrics = app.getBean(MeterRegistry.class);
                runBatch(client, request, expected, metrics, enabled, 200);
                runBatch(client, request, expected, metrics, enabled, 10000);
            }
        }
    }

    /**
     * 按请求记录包含响应体读取时间的延迟，任何错误或响应不一致都会使测试失败。
     * @param client 复用连接的客户端
     * @param request 完整菜单请求
     * @param expected 对照组响应
     * @param metrics 应用指标
     * @param enabled 一级缓存开关
     * @param repeats 每个客户端的请求数
     * @throws Exception 请求或同步等待失败
     */
    private void runBatch(HttpClient client, HttpRequest request, byte[] expected, MeterRegistry metrics,
                          boolean enabled, int repeats) throws Exception {
        var gate = new CyclicBarrier(CLIENTS + 1);
        long[] times = new long[CLIENTS * repeats];
        try (var pool = Executors.newFixedThreadPool(CLIENTS)) {
            var jobs = IntStream.range(0, CLIENTS).mapToObj(index -> pool.submit(() -> {
                gate.await(10, TimeUnit.SECONDS);
                for (int i = 0; i < repeats; i++) {
                    long start = System.nanoTime();
                    var result = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                    times[index * repeats + i] = System.nanoTime() - start;
                    assertEquals(200, result.statusCode());
                    assertArrayEquals(expected, result.body());
                }
                return true;
            })).toList();
            long reads = count(metrics, "takeout.cache.redis");
            long loads = count(metrics, "takeout.cache.load");
            long begin = System.nanoTime();
            gate.await(10, TimeUnit.SECONDS);
            for (var job : jobs) {
                assertTrue(job.get(100, TimeUnit.SECONDS));
            }
            double seconds = (System.nanoTime() - begin) / 1e9;
            Arrays.sort(times);
            System.out.printf("BENCH local=%s n=%d bytes=%d qps=%.1f p95=%.3f p99=%.3f redis=%d loads=%d%n",
                    enabled, times.length, expected.length, times.length / seconds,
                    times[times.length * 95 / 100 - 1] / 1e6, times[times.length * 99 / 100 - 1] / 1e6,
                    count(metrics, "takeout.cache.redis") - reads, count(metrics, "takeout.cache.load") - loads);
        }
    }

    /**
     * 汇总应用缓存各业务类型的实际调用次数。
     * @param metrics 应用指标
     * @param name 计时器名称
     * @return 累计调用次数
     */
    private long count(MeterRegistry metrics, String name) {
        return metrics.find(name).timers().stream().mapToLong(io.micrometer.core.instrument.Timer::count).sum();
    }
}
