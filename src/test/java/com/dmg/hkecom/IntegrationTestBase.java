package com.dmg.hkecom;

import io.zonky.test.db.AutoConfigureEmbeddedDatabase;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.ActiveProfiles;

import static io.zonky.test.db.AutoConfigureEmbeddedDatabase.DatabaseProvider.ZONKY;
import static io.zonky.test.db.AutoConfigureEmbeddedDatabase.RefreshMode.AFTER_EACH_TEST_METHOD;

/**
 * Base class for integration tests: boots the full application against a real
 * embedded PostgreSQL instance (Zonky), with the database refreshed between test
 * methods for isolation. Flyway migrations run against the embedded database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureEmbeddedDatabase(provider = ZONKY, refresh = AFTER_EACH_TEST_METHOD)
public abstract class IntegrationTestBase {

    @Autowired
    private CacheManager cacheManager;

    // The Caffeine cache manager is a singleton bean reused across the whole suite's
    // shared Spring context, but Zonky wipes and re-migrates the database (resetting
    // auto-increment ids) between every test method — without this, a cached response
    // keyed by id=1 from one test would leak into an unrelated test's fresh id=1 row.
    @AfterEach
    void clearCaches() {
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }
}
