package com.lms.exception;

/**
 * Thrown when a book cannot be borrowed or removed due to unavailability.
 */
public class BookUnavailableException extends Exception {

    private static final long serialVersionUID = 1L;

    public BookUnavailableException(String message) {
        super(message);
    }
}

