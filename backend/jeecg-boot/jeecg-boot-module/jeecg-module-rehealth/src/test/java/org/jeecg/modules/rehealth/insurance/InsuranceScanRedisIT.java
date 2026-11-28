package org.jeecg.modules.rehealth.insurance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="qa.redis.port", matches="[0-9]+")
class InsuranceScanRedisIT {
    @Test
    void countsFailedScansAndAllAttemptsAcrossInstancesThenExpires() throws Exception {
        var factory = new LettuceConnectionFactory("127.0.0.1", Integer.getInteger("qa.redis.port"));
        factory.afterPropertiesSet();
        var pool = Executors.newFixedThreadPool(12);
        try {
            var a = new InsuranceScanWindow(new StringRedisTemplate(factory));
            var b = new InsuranceScanWindow(new StringRedisTemplate(factory));
            String id = UUID.randomUUID().toString();
            for (int i=0; i<3; i++) {
                a.record(id,"attempt");
                b.record(id,"failure");
            }
            assertThrows(InsuranceApiException.class, () -> b.record(id,"attempt"));
            var tasks = IntStream.range(0,32).mapToObj(i -> (Callable<Integer>) () -> {
                try { (i%2==0 ? a : b).record(id+"-other","attempt"); return 1; }
                catch (InsuranceApiException e) { assertEquals(429,e.status().value()); return 0; }
            }).toList();
            int accepted = 0;
            for (var r : pool.invokeAll(tasks)) accepted += r.get();
            assertEquals(10,accepted);
            Thread.sleep(60_100);
            b.record(id,"attempt");
            a.record(id+"-other","attempt");
        } finally {
            pool.shutdownNow();
            factory.destroy();
        }
    }
}
