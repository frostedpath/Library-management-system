package com.lms.exception;

/**
 * Thrown when a requested library member cannot be found.
 */
public class MemberNotFoundException extends Exception {

    private static final long serialVersionUID = 1L;

    public MemberNotFoundException(String message) {
        super(message);
    }
}

