package com.stagecontrol.common;

/**
 * Thrown when authentication credentials or token identity are invalid (HTTP 401).
 */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
