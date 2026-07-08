package com.dmg.hkecom.common.exception;

import com.dmg.hkecom.common.error.FieldErrorDetail;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.List;

@Getter
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final List<FieldErrorDetail> details;

    protected ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, List.of());
    }

    protected ApiException(HttpStatus status, String code, String message, List<FieldErrorDetail> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details;
    }
}
