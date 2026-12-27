package com.factorioplanner.common;

/** Somebody else changed the resource since it was read. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
