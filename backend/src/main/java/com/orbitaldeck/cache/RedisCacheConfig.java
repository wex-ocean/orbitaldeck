package com.orbitaldeck.cache;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;
import java.util.Map;

@Configuration
@EnableCaching
public class RedisCacheConfig {

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        GenericJacksonJsonRedisSerializer jsonSerializer = GenericJacksonJsonRedisSerializer.builder()
                .enableSpringCacheNullValueSupport()
                .enableUnsafeDefaultTyping()
                .build();

        RedisCacheConfiguration defaults = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofHours(1))
                .disableCachingNullValues()
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(jsonSerializer));

        Map<String, RedisCacheConfiguration> cacheConfigurations = Map.of(
                CacheNames.APOD_TODAY, defaults.entryTtl(Duration.ofHours(6)),
                CacheNames.APOD_HISTORICAL, defaults.entryTtl(Duration.ofHours(24)),
                CacheNames.NEOWS_FEED_ACTIVE, defaults.entryTtl(Duration.ofHours(4)),
                CacheNames.NEOWS_FEED_PAST, defaults.entryTtl(Duration.ofHours(24)),
                CacheNames.NEOWS_DETAIL, defaults.entryTtl(Duration.ofHours(24)),
                CacheNames.DONKI, defaults.entryTtl(Duration.ofMinutes(30)),
                CacheNames.EONET, defaults.entryTtl(Duration.ofMinutes(15)),
                CacheNames.EPIC, defaults.entryTtl(Duration.ofHours(6))
        );

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaults)
                .withInitialCacheConfigurations(cacheConfigurations)
                .build();
    }
}
