package com.dmg.hkecom.inventory;

import com.dmg.hkecom.common.exception.ConflictException;
import lombok.Getter;

import java.util.List;

@Getter
public class InsufficientStockException extends ConflictException {

    private final List<ShortfallDetail> shortfalls;

    public InsufficientStockException(List<ShortfallDetail> shortfalls) {
        super("Insufficient stock for one or more items");
        this.shortfalls = shortfalls;
    }
}
