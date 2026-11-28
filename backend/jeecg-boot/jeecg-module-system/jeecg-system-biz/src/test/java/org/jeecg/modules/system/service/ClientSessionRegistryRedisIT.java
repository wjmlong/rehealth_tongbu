package org.jeecg.modules.system.service;

import org.jeecg.common.constant.CommonConstant;
import org.jeecg.common.system.util.JwtUtil;
import org.jeecg.config.JeecgBaseConfig;
import org.jeecg.config.vo.Firewall;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="qa.redis.port", matches="[0-9]+")
class ClientSessionRegistryRedisIT {
    @Test
    void sameAppReplacesTokenWhileWebPcAndConcurrentModeRemainValid() {
        var factory = new LettuceConnectionFactory("127.0.0.1",Integer.getInteger("qa.redis.port"));
        factory.afterPropertiesSet();
        try {
            var redis = new RedisTemplate<String,Object>();
            redis.setConnectionFactory(factory);
            redis.setDefaultSerializer(new StringRedisSerializer());
            redis.afterPropertiesSet();
            var config = new JeecgBaseConfig();
            var firewall = new Firewall();
            firewall.setIsConcurrent(false);
            config.setFirewall(firewall);
            var sessions = new ClientSessionRegistry(redis,config);
            String username = UUID.randomUUID().toString();
            var tokens = new java.util.ArrayList<String>();
            for (String type : new String[]{"WEB","PC","APP","APP"}) {
                String token = JwtUtil.sign(username,"fixture",type);
                redis.opsForValue().set(CommonConstant.PREFIX_USER_TOKEN+token,token);
                sessions.register(username,token,type);
                tokens.add(token);
            }
            for (int i=0;i<4;i++) assertEquals(i!=2,redis.hasKey(CommonConstant.PREFIX_USER_TOKEN+tokens.get(i)));
            assertEquals(tokens.get(3),redis.opsForValue().get(CommonConstant.PREFIX_USER_TOKEN_APP+username));
            firewall.setIsConcurrent(true);
            sessions.register(username,JwtUtil.sign(username,"fixture","APP"),"APP");
            assertTrue(redis.hasKey(CommonConstant.PREFIX_USER_TOKEN+tokens.get(3)));
        } finally { factory.destroy(); }
    }
}
