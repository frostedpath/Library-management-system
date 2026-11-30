package com.lms.util;

import java.util.Collection;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Shared input validation helpers used across models and services.
 */
public final class Validation {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private Validation() {
    }

    /**
     * Validates that a string is non-null, non-blank, and contains no line breaks.
     */
    public static String requireSingleLine(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " cannot be blank.");
        }
        String trimmed = value.trim();
        if (trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\r') >= 0) {
            throw new IllegalArgumentException(fieldName + " must be a single line.");
        }
        return trimmed;
    }

    /**
     * Validates an email address format after trimming.
     */
    public static String requireValidEmail(String email) {
        String trimmed = requireSingleLine(email, "Email");
        if (!EMAIL_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("Invalid email format: " + trimmed);
        }
        return trimmed;
    }

    /**
     * Validates that a numeric value is at least {@code min}.
     */
    public static int requireAtLeast(int value, int min, String fieldName) {
        if (value < min) {
            throw new IllegalArgumentException(fieldName + " must be at least " + min + ".");
        }
        return value;
    }

    /**
     * Validates that an object reference is non-null.
     */
    public static <T> T requireNonNull(T value, String fieldName) {
        return Objects.requireNonNull(value, fieldName + " cannot be null.");
    }

    /**
     * Generates the next sequential ID (e.g. M001, TXN-0001) without colliding with existing IDs.
     */
    public static String nextSequentialId(Collection<String> existingIds, String prefix, int digits) {
        int max = 0;
        for (String id : existingIds) {
            if (id != null && id.startsWith(prefix)) {
                String suffix = id.substring(prefix.length());
                if (suffix.matches("\\d+")) {
                    max = Math.max(max, Integer.parseInt(suffix));
                }
            }
        }
        String candidate;
        do {
            max++;
            candidate = prefix + String.format("%0" + digits + "d", max);
        } while (existingIds.contains(candidate));
        return candidate;
    }
}
