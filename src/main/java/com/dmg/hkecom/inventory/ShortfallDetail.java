package com.dmg.hkecom.inventory;

public record ShortfallDetail(Long productId, int requested, int available) {
}
