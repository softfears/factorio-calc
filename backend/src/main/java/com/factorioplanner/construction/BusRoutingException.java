package com.factorioplanner.construction;

/** An otherwise valid bus arrangement has no room for one of its connections. Try another arrangement. */
final class BusRoutingException extends IllegalStateException {
    BusRoutingException(String message) {
        super(message);
    }
}
