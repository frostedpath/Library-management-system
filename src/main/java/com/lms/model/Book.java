package com.lms.model;

import com.lms.exception.BookUnavailableException;
import com.lms.util.Validation;

import java.util.Objects;

/**
 * Represents a book in the library catalog along with copy availability.
 */
public class Book {

    private final String isbn;
    private String title;
    private String author;
    private int totalCopies;
    private int availableCopies;

    public Book(String isbn, String title, String author, int totalCopies) {
        this(isbn, title, author, totalCopies, totalCopies);
    }

    public Book(String isbn, String title, String author, int totalCopies, int availableCopies) {
        this.isbn = Validation.requireSingleLine(isbn, "ISBN");
        this.title = Validation.requireSingleLine(title, "Title");
        this.author = Validation.requireSingleLine(author, "Author");
        this.totalCopies = Validation.requireAtLeast(totalCopies, 1, "Total copies");
        if (availableCopies < 0 || availableCopies > this.totalCopies) {
            throw new IllegalArgumentException(
                    "Available copies must be between 0 and total copies (" + this.totalCopies + ").");
        }
        this.availableCopies = availableCopies;
    }

    public String getIsbn() {
        return isbn;
    }

    public String getTitle() {
        return title;
    }

    public String getAuthor() {
        return author;
    }

    public int getTotalCopies() {
        return totalCopies;
    }

    public int getAvailableCopies() {
        return availableCopies;
    }

    public int getBorrowedCopies() {
        return totalCopies - availableCopies;
    }

    public boolean isAvailable() {
        return availableCopies > 0;
    }

    /**
     * Updates mutable book metadata while preserving the count of currently borrowed copies.
     */
    public void updateDetails(String newTitle, String newAuthor, int newTotalCopies) {
        String validTitle = Validation.requireSingleLine(newTitle, "Title");
        String validAuthor = Validation.requireSingleLine(newAuthor, "Author");
        int borrowed = getBorrowedCopies();
        if (newTotalCopies < borrowed || newTotalCopies < 1) {
            throw new IllegalArgumentException(
                    "Total copies must be at least " + Math.max(1, borrowed)
                            + " (currently borrowed: " + borrowed + ").");
        }
        this.title = validTitle;
        this.author = validAuthor;
        this.totalCopies = newTotalCopies;
        this.availableCopies = newTotalCopies - borrowed;
    }

    /**
     * Marks one copy as borrowed.
     */
    public void borrowCopy() throws BookUnavailableException {
        if (!isAvailable()) {
            throw new BookUnavailableException(
                    "Book '" + title + "' (ISBN: " + isbn + ") has no available copies.");
        }
        availableCopies--;
    }

    /**
     * Marks one borrowed copy as returned.
     */
    public void returnCopy() {
        if (availableCopies >= totalCopies) {
            throw new IllegalStateException(
                    "All copies of book '" + title + "' (ISBN: " + isbn + ") are already in the library.");
        }
        availableCopies++;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Book other)) return false;
        return isbn.equals(other.isbn);
    }

    @Override
    public int hashCode() {
        return Objects.hash(isbn);
    }

    @Override
    public String toString() {
        return String.format("ISBN: %s | Title: %s | Author: %s | Available: %d/%d",
                isbn, title, author, availableCopies, totalCopies);
    }
}

