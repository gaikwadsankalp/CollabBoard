package com.collabboard.config;

import com.collabboard.dto.response.DashboardView.Snapshot;
import org.slf4j.*;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.*;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.cache.*;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.*;
import java.time.Duration;

@Configuration
@EnableCaching
public class RedisConfig implements CachingConfigurer {
    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory redis) {
        var dashboard = RedisCacheConfiguration.defaultCacheConfig()
                .computePrefixWith(name -> name + ":").entryTtl(Duration.ofSeconds(30)).disableCachingNullValues()
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        new Jackson2JsonRedisSerializer<>(Snapshot.class)));
        return RedisCacheManager.builder(redis).enableStatistics().withCacheConfiguration("dashboard", dashboard)
                .disableCreateOnMissingCache().build();
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            private final Logger log = LoggerFactory.getLogger(RedisConfig.class);
            private void warn(String operation, RuntimeException failure) {
                log.warn("dashboard_cache_unavailable operation={} cause={}", operation, failure.getClass().getSimpleName());
            }
            public void handleCacheGetError(RuntimeException e, Cache cache, Object key) { warn("get", e); }
            public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) { warn("put", e); }
            public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) { warn("evict", e); }
            public void handleCacheClearError(RuntimeException e, Cache cache) { warn("clear", e); }
        };
    }
}
