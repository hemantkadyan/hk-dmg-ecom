package com.dmg.hkecom.seed;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.catalog.CategoryRepository;
import com.dmg.hkecom.catalog.ProductRepository;
import com.dmg.hkecom.user.UserRepository;
import com.dmg.hkecom.warehouse.WarehouseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@ActiveProfiles("seed")
class DataSeederIntegrationTest extends IntegrationTestBase {

    @Autowired
    private DataSeeder dataSeeder;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private WarehouseRepository warehouseRepository;

    @Test
    void seederIsIdempotentAndCreatesExpectedDemoData() {
        assertThat(warehouseRepository.count()).isGreaterThanOrEqualTo(2);
        assertThat(categoryRepository.count()).isGreaterThanOrEqualTo(4);
        assertThat(productRepository.count()).isGreaterThanOrEqualTo(3);
        assertThat(userRepository.existsByEmail("customer1@hkecom.local")).isTrue();

        long usersBefore = userRepository.count();
        long warehousesBefore = warehouseRepository.count();
        long categoriesBefore = categoryRepository.count();
        long productsBefore = productRepository.count();

        dataSeeder.run(null);

        assertThat(userRepository.count()).isEqualTo(usersBefore);
        assertThat(warehouseRepository.count()).isEqualTo(warehousesBefore);
        assertThat(categoryRepository.count()).isEqualTo(categoriesBefore);
        assertThat(productRepository.count()).isEqualTo(productsBefore);
    }
}
