package com.erp.ticketing.common;

/**
 * Thrown when the caller can see a resource but lacks the permission for the change they asked
 * for. Handled by {@link GlobalExceptionHandler} and mapped to HTTP 403.
 */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
