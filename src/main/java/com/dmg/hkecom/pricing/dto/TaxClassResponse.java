package com.dmg.hkecom.pricing.dto;

import java.math.BigDecimal;

public record TaxClassResponse(Long id, String name, BigDecimal rate) {
}
