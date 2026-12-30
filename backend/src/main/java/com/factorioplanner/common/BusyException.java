package com.factorioplanner.common;

/** Too much work is waiting already. The message is shown to the user. */
public class BusyException extends RuntimeException {

    public BusyException(String message) {
        super(message);
    }
}
