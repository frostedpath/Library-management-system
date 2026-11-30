package com.lms.service;

import com.lms.exception.BookNotFoundException;
import com.lms.exception.BookUnavailableException;
import com.lms.model.Book;
import com.lms.repository.Repository;
import com.lms.util.Validation;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Handles catalog operations for books: CRUD, validation, and search.
 */
public class BookService {

    private static final Comparator<Book> BOOK_ORDER =
            Comparator.comparing((Book b) -> b.getTitle().toLowerCase(Locale.ROOT))
                    .thenComparing(Book::getIsbn);

    private final Repository<Book, String> bookRepository;

    public BookService(Repository<Book, String> bookRepository) {
        this.bookRepository = Objects.requireNonNull(bookRepository, "Book repository cannot be null.");
    }

    public Book addBook(String isbn, String title, String author, int totalCopies) {
        String normalizedIsbn = Validation.requireSingleLine(isbn, "ISBN");
        if (bookRepository.existsById(normalizedIsbn)) {
            throw new IllegalArgumentException("Book with ISBN '" + normalizedIsbn + "' already exists.");
        }
        Book book = new Book(normalizedIsbn, title, author, totalCopies);
        return bookRepository.save(book);
    }

    public void removeBook(String isbn) throws BookNotFoundException, BookUnavailableException {
        Book book = getBookByIsbn(isbn);
        if (book.getBorrowedCopies() > 0) {
            throw new BookUnavailableException(
                    "Cannot remove '" + book.getTitle() + "' because "
                            + book.getBorrowedCopies() + " copy/copies are currently borrowed.");
        }
        bookRepository.deleteById(book.getIsbn());
    }

    public Book updateBook(String isbn, String newTitle, String newAuthor, int newTotalCopies)
            throws BookNotFoundException {
        Book book = getBookByIsbn(isbn);
        book.updateDetails(newTitle, newAuthor, newTotalCopies);
        return bookRepository.save(book);
    }

    public Book getBookByIsbn(String isbn) throws BookNotFoundException {
        String normalizedIsbn = Validation.requireSingleLine(isbn, "ISBN");
        return bookRepository.findById(normalizedIsbn)
                .orElseThrow(() -> new BookNotFoundException("No book found with ISBN: " + normalizedIsbn));
    }

    public List<Book> searchByTitle(String titleQuery) {
        String q = Validation.requireSingleLine(titleQuery, "Search query").toLowerCase(Locale.ROOT);
        return filterBooks(book -> book.getTitle().toLowerCase(Locale.ROOT).contains(q));
    }

    public List<Book> searchByAuthor(String authorQuery) {
        String q = Validation.requireSingleLine(authorQuery, "Search query").toLowerCase(Locale.ROOT);
        return filterBooks(book -> book.getAuthor().toLowerCase(Locale.ROOT).contains(q));
    }

    public List<Book> searchByIsbn(String isbnQuery) {
        String q = normalizeIsbnForSearch(Validation.requireSingleLine(isbnQuery, "Search query"));
        return filterBooks(book -> normalizeIsbnForSearch(book.getIsbn()).contains(q));
    }

    public List<Book> searchBooks(String query) {
        String raw = Validation.requireSingleLine(query, "Search query");
        String qLower = raw.toLowerCase(Locale.ROOT);
        String qIsbn = normalizeIsbnForSearch(raw);
        return filterBooks(book ->
                book.getTitle().toLowerCase(Locale.ROOT).contains(qLower)
                        || book.getAuthor().toLowerCase(Locale.ROOT).contains(qLower)
                        || normalizeIsbnForSearch(book.getIsbn()).contains(qIsbn));
    }

    public List<Book> listAllBooks() {
        return filterBooks(book -> true);
    }

    public Book saveBook(Book book) {
        return bookRepository.save(Validation.requireNonNull(book, "Book"));
    }

    private List<Book> filterBooks(Predicate<Book> predicate) {
        return bookRepository.findAll().stream()
                .filter(predicate)
                .sorted(BOOK_ORDER)
                .toList();
    }

    private static String normalizeIsbnForSearch(String isbn) {
        return isbn.replace("-", "").replace(" ", "").toLowerCase(Locale.ROOT);
    }
}

