package org.jeecg.modules.rehealth.insurance;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "rehealth.software-db.enabled", havingValue = "true")
class InsuranceScanWindow {
    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> window = new DefaultRedisScript<>();

    InsuranceScanWindow(StringRedisTemplate redis) {
        this.redis = redis;
        window.setLocation(new ClassPathResource("redis/insurance_scan_window.lua"));
        window.setResultType(Long.class);
    }

    void record(String userId, String mode) {
        String prefix = "rehealth:scan:{" + DigestUtils.md5DigestAsHex(
                userId.getBytes(StandardCharsets.UTF_8)) + "}:";
        Long allowed;
        try {
            allowed = redis.execute(window, List.of(prefix + "attempt", prefix + "failure"),
                    mode, UUID.randomUUID().toString(), "60000", "10", "3");
        } catch (org.springframework.dao.DataAccessException unavailable) {
            throw InsuranceApiException.serviceUnavailable("扫码服务暂时不可用");
        }
        if (!Long.valueOf(1).equals(allowed)) {
            throw InsuranceApiException.tooManyRequests("操作过于频繁，请稍后再试");
        }
    }
}
