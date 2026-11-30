package com.lms.service;

import com.lms.exception.BookNotFoundException;
import com.lms.exception.BookUnavailableException;
import com.lms.exception.LimitExceededException;
import com.lms.exception.MemberNotFoundException;
import com.lms.model.Book;
import com.lms.model.Member;
import com.lms.model.Transaction;
import com.lms.persistence.CsvDataStore;
import com.lms.repository.InMemoryRepository;
import com.lms.repository.Repository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LibraryServiceTest {

    private Repository<Book, String> bookRepository;
    private Repository<Member, String> memberRepository;
    private Repository<Transaction, String> transactionRepository;
    private BookService bookService;
    private MemberService memberService;
    private LibraryService libraryService;

    @BeforeEach
    void setUp() {
        bookRepository = new InMemoryRepository<>(Book::getIsbn);
        memberRepository = new InMemoryRepository<>(Member::getMemberId);
        transactionRepository = new InMemoryRepository<>(Transaction::getTransactionId);

        bookService = new BookService(bookRepository);
        memberService = new MemberService(memberRepository);
        libraryService = new LibraryService(bookService, memberService, transactionRepository);

        bookService.addBook("ISBN-1", "Clean Code", "Robert C. Martin", 2);
        bookService.addBook("ISBN-2", "Effective Java", "Joshua Bloch", 1);
        bookService.addBook("ISBN-3", "Design Patterns", "Erich Gamma", 1);
        bookService.addBook("ISBN-4", "Refactoring", "Martin Fowler", 1);

        memberService.registerMember("M001", "Aarav Sharma", "aarav@example.com");
        memberService.registerMember("M002", "Priya Patel", "priya@example.com");
    }

    @Test
    void borrowSetsFourteenDayDueDateAndDecrementsAvailability() throws Exception {
        LocalDate borrowDate = LocalDate.of(2026, 11, 1);
        Transaction tx = libraryService.borrowBook("M001", "ISBN-1", borrowDate);

        assertEquals(borrowDate, tx.getBorrowDate());
        assertEquals(borrowDate.plusDays(14), tx.getDueDate());
        assertFalse(tx.isReturned());
        assertEquals(1, bookService.getBookByIsbn("ISBN-1").getAvailableCopies());
    }

    @Test
    void returnOnOrBeforeDueDateHasZeroFineAndRestoresAvailability() throws Exception {
        LocalDate borrowDate = LocalDate.of(2026, 11, 1);
        libraryService.borrowBook("M001", "ISBN-2", borrowDate);
        assertFalse(bookService.getBookByIsbn("ISBN-2").isAvailable());

        Transaction returned = libraryService.returnBook("M001", "ISBN-2", borrowDate.plusDays(14));

        assertTrue(returned.isReturned());
        assertEquals(0L, returned.getFineAmount());
        assertTrue(bookService.getBookByIsbn("ISBN-2").isAvailable());
        assertTrue(libraryService.getActiveTransactionsByMember("M001").isEmpty());
    }

    @Test
    void returnAfterDueDateChargesTwoRupeesPerOverdueDay() throws Exception {
        LocalDate borrowDate = LocalDate.of(2026, 10, 1);
        libraryService.borrowBook("M001", "ISBN-1", borrowDate);

        // Due date is Oct 15; returning on Oct 20 is 5 days overdue -> ₹10 fine
        Transaction returned = libraryService.returnBook("M001", "ISBN-1", borrowDate.plusDays(19));

        assertTrue(returned.isReturned());
        assertEquals(5L, returned.getOverdueDays(LocalDate.of(2026, 10, 20)));
        assertEquals(10L, returned.getFineAmount());
    }

    @Test
    void borrowingUnavailableBookThrowsBookUnavailableException() throws Exception {
        libraryService.borrowBook("M001", "ISBN-2", LocalDate.of(2026, 11, 1));

        assertThrows(BookUnavailableException.class,
                () -> libraryService.borrowBook("M002", "ISBN-2", LocalDate.of(2026, 11, 2)));
    }

    @Test
    void borrowingMoreThanThreeBooksThrowsLimitExceededAndReturningFreesSlot() throws Exception {
        LocalDate day = LocalDate.of(2026, 11, 1);
        libraryService.borrowBook("M001", "ISBN-1", day);
        libraryService.borrowBook("M001", "ISBN-2", day);
        libraryService.borrowBook("M001", "ISBN-3", day);

        assertEquals(3, libraryService.getActiveTransactionsByMember("M001").size());
        assertThrows(LimitExceededException.class,
                () -> libraryService.borrowBook("M001", "ISBN-4", day));

        libraryService.returnBook("M001", "ISBN-2", day.plusDays(3));
        Transaction fourth = libraryService.borrowBook("M001", "ISBN-4", day.plusDays(3));
        assertNotNull(fourth);
        assertEquals(3, libraryService.getActiveTransactionsByMember("M001").size());
    }

    @Test
    void unknownMemberOrBookThrowsExpectedNotFoundExceptions() {
        LocalDate day = LocalDate.of(2026, 11, 1);
        assertThrows(MemberNotFoundException.class,
                () -> libraryService.borrowBook("NOPE", "ISBN-1", day));
        assertThrows(BookNotFoundException.class,
                () -> libraryService.borrowBook("M001", "NOPE", day));
    }

    @Test
    void overdueQueryReturnsOnlyUnreturnedOverdueTransactions() throws Exception {
        LocalDate borrowDate = LocalDate.of(2026, 10, 1);
        libraryService.borrowBook("M001", "ISBN-1", borrowDate); // due Oct 15
        libraryService.borrowBook("M002", "ISBN-2", borrowDate); // due Oct 15
        libraryService.borrowBook("M002", "ISBN-3", LocalDate.of(2026, 10, 10)); // due Oct 24

        // Return ISBN-2 on Oct 16 (returned late, so no longer active)
        libraryService.returnBook("M002", "ISBN-2", LocalDate.of(2026, 10, 16));

        // Check as of Oct 18: only ISBN-1 is active & overdue (3 days -> ₹6)
        List<Transaction> overdue = libraryService.getOverdueTransactions(LocalDate.of(2026, 10, 18));
        assertEquals(1, overdue.size());
        assertEquals("ISBN-1", overdue.get(0).getBookIsbn());
        assertEquals(6L, overdue.get(0).calculateFine(LocalDate.of(2026, 10, 18)));
    }

    @Test
    void removeBookOrMemberIsBlockedWhileBookIsBorrowed() throws Exception {
        libraryService.borrowBook("M001", "ISBN-2", LocalDate.of(2026, 11, 1));

        assertThrows(BookUnavailableException.class, () -> bookService.removeBook("ISBN-2"));
        assertThrows(IllegalStateException.class, () -> libraryService.removeMember("M001"));

        libraryService.returnBook("M001", "ISBN-2", LocalDate.of(2026, 11, 5));
        bookService.removeBook("ISBN-2");
        libraryService.removeMember("M001");

        assertThrows(BookNotFoundException.class, () -> bookService.getBookByIsbn("ISBN-2"));
        assertThrows(MemberNotFoundException.class, () -> memberService.getMemberById("M001"));
    }

    @Test
    void bookSearchAndUpdateWorkAcrossTitleAuthorAndIsbn() throws Exception {
        bookService.updateBook("ISBN-1", "Clean Code, 2nd Ed.", "Robert C. Martin", 4);
        Book updated = bookService.getBookByIsbn("ISBN-1");
        assertEquals(4, updated.getTotalCopies());
        assertEquals(4, updated.getAvailableCopies());

        assertEquals(1, bookService.searchByTitle("clean").size());
        assertEquals(1, bookService.searchByAuthor("fowler").size());
        assertEquals(1, bookService.searchByIsbn("isbn-3").size());
    }

    @Test
    void csvPersistenceRoundTripsAllEntitiesIncludingCommasAndFines(@TempDir Path tempDir) throws Exception {
        bookService.addBook("978-0-13-110362-7", "The C Programming Language, 2nd Ed.", "Kernighan, Ritchie", 2);
        LocalDate borrowDate = LocalDate.of(2026, 10, 1);
        libraryService.borrowBook("M001", "978-0-13-110362-7", borrowDate);
        libraryService.borrowBook("M002", "ISBN-2", borrowDate);
        libraryService.returnBook("M002", "ISBN-2", borrowDate.plusDays(16)); // ₹4 fine

        CsvDataStore store = new CsvDataStore(tempDir);
        store.save(bookRepository, memberRepository, transactionRepository);

        Repository<Book, String> loadedBooks = new InMemoryRepository<>(Book::getIsbn);
        Repository<Member, String> loadedMembers = new InMemoryRepository<>(Member::getMemberId);
        Repository<Transaction, String> loadedTxns = new InMemoryRepository<>(Transaction::getTransactionId);
        store.load(loadedBooks, loadedMembers, loadedTxns);

        assertEquals(bookRepository.count(), loadedBooks.count());
        assertEquals(memberRepository.count(), loadedMembers.count());
        assertEquals(transactionRepository.count(), loadedTxns.count());

        Book loadedBook = loadedBooks.findById("978-0-13-110362-7").orElseThrow();
        assertEquals("The C Programming Language, 2nd Ed.", loadedBook.getTitle());
        assertEquals(1, loadedBook.getAvailableCopies());

        LibraryService reloadedService = new LibraryService(
                new BookService(loadedBooks),
                new MemberService(loadedMembers),
                loadedTxns);
        assertEquals(1, reloadedService.getOverdueTransactions(LocalDate.of(2026, 10, 20)).size());
    }
}

