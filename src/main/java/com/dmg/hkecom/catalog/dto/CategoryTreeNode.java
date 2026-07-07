package com.dmg.hkecom.catalog.dto;

import java.util.List;

public record CategoryTreeNode(Long id, String name, List<CategoryTreeNode> children) {
}
