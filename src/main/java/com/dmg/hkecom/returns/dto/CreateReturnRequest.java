package com.dmg.hkecom.returns.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record CreateReturnRequest(
        @NotEmpty @Valid List<ReturnItemLine> items,
        String reason
) {
}
