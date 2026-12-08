package com.stagecontrol.common;

/**
 * Thrown when a requested resource does not exist within the caller's tenant scope (HTTP 404).
 */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
