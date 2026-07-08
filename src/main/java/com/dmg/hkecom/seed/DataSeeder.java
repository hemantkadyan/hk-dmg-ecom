package com.dmg.hkecom.seed;

import com.dmg.hkecom.catalog.CategoryService;
import com.dmg.hkecom.catalog.ProductService;
import com.dmg.hkecom.catalog.dto.CategoryRequest;
import com.dmg.hkecom.catalog.dto.CategoryResponse;
import com.dmg.hkecom.catalog.dto.ProductRequest;
import com.dmg.hkecom.catalog.dto.ProductResponse;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.inventory.dto.StockAdjustmentRequest;
import com.dmg.hkecom.pricing.CouponService;
import com.dmg.hkecom.pricing.DiscountScope;
import com.dmg.hkecom.pricing.DiscountService;
import com.dmg.hkecom.pricing.DiscountType;
import com.dmg.hkecom.pricing.TaxService;
import com.dmg.hkecom.pricing.dto.CouponRequest;
import com.dmg.hkecom.pricing.dto.DiscountRequest;
import com.dmg.hkecom.pricing.dto.TaxClassRequest;
import com.dmg.hkecom.pricing.dto.TaxClassResponse;
import com.dmg.hkecom.user.Role;
import com.dmg.hkecom.user.User;
import com.dmg.hkecom.user.UserRepository;
import com.dmg.hkecom.warehouse.Warehouse;
import com.dmg.hkecom.warehouse.WarehouseRepository;
import com.dmg.hkecom.warehouse.WarehouseService;
import com.dmg.hkecom.warehouse.dto.WarehouseRequest;
import com.dmg.hkecom.warehouse.dto.WarehouseResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Demo data for local exploration and video walkthroughs — only active under the
 * "seed" Spring profile, never in "test" or production. Guarded by a single
 * already-seeded check so re-running the app with the profile enabled is a no-op.
 */
@Component
@Profile("seed")
@RequiredArgsConstructor
public class DataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);
    private static final String SEED_MARKER_EMAIL = "customer1@hkecom.local";
    private static final String SEED_PASSWORD = "Password123!";

    private final CategoryService categoryService;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final InventoryService inventoryService;
    private final DiscountService discountService;
    private final CouponService couponService;
    private final TaxService taxService;
    private final UserRepository userRepository;
    private final WarehouseRepository warehouseRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.existsByEmail(SEED_MARKER_EMAIL)) {
            log.info("Seed data already present; skipping");
            return;
        }

        WarehouseResponse warehouseNorth = warehouseService.create(new WarehouseRequest("Warehouse North", "123 North St"));
        WarehouseResponse warehouseSouth = warehouseService.create(new WarehouseRequest("Warehouse South", "456 South Ave"));

        createUser("staff-north@hkecom.local", "North Staff", Role.WAREHOUSE_STAFF, warehouseNorth.id());
        createUser("staff-south@hkecom.local", "South Staff", Role.WAREHOUSE_STAFF, warehouseSouth.id());
        createUser(SEED_MARKER_EMAIL, "Demo Customer One", Role.CUSTOMER, null);
        createUser("customer2@hkecom.local", "Demo Customer Two", Role.CUSTOMER, null);

        CategoryResponse electronics = categoryService.create(new CategoryRequest("Electronics", null));
        CategoryResponse phones = categoryService.create(new CategoryRequest("Phones", electronics.id()));
        CategoryResponse laptops = categoryService.create(new CategoryRequest("Laptops", electronics.id()));
        CategoryResponse apparel = categoryService.create(new CategoryRequest("Apparel", null));

        TaxClassResponse standardTax = taxService.createTaxClass(new TaxClassRequest("Standard GST", new BigDecimal("0.18")));
        taxService.assignCategoryTax(electronics.id(), standardTax.id());

        ProductResponse phone = productService.create(new ProductRequest("SKU-PHONE-A", "Aster Phone X1",
                "A reliable everyday smartphone", new BigDecimal("15000.00"), phones.id()));
        ProductResponse laptop = productService.create(new ProductRequest("SKU-LAPTOP-A", "Aster Laptop Pro",
                "14-inch productivity laptop", new BigDecimal("55000.00"), laptops.id()));
        ProductResponse shirt = productService.create(new ProductRequest("SKU-SHIRT-A", "Classic Cotton Shirt",
                "Everyday cotton shirt", new BigDecimal("799.00"), apparel.id()));

        stock(warehouseNorth.id(), phone.id(), 50);
        stock(warehouseSouth.id(), phone.id(), 30);
        stock(warehouseNorth.id(), laptop.id(), 20);
        stock(warehouseSouth.id(), shirt.id(), 100);

        discountService.create(new DiscountRequest("Electronics Launch Discount", DiscountType.PERCENTAGE,
                new BigDecimal("0.10"), DiscountScope.CATEGORY, electronics.id(),
                Instant.now().minus(1, ChronoUnit.DAYS), Instant.now().plus(90, ChronoUnit.DAYS)));
        couponService.create(new CouponRequest("WELCOME10", DiscountType.PERCENTAGE, new BigDecimal("0.10"),
                Instant.now().minus(1, ChronoUnit.DAYS), Instant.now().plus(90, ChronoUnit.DAYS),
                BigDecimal.ZERO, 1000, 1));

        log.info("Seed data created: 2 warehouses, 2 staff, 2 customers, 4 categories, 3 products, 1 discount, 1 coupon");
    }

    private void createUser(String email, String fullName, Role role, Long warehouseId) {
        Warehouse warehouse = warehouseId != null ? warehouseRepository.getReferenceById(warehouseId) : null;
        userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(SEED_PASSWORD))
                .fullName(fullName)
                .role(role)
                .warehouse(warehouse)
                .build());
    }

    private void stock(Long warehouseId, Long productId, int quantity) {
        inventoryService.adjustStock(warehouseId, productId, new StockAdjustmentRequest(quantity, "Initial seed stock"), "seed@hkecom.local");
    }
}
