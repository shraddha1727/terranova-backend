package com.terranova.scheduler;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/** The keep-alive poller against a real local HTTP server — no Spring, no MongoDB. */
class KeepAliveSchedulerTest {

    private HttpServer server;
    private final AtomicInteger hits = new AtomicInteger();
    private String base;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/public/ping", exchange -> {
            hits.incrementAndGet();
            byte[] body = "{\"status\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void pingsThePingEndpointOfTheConfiguredUrl() {
        new KeepAliveScheduler(base).ping();
        assertThat(hits.get()).isEqualTo(1);
    }

    @Test
    void trailingSlashesInTheUrlAreTolerated() {
        new KeepAliveScheduler(base + "//").ping();
        assertThat(hits.get()).isEqualTo(1);
    }

    @Test
    void doesNothingWithoutAUrl() {
        new KeepAliveScheduler("").ping();
        new KeepAliveScheduler("   ").ping();
        assertThat(hits.get()).isZero();
    }

    @Test
    void anUnreachableServerIsLoggedNotThrown() {
        server.stop(0);
        assertThatCode(() -> new KeepAliveScheduler(base).ping()).doesNotThrowAnyException();
    }
}
