package com.orbitaldeck.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class TelemetryCacheHelper {

    private static final Logger log = LoggerFactory.getLogger(TelemetryCacheHelper.class);

    private final CacheManager cacheManager;

    public TelemetryCacheHelper(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    public <T> Optional<T> get(String cacheName, Object key, Class<T> valueType) {
        try {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(cache.get(key, valueType));
        } catch (RuntimeException ex) {
            log.warn("Redis cache read failed for cache={} key={}: {}", cacheName, key, ex.getMessage());
            return Optional.empty();
        }
    }

    public void put(String cacheName, Object key, Object value) {
        if (value == null) {
            return;
        }
        try {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.put(key, value);
            }
        } catch (RuntimeException ex) {
            log.warn("Redis cache write failed for cache={} key={}: {}", cacheName, key, ex.getMessage());
        }
    }
}
