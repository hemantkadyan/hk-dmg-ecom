package com.dmg.hkecom.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

class ApiExceptionTest {

    @Test
    void notFoundExceptionCarriesStatusCodeAndMessage() {
        NotFoundException ex = new NotFoundException("missing");

        assertThat(ex.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(ex.getCode()).isEqualTo("NOT_FOUND");
        assertThat(ex.getMessage()).isEqualTo("missing");
    }

    @Test
    void notFoundExceptionOfBuildsStandardMessage() {
        NotFoundException ex = NotFoundException.of("Product", 42L);

        assertThat(ex.getMessage()).isEqualTo("Product with id 42 not found");
    }

    @Test
    void conflictExceptionCarriesStatusAndCode() {
        ConflictException ex = new ConflictException("duplicate");

        assertThat(ex.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(ex.getCode()).isEqualTo("CONFLICT");
        assertThat(ex.getMessage()).isEqualTo("duplicate");
    }

    @Test
    void businessRuleExceptionCarriesStatusAndCode() {
        BusinessRuleException ex = new BusinessRuleException("rule violated");

        assertThat(ex.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(ex.getCode()).isEqualTo("BUSINESS_RULE_VIOLATION");
        assertThat(ex.getMessage()).isEqualTo("rule violated");
    }

    @Test
    void badRequestExceptionCarriesStatusAndCode() {
        BadRequestException ex = new BadRequestException("bad input");

        assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(ex.getCode()).isEqualTo("BAD_REQUEST");
        assertThat(ex.getMessage()).isEqualTo("bad input");
    }
}
