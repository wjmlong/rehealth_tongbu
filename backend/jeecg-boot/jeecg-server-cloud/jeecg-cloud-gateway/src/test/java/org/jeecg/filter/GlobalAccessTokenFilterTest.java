package org.jeecg.filter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Mono;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

class GlobalAccessTokenFilterTest {
    @TempDir Path dir;

    @Test
    void routesOnlyToAuditedAuthorityAndPreservesAndroidSession() throws Exception {
        var audit = dir.resolve("audit.json");
        String path = "/jeecg-boot/rehealth/mobile/measurements/recent";
        assertNull(run(audit, path, "rehealth-business", "jeecg-system"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, run(audit, path, "rehealth-device-telemetry", "rehealth-device-service"));
        Files.writeString(audit, "{}");
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, run(audit, path, "rehealth-business", "jeecg-system"));
        Files.writeString(audit, """
                {"schemaVersion":"rehealth.gateway-cutover-audit.v1","action":"telemetry-authority-cutover",
                 "status":"applied","authority":"timescale","routeOwner":"rehealth-device-service",
                 "reconciliationSha256":"%s","signatureSha256":"%s","publicKeySha256":"%s",
                 "gitSha":"%s","ciSigner":"test","recordedAt":"2026-01-01T00:00:00Z"}
                """.formatted("a".repeat(64),"b".repeat(64),"c".repeat(64),"d".repeat(40)));
        assertNull(run(audit, path, "rehealth-device-telemetry", "rehealth-device-service"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, run(audit, path, "rehealth-business", "jeecg-system"));
        assertEquals(HttpStatus.NOT_FOUND, run(audit, "/jeecg-boot/rehealth/internal/v1/identity/ready",
                "rehealth-business", "jeecg-system"));
    }

    private HttpStatus run(Path audit, String path, String routeId, String destination) {
        var filter = new GlobalAccessTokenFilter();
        ReflectionTestUtils.setField(filter, "telemetryCutoverAudit", audit.toString());
        var request = MockServerHttpRequest.get("http://localhost" + path + "?limit=200")
                .header("X-Access-Token","test-session").header("X-ReHealth-Service-Credential","spoof")
                .header("X-Internal-Device-Id","spoof").build();
        var exchange = MockServerWebExchange.from(request);
        exchange.getAttributes().put(GATEWAY_ROUTE_ATTR, Route.async().id(routeId)
                .uri("lb://" + destination).predicate(e -> true).build());
        var forwarded = new AtomicBoolean();
        filter.filter(exchange, next -> {
            var headers = next.getRequest().getHeaders();
            assertEquals("test-session", headers.getFirst("X-Access-Token"));
            assertFalse(headers.containsKey("X-ReHealth-Service-Credential"));
            assertFalse(headers.containsKey("X-Internal-Device-Id"));
            forwarded.set(true);
            return Mono.empty();
        }).block();
        var status = (HttpStatus) exchange.getResponse().getStatusCode();
        assertEquals(status == null, forwarded.get());
        return status;
    }
}
