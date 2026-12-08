package com.stagecontrol.common;

/**
 * Thrown when a domain rule or state transition invariant is violated (HTTP 400).
 */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
