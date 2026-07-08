package com.dmg.hkecom.inventory;

import com.dmg.hkecom.common.error.FieldErrorDetail;
import com.dmg.hkecom.common.exception.ConflictException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.List;

@Getter
public class InsufficientStockException extends ConflictException {

    private final List<ShortfallDetail> shortfalls;

    public InsufficientStockException(List<ShortfallDetail> shortfalls) {
        super("Insufficient stock for one or more items", toDetails(shortfalls));
        this.shortfalls = shortfalls;
    }

    private static List<FieldErrorDetail> toDetails(List<ShortfallDetail> shortfalls) {
        return shortfalls.stream()
                .map(s -> new FieldErrorDetail("productId:" + s.productId(),
                        "requested %d, available %d".formatted(s.requested(), s.available())))
                .toList();
    }
}
