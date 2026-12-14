package org.jeecg.modules.rehealth.model.impl;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;
import org.jeecg.modules.rehealth.mobile.dto.RiskEvaluateRequestDto;
import org.jeecg.modules.rehealth.model.ModelServiceErrorCode;
import org.jeecg.modules.rehealth.model.ModelServiceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpModelServiceClientObservabilityTest {
    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void forwardsRiskCorrelationIdWithoutAuthorizationOrFeatureAuditHeaders() throws IOException {
        AtomicReference<String> correlationId = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        server = server(exchange -> {
            correlationId.set(exchange.getRequestHeaders().getFirst("X-Request-ID"));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.getRequestBody().readAllBytes();
            byte[] body = """
                    {"risk_score":0.21,"risk_level":"low","feature_contributions":{},
                     "model_version":"real-v1","is_mock":false,"missing_fields":[],
                     "quality_warnings":[],"summary":"test","request_id":"trace-java-1"}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        HttpModelServiceClient client = new HttpModelServiceClient(baseUrl(), baseUrl(), 2);
        RiskEvaluateRequestDto request = new RiskEvaluateRequestDto();
        request.requestId = "trace-java-1";

        client.evaluateRisk(request);

        assertEquals("trace-java-1", correlationId.get());
        assertEquals(null, authorization.get());
    }

    @Test
    void classifiesModelUnavailableResponseWithStableTaxonomy() throws IOException {
        server = server(exchange -> {
            byte[] body = """
                    {"detail":{"code":"model_unavailable","message":"reviewed artifact unavailable"}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(503, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        HttpModelServiceClient client = new HttpModelServiceClient(baseUrl(), baseUrl(), 2);

        ModelServiceException failure = assertThrows(
                ModelServiceException.class,
                () -> client.evaluateRisk(new RiskEvaluateRequestDto())
        );

        assertEquals(ModelServiceErrorCode.UNAVAILABLE, failure.code());
        assertEquals(503, failure.remoteStatus());
    }

    @Test
    void classifiesRequestTimeoutAndOpensCircuit() throws IOException {
        CountDownLatch release = new CountDownLatch(1);
        server = server(exchange -> {
            try {
                release.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        HttpModelServiceClient client = new HttpModelServiceClient(baseUrl(), baseUrl(), 1, 1, 30);

        ModelServiceException timeout = assertThrows(
                ModelServiceException.class,
                () -> client.evaluateRisk(new RiskEvaluateRequestDto())
        );
        ModelServiceException circuit = assertThrows(
                ModelServiceException.class,
                () -> client.evaluateRisk(new RiskEvaluateRequestDto())
        );
        release.countDown();

        assertEquals(ModelServiceErrorCode.TIMEOUT, timeout.code());
        assertEquals(ModelServiceErrorCode.CIRCUIT_OPEN, circuit.code());
    }

    @Test
    void overlappingCvdFailuresCannotBlockRhiOrBeClearedByRhiSuccess() throws Exception {
        AtomicInteger riskCalls = new AtomicInteger();
        AtomicInteger rhiCalls = new AtomicInteger();
        CountDownLatch entered = new CountDownLatch(3);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService workers = Executors.newCachedThreadPool();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(workers);
        server.createContext("/v1/cvd/risk/evaluate", exchange -> {
            riskCalls.incrementAndGet();
            entered.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            respond(exchange, 503, "{\"detail\":{\"code\":\"model_unavailable\"}}");
        });
        server.createContext("/v2/rhi/evaluate", exchange -> {
            rhiCalls.incrementAndGet();
            respond(exchange, 200, "{\"model_version\":\"qa-response\"}");
        });
        server.start();
        HttpModelServiceClient client = new HttpModelServiceClient(baseUrl(), baseUrl(), 10);
        try {
            List<Future<ModelServiceErrorCode>> failures = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                failures.add(workers.submit(() -> assertThrows(ModelServiceException.class,
                        () -> client.evaluateRisk(new RiskEvaluateRequestDto())).code()));
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            client.evaluateRhi(null);
            release.countDown();
            for (Future<ModelServiceErrorCode> failure : failures) {
                assertEquals(ModelServiceErrorCode.UNAVAILABLE, failure.get(5, TimeUnit.SECONDS));
            }
            client.evaluateRhi(null);
            assertEquals(ModelServiceErrorCode.CIRCUIT_OPEN, assertThrows(ModelServiceException.class,
                    () -> client.evaluateRisk(new RiskEvaluateRequestDto())).code());
            assertEquals(3, riskCalls.get());
            assertEquals(2, rhiCalls.get());
        } finally {
            release.countDown();
            workers.shutdownNow();
        }
    }

    @Test
    void outageIsReportedAndEachRouteTripsOnItsOwnFailure() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        String url = baseUrl();
        server.stop(0);
        server = null;
        HttpModelServiceClient client = new HttpModelServiceClient(url, url, 2, 1, 30);
        assertEquals(ModelServiceErrorCode.TRANSPORT, assertThrows(ModelServiceException.class,
                () -> client.evaluateRisk(new RiskEvaluateRequestDto())).code());
        assertEquals(ModelServiceErrorCode.TRANSPORT, assertThrows(ModelServiceException.class,
                () -> client.evaluateRhi(null)).code());
        assertEquals(ModelServiceErrorCode.CIRCUIT_OPEN, assertThrows(ModelServiceException.class,
                () -> client.evaluateRhi(null)).code());
        assertEquals(ModelServiceErrorCode.CIRCUIT_OPEN, assertThrows(ModelServiceException.class,
                () -> client.evaluateRisk(new RiskEvaluateRequestDto())).code());
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        try (exchange) {
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    private HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        HttpServer created = HttpServer.create(new InetSocketAddress(0), 0);
        created.createContext("/v1/cvd/risk/evaluate", handler);
        created.start();
        return created;
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
