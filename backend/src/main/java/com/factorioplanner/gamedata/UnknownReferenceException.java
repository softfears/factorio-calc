package com.factorioplanner.gamedata;

/** The dataset has no element with the given id. */
public class UnknownReferenceException extends RuntimeException {

    public UnknownReferenceException(String kind, String id) {
        super("Nie ma takiego elementu w danych gry (" + kind + "): " + id);
    }
}
