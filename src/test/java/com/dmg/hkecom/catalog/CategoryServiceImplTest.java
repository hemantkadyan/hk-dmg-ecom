package com.dmg.hkecom.catalog;

import com.dmg.hkecom.catalog.dto.CategoryRequest;
import com.dmg.hkecom.catalog.dto.CategoryResponse;
import com.dmg.hkecom.catalog.dto.CategoryTreeNode;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CategoryServiceImplTest {

    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private ProductRepository productRepository;

    private CategoryServiceImpl categoryService;

    @BeforeEach
    void setUp() {
        categoryService = new CategoryServiceImpl(categoryRepository, productRepository);
    }

    private Category category(Long id, String name, Category parent) {
        return Category.builder().id(id).name(name).parent(parent).build();
    }

    @Test
    void createsRootCategory() {
        CategoryRequest request = new CategoryRequest("Electronics", null);
        when(categoryRepository.existsByParentIsNullAndNameIgnoreCase("Electronics")).thenReturn(false);

        CategoryResponse response = categoryService.create(request);

        assertThat(response.name()).isEqualTo("Electronics");
        assertThat(response.parentId()).isNull();
    }

    @Test
    void createsNestedCategoryUnderExistingParent() {
        CategoryRequest request = new CategoryRequest("Phones", 1L);
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(categoryRepository.findParentId(1L)).thenReturn(Optional.empty());
        when(categoryRepository.existsByParentIdAndNameIgnoreCase(1L, "Phones")).thenReturn(false);
        Category parentRef = category(1L, "Electronics", null);
        when(categoryRepository.getReferenceById(1L)).thenReturn(parentRef);

        CategoryResponse response = categoryService.create(request);

        assertThat(response.name()).isEqualTo("Phones");
        assertThat(response.parentId()).isEqualTo(1L);
    }

    @Test
    void createRejectsNonExistentParent() {
        CategoryRequest request = new CategoryRequest("Phones", 99L);
        when(categoryRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> categoryService.create(request))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void createRejectsDuplicateRootName() {
        CategoryRequest request = new CategoryRequest("Electronics", null);
        when(categoryRepository.existsByParentIsNullAndNameIgnoreCase("Electronics")).thenReturn(true);

        assertThatThrownBy(() -> categoryService.create(request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createRejectsDuplicateNameUnderSameParent() {
        CategoryRequest request = new CategoryRequest("Phones", 1L);
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(categoryRepository.findParentId(1L)).thenReturn(Optional.empty());
        when(categoryRepository.existsByParentIdAndNameIgnoreCase(1L, "Phones")).thenReturn(true);

        assertThatThrownBy(() -> categoryService.create(request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createTranslatesConcurrentDuplicateSaveIntoConflict() {
        CategoryRequest request = new CategoryRequest("Electronics", null);
        when(categoryRepository.existsByParentIsNullAndNameIgnoreCase("Electronics")).thenReturn(false);
        when(categoryRepository.save(any())).thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> categoryService.create(request))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updatesNameAndReparents() {
        Category existing = category(2L, "Phones", category(1L, "Electronics", null));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsById(3L)).thenReturn(true);
        when(categoryRepository.findParentId(3L)).thenReturn(Optional.empty());
        when(categoryRepository.existsByParentIdAndNameIgnoreCaseAndIdNot(3L, "Smartphones", 2L)).thenReturn(false);
        Category newParentRef = category(3L, "Gadgets", null);
        when(categoryRepository.getReferenceById(3L)).thenReturn(newParentRef);

        CategoryResponse response = categoryService.update(2L, new CategoryRequest("Smartphones", 3L));

        assertThat(response.name()).isEqualTo("Smartphones");
        assertThat(response.parentId()).isEqualTo(3L);
    }

    @Test
    void updateMovesCategoryToRootLevel() {
        Category existing = category(2L, "Phones", category(1L, "Electronics", null));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsByParentIsNullAndNameIgnoreCaseAndIdNot("Phones", 2L)).thenReturn(false);

        CategoryResponse response = categoryService.update(2L, new CategoryRequest("Phones", null));

        assertThat(response.parentId()).isNull();
    }

    @Test
    void updateRejectsUnknownCategory() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.update(99L, new CategoryRequest("X", null)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateRejectsSelfAsParent() {
        Category existing = category(1L, "Electronics", null);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> categoryService.update(1L, new CategoryRequest("Electronics", 1L)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updateRejectsMovingCategoryUnderItsOwnDescendant() {
        // Hierarchy: A(1) -> B(2) -> C(3). Attempt to reparent A under C must be rejected.
        Category categoryA = category(1L, "A", null);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(categoryA));
        when(categoryRepository.existsById(3L)).thenReturn(true);
        when(categoryRepository.findParentId(3L)).thenReturn(Optional.of(2L));
        when(categoryRepository.findParentId(2L)).thenReturn(Optional.of(1L));

        assertThatThrownBy(() -> categoryService.update(1L, new CategoryRequest("A", 3L)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updateRejectsNonExistentNewParent() {
        Category existing = category(1L, "Electronics", null);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> categoryService.update(1L, new CategoryRequest("Electronics", 99L)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void updateRejectsDuplicateRootNameExcludingSelf() {
        Category existing = category(1L, "Electronics", null);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(categoryRepository.existsByParentIsNullAndNameIgnoreCaseAndIdNot("Gadgets", 1L)).thenReturn(true);

        assertThatThrownBy(() -> categoryService.update(1L, new CategoryRequest("Gadgets", null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void deleteRemovesLeafCategory() {
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(categoryRepository.existsByParentId(1L)).thenReturn(false);
        when(productRepository.existsByCategoryId(1L)).thenReturn(false);

        categoryService.delete(1L);

        org.mockito.Mockito.verify(categoryRepository).deleteById(1L);
    }

    @Test
    void deleteRejectsUnknownCategory() {
        when(categoryRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> categoryService.delete(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteRejectsCategoryWithChildren() {
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(categoryRepository.existsByParentId(1L)).thenReturn(true);

        assertThatThrownBy(() -> categoryService.delete(1L))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void deleteRejectsCategoryWithProducts() {
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(categoryRepository.existsByParentId(1L)).thenReturn(false);
        when(productRepository.existsByCategoryId(1L)).thenReturn(true);

        assertThatThrownBy(() -> categoryService.delete(1L))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void getReturnsCategoryResponse() {
        Category existing = category(1L, "Electronics", null);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(existing));

        CategoryResponse response = categoryService.get(1L);

        assertThat(response).isEqualTo(new CategoryResponse(1L, "Electronics", null));
    }

    @Test
    void getThrowsNotFoundForUnknownId() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.get(99L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void listMapsPageOfEntitiesToResponses() {
        Category existing = category(1L, "Electronics", null);
        Pageable pageable = PageRequest.of(0, 10);
        Page<Category> page = new PageImpl<>(List.of(existing), pageable, 1);
        when(categoryRepository.findAll(pageable)).thenReturn(page);

        Page<CategoryResponse> result = categoryService.list(pageable);

        assertThat(result.getContent()).containsExactly(new CategoryResponse(1L, "Electronics", null));
    }

    @Test
    void treeBuildsNestedStructureFromFlatList() {
        Category electronics = category(1L, "Electronics", null);
        Category phones = category(2L, "Phones", electronics);
        Category smartphones = category(3L, "Smartphones", phones);
        Category clothing = category(4L, "Clothing", null);
        when(categoryRepository.findAll()).thenReturn(List.of(electronics, phones, smartphones, clothing));

        List<CategoryTreeNode> tree = categoryService.tree();

        assertThat(tree).hasSize(2);
        CategoryTreeNode electronicsNode = tree.stream().filter(n -> n.id().equals(1L)).findFirst().orElseThrow();
        assertThat(electronicsNode.children()).hasSize(1);
        CategoryTreeNode phonesNode = electronicsNode.children().get(0);
        assertThat(phonesNode.id()).isEqualTo(2L);
        assertThat(phonesNode.children()).hasSize(1);
        assertThat(phonesNode.children().get(0).id()).isEqualTo(3L);
        CategoryTreeNode clothingNode = tree.stream().filter(n -> n.id().equals(4L)).findFirst().orElseThrow();
        assertThat(clothingNode.children()).isEmpty();
    }

    @Test
    void categoryAndDescendantIdsIncludesSelfAndAllNestedChildren() {
        Category electronics = category(1L, "Electronics", null);
        Category phones = category(2L, "Phones", electronics);
        Category smartphones = category(3L, "Smartphones", phones);
        Category clothing = category(4L, "Clothing", null);
        when(categoryRepository.existsById(1L)).thenReturn(true);
        when(categoryRepository.findAll()).thenReturn(List.of(electronics, phones, smartphones, clothing));

        List<Long> ids = categoryService.categoryAndDescendantIds(1L);

        assertThat(ids).containsExactlyInAnyOrder(1L, 2L, 3L);
    }

    @Test
    void categoryAndDescendantIdsRejectsUnknownCategory() {
        when(categoryRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> categoryService.categoryAndDescendantIds(99L))
                .isInstanceOf(NotFoundException.class);
    }
}
