package com.dmg.hkecom.common.cache;

import com.dmg.hkecom.IntegrationTestBase;
import com.dmg.hkecom.catalog.Category;
import com.dmg.hkecom.catalog.CategoryRepository;
import com.dmg.hkecom.catalog.CategoryService;
import com.dmg.hkecom.catalog.Product;
import com.dmg.hkecom.catalog.ProductRepository;
import com.dmg.hkecom.catalog.ProductService;
import com.dmg.hkecom.catalog.dto.CategoryRequest;
import com.dmg.hkecom.catalog.dto.ProductRequest;
import com.dmg.hkecom.inventory.InventoryItem;
import com.dmg.hkecom.inventory.InventoryItemRepository;
import com.dmg.hkecom.inventory.InventoryService;
import com.dmg.hkecom.warehouse.Warehouse;
import com.dmg.hkecom.warehouse.WarehouseRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class CachingIntegrationTest extends IntegrationTestBase {

    @Autowired
    private CategoryService categoryService;
    @Autowired
    private ProductService productService;
    @MockitoSpyBean
    private CategoryRepository categoryRepository;
    @MockitoSpyBean
    private ProductRepository productRepository;
    @Autowired
    private InventoryItemRepository inventoryItemRepository;
    @Autowired
    private InventoryService inventoryService;
    @Autowired
    private WarehouseRepository warehouseRepository;

    @Test
    void categoryGetIsCachedAcrossRepeatedCalls() {
        Category category = categoryRepository.save(Category.builder().name("Cache-Cat-" + System.nanoTime()).build());

        categoryService.get(category.getId());
        categoryService.get(category.getId());
        categoryService.get(category.getId());

        verify(categoryRepository, times(1)).findById(category.getId());
    }

    @Test
    void categoryCacheIsEvictedOnUpdate() {
        Category category = categoryRepository.save(Category.builder().name("Cache-Cat-Evict-" + System.nanoTime()).build());
        categoryService.get(category.getId());

        categoryService.update(category.getId(), new CategoryRequest("Renamed-" + System.nanoTime(), null));
        categoryService.get(category.getId());

        verify(categoryRepository, times(3)).findById(category.getId());
    }

    @Test
    void productGetIsCachedAcrossRepeatedCalls() {
        Category category = categoryRepository.save(Category.builder().name("Cache-Prod-Cat-" + System.nanoTime()).build());
        Product product = productRepository.save(Product.builder().sku("SKU-CACHE-" + System.nanoTime()).name("Widget")
                .price(BigDecimal.TEN).category(category).active(true).build());

        productService.get(product.getId());
        productService.get(product.getId());

        verify(productRepository, times(1)).findById(product.getId());
    }

    @Test
    void productCacheIsEvictedOnUpdate() {
        Category category = categoryRepository.save(Category.builder().name("Cache-Prod-Evict-Cat-" + System.nanoTime()).build());
        Product product = productRepository.save(Product.builder().sku("SKU-CACHE-EVICT-" + System.nanoTime()).name("Widget")
                .price(BigDecimal.TEN).category(category).active(true).build());
        productService.get(product.getId());

        productService.update(product.getId(), new ProductRequest("SKU-CACHE-EVICT-UPD-" + System.nanoTime(), "Widget2",
                null, BigDecimal.ONE, category.getId()));
        productService.get(product.getId());

        verify(productRepository, times(3)).findById(product.getId());
    }

    @Test
    void productAvailabilityIsNeverCachedAndAlwaysReflectsLiveStock() {
        Category category = categoryRepository.save(Category.builder().name("Cache-Avail-Cat-" + System.nanoTime()).build());
        Product product = productRepository.save(Product.builder().sku("SKU-AVAIL-" + System.nanoTime()).name("Widget")
                .price(BigDecimal.TEN).category(category).active(true).build());
        Warehouse warehouse = warehouseRepository.save(Warehouse.builder().name("Cache-Avail-WH-" + System.nanoTime()).build());
        InventoryItem item = inventoryItemRepository.save(InventoryItem.builder()
                .productId(product.getId()).warehouseId(warehouse.getId()).onHand(5).build());

        assertThat(inventoryService.totalAvailability(product.getId())).isEqualTo(5);

        item.setOnHand(9);
        inventoryItemRepository.save(item);

        assertThat(inventoryService.totalAvailability(product.getId())).isEqualTo(9);
    }
}
