package com.dmg.hkecom.common.exception;

import com.dmg.hkecom.common.error.FieldErrorDetail;
import org.springframework.http.HttpStatus;

import java.util.List;

public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, "CONFLICT", message);
    }

    protected ConflictException(String message, List<FieldErrorDetail> details) {
        super(HttpStatus.CONFLICT, "CONFLICT", message, details);
    }
}
