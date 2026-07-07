package com.dmg.hkecom.common.exception;

import org.springframework.http.HttpStatus;

public class NotFoundException extends ApiException {

    public NotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, "NOT_FOUND", message);
    }

    public static NotFoundException of(String entityName, Object id) {
        return new NotFoundException("%s with id %s not found".formatted(entityName, id));
    }
}
