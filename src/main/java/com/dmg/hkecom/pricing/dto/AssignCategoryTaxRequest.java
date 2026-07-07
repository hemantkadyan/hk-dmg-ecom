package com.dmg.hkecom.pricing.dto;

import jakarta.validation.constraints.NotNull;

public record AssignCategoryTaxRequest(@NotNull Long taxClassId) {
}
