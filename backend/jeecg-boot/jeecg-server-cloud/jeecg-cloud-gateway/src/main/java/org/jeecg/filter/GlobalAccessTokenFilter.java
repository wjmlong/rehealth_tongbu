package org.jeecg.filter;

import lombok.extern.slf4j.Slf4j;
import org.jeecg.rehealth.cutover.TelemetryCutoverAudit;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.PathContainer.PathSegment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.addOriginalRequestUrl;

/**
* 全局拦截器，作用所有的微服务
*
* 1.重写StripPrefix(获取真实的URL)
* 2.将现在的request，添加当前身份
* @author: scott
* @date: 2022/4/8 10:55
*/
@Slf4j
@Component
public class GlobalAccessTokenFilter implements GlobalFilter, Ordered {
    public final static String X_ACCESS_TOKEN = "X-Access-Token";
    public final static String X_GATEWAY_BASE_PATH = "X_GATEWAY_BASE_PATH";

    @Value("${REHEALTH_TELEMETRY_CUTOVER_AUDIT_FILE:}")
    private String telemetryCutoverAudit;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().elements().stream()
                .filter(PathSegment.class::isInstance)
                .map(PathSegment.class::cast)
                .map(PathSegment::valueToMatch)
                .collect(Collectors.joining("/", "/", "/")).toLowerCase(Locale.ROOT);
        if (path.contains("/rehealth/internal/")) {
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            return exchange.getResponse().setComplete();
        }
        if (StringUtils.hasText(telemetryCutoverAudit)
                && (path.endsWith("/rehealth/mobile/measurements/batch/")
                    || path.endsWith("/rehealth/mobile/measurements/recent/"))) {
            Route route = exchange.getAttribute(GATEWAY_ROUTE_ATTR);
            return Mono.fromCallable(() -> {
                        boolean timescale = TelemetryCutoverAudit.timescale(Path.of(telemetryCutoverAudit));
                        if (route == null) return false;
                        return timescale
                                ? "rehealth-device-telemetry".equals(route.getId())
                                    && "lb://rehealth-device-service".equals(route.getUri().toString())
                                : "lb://jeecg-system".equals(route.getUri().toString());
                    }).subscribeOn(Schedulers.boundedElastic()).onErrorReturn(false)
                    .flatMap(allowed -> {
                        if (allowed) return forward(exchange, chain);
                        exchange.getResponse().setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
                        return exchange.getResponse().setComplete();
                    });
        }
        return forward(exchange, chain);
    }

    private Mono<Void> forward(ServerWebExchange exchange, GatewayFilterChain chain) {
        String scheme = exchange.getRequest().getURI().getScheme();
        String host = exchange.getRequest().getURI().getHost();
        int port = exchange.getRequest().getURI().getPort();
        // 代码逻辑说明: 地址中没有带端口(http/https默认)时port是-1------------
        String basePath = scheme + "://" + host;
        if (port != -1) {
            basePath += ":" + port;
        }
        // 1. 重写StripPrefix(获取真实的URL)
        addOriginalRequestUrl(exchange, exchange.getRequest().getURI());
        String rawPath = exchange.getRequest().getURI().getRawPath();
        String newPath = "/" + Arrays.stream(StringUtils.tokenizeToStringArray(rawPath, "/")).skip(1L).collect(Collectors.joining("/"));
        ServerHttpRequest newRequest = exchange.getRequest().mutate().path(newPath).build();
        exchange.getAttributes().put(GATEWAY_REQUEST_URL_ATTR, newRequest.getURI());
        //2.将现在的request，添加当前身份
        ServerHttpRequest mutableReq = exchange.getRequest().mutate()
                .headers(headers -> headers.keySet().removeIf(name -> {
                    String normalized = name.toLowerCase(Locale.ROOT);
                    return normalized.startsWith("x-rehealth-") || normalized.startsWith("x-internal-");
                }))
                .header("Authorization-UserName", "").header(X_GATEWAY_BASE_PATH,basePath).build();
        ServerWebExchange mutableExchange = exchange.mutate().request(mutableReq).build();
        return chain.filter(mutableExchange);
    }

    @Override
    public int getOrder() {
        return 0;
    }

}
