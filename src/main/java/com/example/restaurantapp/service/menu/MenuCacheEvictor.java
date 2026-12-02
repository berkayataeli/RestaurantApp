package com.example.restaurantapp.service.menu;

import com.example.restaurantapp.config.CacheConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.DayOfWeek;
import java.util.Collection;
import java.util.EnumSet;

/**
 * Evicts menu cache entries after the surrounding transaction commits. Evicting before the
 * commit would let a concurrent reader load the old rows and put them straight back.
 * Only the affected restaurant's keys are evicted, never the whole cache.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MenuCacheEvictor {

    private final CacheManager cacheManager;

    /** Single source of the cache key format; also used by {@code @Cacheable} in MenuService. */
    public static String key(Long restaurantId, DayOfWeek dayOfWeek) {
        return restaurantId + ":" + dayOfWeek.name();
    }

    public void evictAfterCommit(Long restaurantId, DayOfWeek dayOfWeek) {
        evictAfterCommit(restaurantId, EnumSet.of(dayOfWeek));
    }

    /** A food change can affect every day's menu of the restaurant. */
    public void evictAllDaysAfterCommit(Long restaurantId) {
        evictAfterCommit(restaurantId, EnumSet.allOf(DayOfWeek.class));
    }

    private void evictAfterCommit(Long restaurantId, Collection<DayOfWeek> days) {
        Runnable evict = () -> evict(restaurantId, days);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evict.run();
                }
            });
        } else {
            evict.run();
        }
    }

    private void evict(Long restaurantId, Collection<DayOfWeek> days) {
        Cache cache = cacheManager.getCache(CacheConfig.MENU_CACHE);
        if (cache == null) {
            return;
        }
        for (DayOfWeek day : days) {
            try {
                cache.evict(key(restaurantId, day));
            } catch (RuntimeException e) {
                // The change is already committed; a failed evict only means the entry lives until its TTL.
                log.warn("Menu cache evict failed for {}: {}", key(restaurantId, day), e.toString());
            }
        }
        log.debug("Evicted menu cache restaurant={} days={}", restaurantId, days);
    }
}
