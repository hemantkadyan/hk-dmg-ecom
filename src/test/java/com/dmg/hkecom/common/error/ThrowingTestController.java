package com.dmg.hkecom.common.error;

import com.dmg.hkecom.common.exception.BusinessRuleException;
import com.dmg.hkecom.common.exception.ConflictException;
import com.dmg.hkecom.common.exception.NotFoundException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/**
 * Throwaway controller used only to drive {@link GlobalExceptionHandler} through every
 * mapped exception branch via real Spring MVC request processing.
 */
@RestController
class ThrowingTestController {

    // A real Set<ConstraintViolation<?>> is produced by hand here because Spring's
    // method-parameter validation (@Validated + @RequestParam) only fires through an
    // AOP proxy that standalone MockMvc setup doesn't create for a plain `new` instance.
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @GetMapping("/test/not-found")
    String notFound() {
        throw NotFoundException.of("Product", 42L);
    }

    @GetMapping("/test/conflict")
    String conflict() {
        throw new ConflictException("Duplicate SKU");
    }

    @GetMapping("/test/business-rule")
    String businessRule() {
        throw new BusinessRuleException("Insufficient stock");
    }

    @PostMapping("/test/valid-body")
    String validBody(@Valid @RequestBody TestPayload payload) {
        return payload.name();
    }

    @GetMapping("/test/constraint")
    String constraint(@RequestParam int quantity) {
        Set<ConstraintViolation<Quantity>> violations = validator.validate(new Quantity(quantity));
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        return "ok:" + quantity;
    }

    @GetMapping("/test/missing-param")
    String missingParam(@RequestParam String required) {
        return required;
    }

    @GetMapping("/test/missing-header")
    String missingHeader(@RequestHeader("Idempotency-Key") String key) {
        return key;
    }

    @GetMapping("/test/type-mismatch")
    String typeMismatch(@RequestParam int count) {
        return "count:" + count;
    }

    @GetMapping("/test/auth")
    String auth() {
        throw new BadCredentialsException("Bad credentials");
    }

    @GetMapping("/test/access-denied")
    String accessDenied() {
        throw new AccessDeniedException("Denied");
    }

    @GetMapping("/test/unexpected")
    String unexpected() {
        throw new IllegalStateException("boom");
    }

    record TestPayload(@NotBlank String name) {
    }

    record Quantity(@Min(1) int value) {
    }
}
