package com.dmg.hkecom.catalog;

import com.dmg.hkecom.catalog.dto.CategoryRequest;
import com.dmg.hkecom.catalog.dto.CategoryResponse;
import com.dmg.hkecom.catalog.dto.CategoryTreeNode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface CategoryService {

    CategoryResponse create(CategoryRequest request);

    CategoryResponse update(Long id, CategoryRequest request);

    void delete(Long id);

    CategoryResponse get(Long id);

    Page<CategoryResponse> list(Pageable pageable);

    List<CategoryTreeNode> tree();

    List<Long> categoryAndDescendantIds(Long categoryId);
}
