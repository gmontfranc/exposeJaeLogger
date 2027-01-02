package dev.exposejae.deathtracker.config;

import java.time.Duration;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * In-memory caches (Caffeine) for data that changes. Data that never changes (the fights and deaths of an
 * uploaded report) goes to the database instead, see {@code ReportStore}.
 * <ul>
 *   <li>{@link #REPORT_LISTS}: a character's list of recent reports. Short TTL: new keys show up as the player
 *       keeps playing.</li>
 *   <li>{@link #ZONES}: Warcraft Logs zones, used to find the current Mythic+ season and its dungeons.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class CacheConfig {

    public static final String REPORT_LISTS = "reportLists";
    public static final String ZONES = "zones";

    @Bean
    CacheManager cacheManager() {
        var cacheManager = new CaffeineCacheManager();
        cacheManager.registerCustomCache(REPORT_LISTS, Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMinutes(5))
                .maximumSize(500)
                .recordStats()
                .build());
        cacheManager.registerCustomCache(ZONES, Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofHours(12))
                .maximumSize(10)
                .recordStats()
                .build());
        return cacheManager;
    }
}
