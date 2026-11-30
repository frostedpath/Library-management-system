package com.lms.exception;

/**
 * Thrown when a member exceeds the maximum allowed active borrowed books limit.
 */
public class LimitExceededException extends Exception {

    private static final long serialVersionUID = 1L;

    public LimitExceededException(String message) {
        super(message);
    }
}

