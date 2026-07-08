package com.dmg.hkecom.catalog;

import com.dmg.hkecom.catalog.dto.CategoryRequest;
import com.dmg.hkecom.catalog.dto.CategoryResponse;
import com.dmg.hkecom.catalog.dto.CategoryTreeNode;
import com.dmg.hkecom.common.cache.CacheConfig;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.CATEGORY_TREE, allEntries = true),
            @CacheEvict(value = CacheConfig.CATEGORY_LIST, allEntries = true),
            @CacheEvict(value = CacheConfig.CATEGORY_BY_ID, allEntries = true)
    })
    public CategoryResponse create(CategoryRequest request) {
        assertParentIsValid(null, request.parentId());
        assertNameAvailable(null, request.parentId(), request.name());

        Category category = Category.builder()
                .name(request.name())
                .parent(request.parentId() != null ? categoryRepository.getReferenceById(request.parentId()) : null)
                .build();
        saveOrTranslateConflict(category, request.name());
        return toResponse(category);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.CATEGORY_TREE, allEntries = true),
            @CacheEvict(value = CacheConfig.CATEGORY_LIST, allEntries = true),
            @CacheEvict(value = CacheConfig.CATEGORY_BY_ID, allEntries = true)
    })
    public CategoryResponse update(Long id, CategoryRequest request) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> NotFoundException.of("Category", id));

        assertParentIsValid(id, request.parentId());
        assertNameAvailable(id, request.parentId(), request.name());

        category.setName(request.name());
        category.setParent(request.parentId() != null ? categoryRepository.getReferenceById(request.parentId()) : null);
        saveOrTranslateConflict(category, request.name());
        return toResponse(category);
    }

    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.CATEGORY_TREE, allEntries = true),
            @CacheEvict(value = CacheConfig.CATEGORY_LIST, allEntries = true),
            @CacheEvict(value = CacheConfig.CATEGORY_BY_ID, allEntries = true)
    })
    public void delete(Long id) {
        if (!categoryRepository.existsById(id)) {
            throw NotFoundException.of("Category", id);
        }
        if (categoryRepository.existsByParentId(id)) {
            throw new ConflictException("Category has subcategories and cannot be deleted");
        }
        if (productRepository.existsByCategoryId(id)) {
            throw new ConflictException("Category has products and cannot be deleted");
        }
        categoryRepository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CATEGORY_BY_ID, key = "#id")
    public CategoryResponse get(Long id) {
        return categoryRepository.findById(id)
                .map(this::toResponse)
                .orElseThrow(() -> NotFoundException.of("Category", id));
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CATEGORY_LIST, key = "#pageable.toString()")
    public Page<CategoryResponse> list(Pageable pageable) {
        return categoryRepository.findAll(pageable).map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(CacheConfig.CATEGORY_TREE)
    public List<CategoryTreeNode> tree() {
        List<Category> all = categoryRepository.findAll();
        Map<Long, List<Category>> byParentId = new HashMap<>();
        List<Category> roots = new ArrayList<>();
        for (Category category : all) {
            Long parentId = category.getParent() != null ? category.getParent().getId() : null;
            if (parentId == null) {
                roots.add(category);
            } else {
                byParentId.computeIfAbsent(parentId, key -> new ArrayList<>()).add(category);
            }
        }
        return roots.stream().map(root -> buildNode(root, byParentId)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> categoryAndDescendantIds(Long categoryId) {
        if (!categoryRepository.existsById(categoryId)) {
            throw NotFoundException.of("Category", categoryId);
        }
        Map<Long, List<Long>> childIdsByParentId = new HashMap<>();
        for (Category category : categoryRepository.findAll()) {
            Long parentId = category.getParent() != null ? category.getParent().getId() : null;
            if (parentId != null) {
                childIdsByParentId.computeIfAbsent(parentId, key -> new ArrayList<>()).add(category.getId());
            }
        }
        List<Long> result = new ArrayList<>();
        Deque<Long> pending = new ArrayDeque<>();
        pending.push(categoryId);
        while (!pending.isEmpty()) {
            Long current = pending.pop();
            result.add(current);
            for (Long childId : childIdsByParentId.getOrDefault(current, List.of())) {
                pending.push(childId);
            }
        }
        return result;
    }

    private CategoryTreeNode buildNode(Category category, Map<Long, List<Category>> byParentId) {
        List<CategoryTreeNode> children = byParentId.getOrDefault(category.getId(), List.of()).stream()
                .map(child -> buildNode(child, byParentId))
                .toList();
        return new CategoryTreeNode(category.getId(), category.getName(), children);
    }

    private void saveOrTranslateConflict(Category category, String name) {
        try {
            categoryRepository.save(category);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("A category named '%s' already exists under this parent".formatted(name));
        }
    }

    private void assertParentIsValid(Long categoryId, Long parentId) {
        if (parentId == null) {
            return;
        }
        if (parentId.equals(categoryId)) {
            throw new ConflictException("A category cannot be its own parent");
        }
        if (!categoryRepository.existsById(parentId)) {
            throw NotFoundException.of("Category", parentId);
        }
        Long currentId = categoryRepository.findParentId(parentId).orElse(null);
        while (currentId != null) {
            if (currentId.equals(categoryId)) {
                throw new ConflictException("Moving category under its own descendant would create a cycle");
            }
            currentId = categoryRepository.findParentId(currentId).orElse(null);
        }
    }

    private void assertNameAvailable(Long categoryId, Long parentId, String name) {
        boolean exists = (parentId == null)
                ? (categoryId == null
                    ? categoryRepository.existsByParentIsNullAndNameIgnoreCase(name)
                    : categoryRepository.existsByParentIsNullAndNameIgnoreCaseAndIdNot(name, categoryId))
                : (categoryId == null
                    ? categoryRepository.existsByParentIdAndNameIgnoreCase(parentId, name)
                    : categoryRepository.existsByParentIdAndNameIgnoreCaseAndIdNot(parentId, name, categoryId));
        if (exists) {
            throw new ConflictException("A category named '%s' already exists under this parent".formatted(name));
        }
    }

    private CategoryResponse toResponse(Category category) {
        Long parentId = category.getParent() != null ? category.getParent().getId() : null;
        return new CategoryResponse(category.getId(), category.getName(), parentId);
    }
}
