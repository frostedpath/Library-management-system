package com.lms.model;

import com.lms.util.Validation;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Represents a single book borrow/return transaction and calculates overdue fines.
 */
public class Transaction {

    public static final int DEFAULT_LOAN_DAYS = 14;
    public static final long DAILY_FINE_INR = 2L;

    private final String transactionId;
    private final String bookIsbn;
    private final String memberId;
    private final LocalDate borrowDate;
    private final LocalDate dueDate;
    private LocalDate returnDate;
    private long fineAmount;

    public Transaction(String transactionId, String bookIsbn, String memberId, LocalDate borrowDate) {
        this(
                transactionId,
                bookIsbn,
                memberId,
                borrowDate,
                Validation.requireNonNull(borrowDate, "Borrow date").plusDays(DEFAULT_LOAN_DAYS),
                null,
                0L
        );
    }

    public Transaction(String transactionId,
                       String bookIsbn,
                       String memberId,
                       LocalDate borrowDate,
                       LocalDate dueDate,
                       LocalDate returnDate,
                       long fineAmount) {
        this.transactionId = Validation.requireSingleLine(transactionId, "Transaction ID");
        this.bookIsbn = Validation.requireSingleLine(bookIsbn, "Book ISBN");
        this.memberId = Validation.requireSingleLine(memberId, "Member ID");
        this.borrowDate = Validation.requireNonNull(borrowDate, "Borrow date");
        this.dueDate = Validation.requireNonNull(dueDate, "Due date");
        if (this.dueDate.isBefore(this.borrowDate)) {
            throw new IllegalArgumentException("Due date cannot be before borrow date.");
        }
        if (returnDate != null && returnDate.isBefore(this.borrowDate)) {
            throw new IllegalArgumentException("Return date cannot be before borrow date.");
        }
        if (fineAmount < 0) {
            throw new IllegalArgumentException("Fine amount cannot be negative.");
        }
        this.returnDate = returnDate;
        this.fineAmount = fineAmount;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public String getBookIsbn() {
        return bookIsbn;
    }

    public String getMemberId() {
        return memberId;
    }

    public LocalDate getBorrowDate() {
        return borrowDate;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public LocalDate getReturnDate() {
        return returnDate;
    }

    public long getFineAmount() {
        return fineAmount;
    }

    public boolean isReturned() {
        return returnDate != null;
    }

    /**
     * Returns whether this transaction is overdue relative to {@code asOfDate}
     * (or its actual return date if already returned).
     */
    public boolean isOverdue(LocalDate asOfDate) {
        return getOverdueDays(asOfDate) > 0;
    }

    /**
     * Computes the number of days past the due date as of {@code asOfDate}.
     */
    public long getOverdueDays(LocalDate asOfDate) {
        Validation.requireNonNull(asOfDate, "Reference date");
        LocalDate effectiveDate = isReturned() ? returnDate : asOfDate;
        if (!effectiveDate.isAfter(dueDate)) {
            return 0L;
        }
        return ChronoUnit.DAYS.between(dueDate, effectiveDate);
    }

    /**
     * Computes the fine in INR (₹2/day after the due date) as of {@code asOfDate}.
     */
    public long calculateFine(LocalDate asOfDate) {
        return getOverdueDays(asOfDate) * DAILY_FINE_INR;
    }

    /**
     * Completes this transaction on {@code returnDate} and locks in any accrued fine.
     */
    public long markReturned(LocalDate returnDate) {
        Validation.requireNonNull(returnDate, "Return date");
        if (isReturned()) {
            throw new IllegalStateException("Transaction " + transactionId + " is already returned.");
        }
        if (returnDate.isBefore(borrowDate)) {
            throw new IllegalArgumentException(
                    "Return date (" + returnDate + ") cannot be before borrow date (" + borrowDate + ").");
        }
        this.returnDate = returnDate;
        this.fineAmount = calculateFine(returnDate);
        return this.fineAmount;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Transaction other)) return false;
        return transactionId.equals(other.transactionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(transactionId);
    }

    @Override
    public String toString() {
        String status = isReturned()
                ? "Returned: " + returnDate + " | Fine: ₹" + fineAmount
                : "Active | Due: " + dueDate;
        return String.format("%s | ISBN: %s | Member: %s | Borrowed: %s | %s",
                transactionId, bookIsbn, memberId, borrowDate, status);
    }
}

