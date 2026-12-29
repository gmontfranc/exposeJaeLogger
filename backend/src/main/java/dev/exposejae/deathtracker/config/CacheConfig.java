package dev.exposejae.deathtracker.config;

import java.time.Duration;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Warcraft Logs rate-limits the API by "points per hour", so we cache aggressively.
 * <ul>
 *   <li>{@link #RECENT_REPORTS}: short TTL, new runs show up as the player keeps playing.</li>
 *   <li>{@link #DEATH_TABLES}: long TTL, a finished fight in an uploaded report never changes.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class CacheConfig {

    public static final String RECENT_REPORTS = "recentReports";
    public static final String DEATH_TABLES = "deathTables";

    @Bean
    CacheManager cacheManager() {
        var cacheManager = new CaffeineCacheManager();
        cacheManager.registerCustomCache(RECENT_REPORTS, Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMinutes(5))
                .maximumSize(500)
                .recordStats()
                .build());
        cacheManager.registerCustomCache(DEATH_TABLES, Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofHours(24))
                .maximumSize(5_000)
                .recordStats()
                .build());
        return cacheManager;
    }
}
