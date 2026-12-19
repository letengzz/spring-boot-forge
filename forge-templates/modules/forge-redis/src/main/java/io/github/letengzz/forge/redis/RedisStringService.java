package io.github.letengzz.forge.redis;

import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/** Minimal example showing how to use the auto-configured Redis template. */
@Service
public class RedisStringService {

    private final StringRedisTemplate redis;

    public RedisStringService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void put(String key, String value, Duration ttl) {
        redis.opsForValue().set(key, value, ttl);
    }

    public @Nullable String get(String key) {
        return redis.opsForValue().get(key);
    }

    public boolean delete(String key) {
        return Boolean.TRUE.equals(redis.delete(key));
    }
}
