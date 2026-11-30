package com.lms.exception;

/**
 * Thrown when a requested book cannot be found in the library catalog.
 */
public class BookNotFoundException extends Exception {

    private static final long serialVersionUID = 1L;

    public BookNotFoundException(String message) {
        super(message);
    }
}

