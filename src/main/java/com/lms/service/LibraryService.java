package com.lms.service;

import com.lms.exception.BookNotFoundException;
import com.lms.exception.BookUnavailableException;
import com.lms.exception.LimitExceededException;
import com.lms.exception.MemberNotFoundException;
import com.lms.model.Book;
import com.lms.model.Member;
import com.lms.model.Transaction;
import com.lms.repository.Repository;
import com.lms.util.Validation;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Coordinates borrowing, returning, availability enforcement, borrow limits, and fine calculation.
 */
public class LibraryService {

    public static final int MAX_BORROW_LIMIT = 3;

    private static final Comparator<Transaction> TRANSACTION_ORDER =
            Comparator.comparing(Transaction::getDueDate)
                    .thenComparing(Transaction::getTransactionId);

    private final BookService bookService;
    private final MemberService memberService;
    private final Repository<Transaction, String> transactionRepository;

    public LibraryService(BookService bookService,
                          MemberService memberService,
                          Repository<Transaction, String> transactionRepository) {
        this.bookService = Objects.requireNonNull(bookService, "BookService cannot be null.");
        this.memberService = Objects.requireNonNull(memberService, "MemberService cannot be null.");
        this.transactionRepository = Objects.requireNonNull(
                transactionRepository, "Transaction repository cannot be null.");
    }

    public Transaction borrowBook(String memberId, String isbn)
            throws MemberNotFoundException, BookNotFoundException, BookUnavailableException, LimitExceededException {
        return borrowBook(memberId, isbn, LocalDate.now());
    }

    /**
     * Borrows one copy of a book for a member on {@code borrowDate} (due in 14 days).
     */
    public Transaction borrowBook(String memberId, String isbn, LocalDate borrowDate)
            throws MemberNotFoundException, BookNotFoundException, BookUnavailableException, LimitExceededException {
        Validation.requireNonNull(borrowDate, "Borrow date");
        Member member = memberService.getMemberById(memberId);
        Book book = bookService.getBookByIsbn(isbn);

        List<Transaction> activeForMember = getActiveTransactionsByMember(member.getMemberId());
        if (activeForMember.size() >= MAX_BORROW_LIMIT) {
            throw new LimitExceededException(
                    "Member '" + member.getName() + "' (" + member.getMemberId()
                            + ") has reached the limit of " + MAX_BORROW_LIMIT + " borrowed books.");
        }

        // Validate and decrement availability before persisting the new transaction.
        book.borrowCopy();
        bookService.saveBook(book);

        String txnId = generateNextTransactionId();
        Transaction transaction = new Transaction(txnId, book.getIsbn(), member.getMemberId(), borrowDate);
        return transactionRepository.save(transaction);
    }

    public Transaction returnBook(String memberId, String isbn)
            throws MemberNotFoundException, BookNotFoundException {
        return returnBook(memberId, isbn, LocalDate.now());
    }

    /**
     * Returns the oldest active borrow of {@code isbn} by {@code memberId} and calculates any overdue fine.
     */
    public Transaction returnBook(String memberId, String isbn, LocalDate returnDate)
            throws MemberNotFoundException, BookNotFoundException {
        Validation.requireNonNull(returnDate, "Return date");
        Member member = memberService.getMemberById(memberId);
        Book book = bookService.getBookByIsbn(isbn);

        Transaction activeTransaction = transactionRepository.findAll().stream()
                .filter(tx -> !tx.isReturned()
                        && tx.getMemberId().equals(member.getMemberId())
                        && tx.getBookIsbn().equals(book.getIsbn()))
                .min(Comparator.comparing(Transaction::getBorrowDate).thenComparing(Transaction::getTransactionId))
                .orElseThrow(() -> new IllegalStateException(
                        "Member '" + member.getMemberId() + "' does not have book '"
                                + book.getTitle() + "' (ISBN: " + book.getIsbn() + ") currently borrowed."));

        activeTransaction.markReturned(returnDate);
        book.returnCopy();
        bookService.saveBook(book);
        return transactionRepository.save(activeTransaction);
    }

    /**
     * Removes a member only if they have no unreturned books.
     */
    public void removeMember(String memberId) throws MemberNotFoundException {
        List<Transaction> activeBorrows = getActiveTransactionsByMember(memberId);
        if (!activeBorrows.isEmpty()) {
            throw new IllegalStateException(
                    "Cannot remove member '" + memberId + "' because they still have "
                            + activeBorrows.size() + " borrowed book(s).");
        }
        memberService.removeMember(memberId);
    }

    public List<Transaction> getActiveTransactionsByMember(String memberId) throws MemberNotFoundException {
        Member member = memberService.getMemberById(memberId);
        return transactionRepository.findAll().stream()
                .filter(tx -> !tx.isReturned() && tx.getMemberId().equals(member.getMemberId()))
                .sorted(TRANSACTION_ORDER)
                .toList();
    }

    public List<Transaction> getOverdueTransactions() {
        return getOverdueTransactions(LocalDate.now());
    }

    public List<Transaction> getOverdueTransactions(LocalDate asOfDate) {
        Validation.requireNonNull(asOfDate, "Reference date");
        return transactionRepository.findAll().stream()
                .filter(tx -> !tx.isReturned() && tx.isOverdue(asOfDate))
                .sorted(TRANSACTION_ORDER)
                .toList();
    }

    public List<Transaction> getAllTransactions() {
        return transactionRepository.findAll().stream()
                .sorted(Comparator.comparing(Transaction::getBorrowDate)
                        .thenComparing(Transaction::getTransactionId))
                .toList();
    }

    private String generateNextTransactionId() {
        List<String> existingIds = transactionRepository.findAll().stream()
                .map(Transaction::getTransactionId)
                .toList();
        return Validation.nextSequentialId(existingIds, "TXN-", 4);
    }
}

