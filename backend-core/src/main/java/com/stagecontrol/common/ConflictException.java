package com.stagecontrol.common;

/**
 * Thrown when creating or updating a resource violates uniqueness or state invariants (HTTP 409).
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
