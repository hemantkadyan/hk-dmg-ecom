package com.dmg.hkecom.catalog;

import com.dmg.hkecom.catalog.dto.ProductRequest;
import com.dmg.hkecom.catalog.dto.ProductResponse;
import com.dmg.hkecom.common.exception.BadRequestException;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceImplTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private CategoryService categoryService;

    private ProductServiceImpl productService;

    @BeforeEach
    void setUp() {
        productService = new ProductServiceImpl(productRepository, categoryRepository, categoryService);
    }

    private Product product(Long id, String sku, String name, BigDecimal price, Category category, boolean active) {
        return Product.builder().id(id).sku(sku).name(name).price(price).category(category).active(active).build();
    }

    @Test
    void createsProductUnderExistingCategory() {
        ProductRequest request = new ProductRequest("SKU-1", "Phone", "desc", new BigDecimal("100.00"), 1L);
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(productRepository.existsBySkuIgnoreCase("SKU-1")).thenReturn(false);
        Category categoryRef = Category.builder().id(1L).name("Electronics").build();
        when(categoryRepository.getReferenceById(1L)).thenReturn(categoryRef);

        ProductResponse response = productService.create(request);

        assertThat(response.sku()).isEqualTo("SKU-1");
        assertThat(response.categoryId()).isEqualTo(1L);
        assertThat(response.active()).isTrue();
    }

    @Test
    void createRejectsUnknownCategory() {
        ProductRequest request = new ProductRequest("SKU-1", "Phone", "desc", BigDecimal.TEN, 99L);
        when(categoryRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> productService.create(request))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void createRejectsDuplicateSku() {
        ProductRequest request = new ProductRequest("SKU-1", "Phone", "desc", BigDecimal.TEN, 1L);
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(productRepository.existsBySkuIgnoreCase("SKU-1")).thenReturn(true);

        assertThatThrownBy(() -> productService.create(request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createTranslatesConcurrentDuplicateSaveIntoConflict() {
        ProductRequest request = new ProductRequest("SKU-1", "Phone", "desc", BigDecimal.TEN, 1L);
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(productRepository.existsBySkuIgnoreCase("SKU-1")).thenReturn(false);
        when(categoryRepository.getReferenceById(1L)).thenReturn(Category.builder().id(1L).build());
        when(productRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> productService.create(request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updatesProductFields() {
        Category category = Category.builder().id(1L).name("Electronics").build();
        Product existing = product(5L, "OLD-SKU", "Old Name", BigDecimal.ONE, category, true);
        when(productRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsById(2L)).thenReturn(true);
        when(productRepository.existsBySkuIgnoreCaseAndIdNot("NEW-SKU", 5L)).thenReturn(false);
        Category newCategory = Category.builder().id(2L).name("Gadgets").build();
        when(categoryRepository.getReferenceById(2L)).thenReturn(newCategory);

        ProductResponse response = productService.update(5L,
                new ProductRequest("NEW-SKU", "New Name", "new desc", new BigDecimal("50.00"), 2L));

        assertThat(response.sku()).isEqualTo("NEW-SKU");
        assertThat(response.name()).isEqualTo("New Name");
        assertThat(response.categoryId()).isEqualTo(2L);
    }

    @Test
    void updateRejectsUnknownProduct() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.update(99L, new ProductRequest("SKU", "N", null, BigDecimal.ONE, 1L)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateRejectsUnknownCategory() {
        Product existing = product(5L, "SKU", "Name", BigDecimal.ONE, Category.builder().id(1L).build(), true);
        when(productRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> productService.update(5L, new ProductRequest("SKU", "Name", null, BigDecimal.ONE, 99L)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateRejectsDuplicateSkuExcludingSelf() {
        Product existing = product(5L, "SKU", "Name", BigDecimal.ONE, Category.builder().id(1L).build(), true);
        when(productRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(productRepository.existsBySkuIgnoreCaseAndIdNot("DUP-SKU", 5L)).thenReturn(true);

        assertThatThrownBy(() -> productService.update(5L, new ProductRequest("DUP-SKU", "Name", null, BigDecimal.ONE, 1L)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void deleteSoftDeletesProduct() {
        Product existing = product(5L, "SKU", "Name", BigDecimal.ONE, Category.builder().id(1L).build(), true);
        when(productRepository.findById(5L)).thenReturn(Optional.of(existing));

        productService.delete(5L);

        assertThat(existing.isActive()).isFalse();
        org.mockito.Mockito.verify(productRepository).save(existing);
    }

    @Test
    void deleteRejectsUnknownProduct() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.delete(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void activateReactivatesProduct() {
        Product existing = product(5L, "SKU", "Name", BigDecimal.ONE, Category.builder().id(1L).build(), false);
        when(productRepository.findById(5L)).thenReturn(Optional.of(existing));

        productService.activate(5L);

        assertThat(existing.isActive()).isTrue();
        org.mockito.Mockito.verify(productRepository).save(existing);
    }

    @Test
    void activateRejectsUnknownProduct() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.activate(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void getReturnsProductRegardlessOfActiveFlag() {
        Product existing = product(5L, "SKU", "Name", BigDecimal.ONE, Category.builder().id(1L).build(), false);
        when(productRepository.findById(5L)).thenReturn(Optional.of(existing));

        ProductResponse response = productService.get(5L);

        assertThat(response.active()).isFalse();
    }

    @Test
    void getThrowsNotFoundForUnknownId() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.get(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void searchRejectsUnsupportedSortProperty() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by("passwordHash"));

        assertThatThrownBy(() -> productService.search(null, null, null, null, pageable))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void searchAcceptsWhitelistedSortProperty() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by("price"));
        Page<Product> page = new PageImpl<>(List.of());
        when(productRepository.findAll(org.mockito.ArgumentMatchers.<Specification<Product>>any(), org.mockito.ArgumentMatchers.eq(pageable)))
                .thenReturn(page);

        Page<ProductResponse> result = productService.search(null, null, null, null, pageable);

        assertThat(result.getContent()).isEmpty();
    }

    @Test
    void searchResolvesCategoryDescendantsWhenCategoryIdProvided() {
        Pageable pageable = PageRequest.of(0, 10);
        when(categoryService.categoryAndDescendantIds(1L)).thenReturn(List.of(1L, 2L, 3L));
        Page<Product> page = new PageImpl<>(List.of());
        when(productRepository.findAll(org.mockito.ArgumentMatchers.<Specification<Product>>any(), org.mockito.ArgumentMatchers.eq(pageable)))
                .thenReturn(page);

        productService.search("phone", 1L, new BigDecimal("10.00"), new BigDecimal("100.00"), pageable);

        org.mockito.Mockito.verify(categoryService).categoryAndDescendantIds(1L);
    }
}
