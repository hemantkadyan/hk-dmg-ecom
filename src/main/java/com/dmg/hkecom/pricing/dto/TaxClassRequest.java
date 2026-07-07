package com.dmg.hkecom.pricing.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * {@code rate} is a fraction (0.18 == 18%), not a percentage — kept consistent with
 * how it's stored and multiplied directly against a taxable amount.
 */
public record TaxClassRequest(
        @NotBlank @Size(max = 255) String name,
        @NotNull @DecimalMin("0.0") @DecimalMax("1.0") BigDecimal rate
) {
}
