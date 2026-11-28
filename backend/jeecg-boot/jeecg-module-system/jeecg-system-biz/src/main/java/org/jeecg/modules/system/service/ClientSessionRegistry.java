package org.jeecg.modules.system.service;

import org.jeecg.common.constant.CommonConstant;
import org.jeecg.common.system.util.JwtUtil;
import org.jeecg.config.JeecgBaseConfig;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Service
public class ClientSessionRegistry {
    private final RedisTemplate<String, Object> redis;
    private final JeecgBaseConfig config;

    public ClientSessionRegistry(RedisTemplate<String, Object> redisTemplate, JeecgBaseConfig config) {
        this.redis = redisTemplate;
        this.config = config;
    }

    public void register(String username, String token, String clientType) {
        if (config.getFirewall() == null || !Boolean.FALSE.equals(config.getFirewall().getIsConcurrent())) return;
        boolean app = CommonConstant.CLIENT_TYPE_APP.equalsIgnoreCase(clientType);
        String prefix = app ? CommonConstant.PREFIX_USER_TOKEN_APP :
                CommonConstant.CLIENT_TYPE_WEB.equalsIgnoreCase(clientType) ? CommonConstant.PREFIX_USER_TOKEN_WEB :
                CommonConstant.CLIENT_TYPE_PHONE.equalsIgnoreCase(clientType) ? CommonConstant.PREFIX_USER_TOKEN_PHONE :
                CommonConstant.PREFIX_USER_TOKEN_PC;
        String key = prefix + username;
        Object previous = redis.opsForValue().getAndSet(key, token);
        redis.expire(key, Duration.ofMillis(2 * (app ? JwtUtil.APP_EXPIRE_TIME : JwtUtil.EXPIRE_TIME)));
        if (previous != null && !token.equals(previous)) {
            redis.delete(CommonConstant.PREFIX_USER_TOKEN + previous);
            redis.opsForValue().set(CommonConstant.PREFIX_USER_TOKEN_ERROR_MSG + previous,
                    "不允许同一账号多地同时登录，当前登录被踢掉！", 1, TimeUnit.HOURS);
        }
    }
}
