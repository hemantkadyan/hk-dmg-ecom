package com.dmg.hkecom.common.cache;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * Caches catalog reads only (category tree/list/detail, product detail/search) — never
 * inventory availability, which must always reflect live stock.
 */
@Configuration
@EnableCaching
public class CacheConfig {

    public static final String CATEGORY_TREE = "categoryTree";
    public static final String CATEGORY_LIST = "categoryList";
    public static final String CATEGORY_BY_ID = "categoryById";
    public static final String PRODUCT_BY_ID = "productById";
    public static final String PRODUCT_SEARCH = "productSearch";

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager(
                CATEGORY_TREE, CATEGORY_LIST, CATEGORY_BY_ID, PRODUCT_BY_ID, PRODUCT_SEARCH);
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(1000)
                .expireAfterWrite(5, TimeUnit.MINUTES));
        return cacheManager;
    }
}
