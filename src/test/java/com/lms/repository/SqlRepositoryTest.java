package com.lms.repository;

import com.lms.model.Book;
import com.lms.model.Member;
import com.lms.model.Transaction;
import com.lms.service.BookService;
import com.lms.service.LibraryService;
import com.lms.service.MemberService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class SqlRepositoryTest {

    @TempDir
    Path tempDir;

    private SqlDatabase database;
    private SqlBookRepository bookRepository;
    private SqlMemberRepository memberRepository;
    private SqlTransactionRepository transactionRepository;

    @BeforeEach
    void setUp() throws Exception {
        Path dbPath = tempDir.resolve("test_library.db");
        database = new SqlDatabase(dbPath);
        database.initialize();

        bookRepository = new SqlBookRepository(database);
        memberRepository = new SqlMemberRepository(database);
        transactionRepository = new SqlTransactionRepository(database);
    }

    @AfterEach
    void tearDown() {
        // SQLite will release file handle when connections close
    }

    @Test
    void booksSqlCrudOperationsWork() {
        assertEquals(0, bookRepository.count());

        Book book1 = new Book("978-0132350884", "Clean Code", "Robert C. Martin", 3, 3);
        bookRepository.save(book1);

        assertEquals(1, bookRepository.count());
        assertTrue(bookRepository.existsById("978-0132350884"));

        Optional<Book> found = bookRepository.findById("978-0132350884");
        assertTrue(found.isPresent());
        assertEquals("Clean Code", found.get().getTitle());
        assertEquals(3, found.get().getTotalCopies());

        // Update book details
        book1.updateDetails("Clean Code (2nd Ed)", "Uncle Bob", 5);
        bookRepository.save(book1);

        Book updated = bookRepository.findById("978-0132350884").orElseThrow();
        assertEquals("Clean Code (2nd Ed)", updated.getTitle());
        assertEquals("Uncle Bob", updated.getAuthor());
        assertEquals(5, updated.getTotalCopies());

        List<Book> all = bookRepository.findAll();
        assertEquals(1, all.size());

        assertTrue(bookRepository.deleteById("978-0132350884"));
        assertEquals(0, bookRepository.count());
    }

    @Test
    void membersSqlCrudOperationsWork() {
        assertEquals(0, memberRepository.count());

        Member member = new Member("M001", "Aarav Sharma", "aarav@example.com", LocalDate.of(2026, 1, 15));
        memberRepository.save(member);

        assertEquals(1, memberRepository.count());
        assertTrue(memberRepository.existsById("M001"));

        Optional<Member> found = memberRepository.findById("M001");
        assertTrue(found.isPresent());
        assertEquals("Aarav Sharma", found.get().getName());
        assertEquals("aarav@example.com", found.get().getEmail());

        member.setName("Aarav S. Sharma");
        member.setEmail("aarav.new@example.com");
        memberRepository.save(member);

        Member updated = memberRepository.findById("M001").orElseThrow();
        assertEquals("Aarav S. Sharma", updated.getName());
        assertEquals("aarav.new@example.com", updated.getEmail());

        assertTrue(memberRepository.deleteById("M001"));
        assertFalse(memberRepository.existsById("M001"));
    }

    @Test
    void transactionsAndBorrowerBookViewWork() throws Exception {
        // Setup book and member
        Book book = new Book("978-0201633610", "Design Patterns", "Erich Gamma", 2, 2);
        bookRepository.save(book);

        Member member = new Member("M001", "Priya Patel", "priya@example.com", LocalDate.now());
        memberRepository.save(member);

        LocalDate borrowDate = LocalDate.now().minusDays(20);
        Transaction tx = new Transaction("TXN-0001", book.getIsbn(), member.getMemberId(), borrowDate);
        transactionRepository.save(tx);

        assertEquals(1, transactionRepository.count());
        assertTrue(transactionRepository.existsById("TXN-0001"));

        // Query the v_borrower_books SQL view
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT * FROM v_borrower_books WHERE member_id = ?")) {
            ps.setString(1, "M001");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next(), "View should return the borrowed book record");
                assertEquals("Priya Patel", rs.getString("member_name"));
                assertEquals("Design Patterns", rs.getString("book_title"));
                assertEquals(1, rs.getInt("is_active"));
            }
        }

        // Return the book
        LocalDate returnDate = LocalDate.now();
        tx.markReturned(returnDate);
        transactionRepository.save(tx);

        Transaction returned = transactionRepository.findById("TXN-0001").orElseThrow();
        assertTrue(returned.isReturned());
        assertEquals(returnDate, returned.getReturnDate());
        assertEquals(12, returned.getFineAmount()); // 20 - 14 = 6 days overdue * 2 = 12

        // Verify view shows returned (not active)
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT is_active, fine_amount FROM v_borrower_books WHERE transaction_id = ?")) {
            ps.setString(1, "TXN-0001");
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt("is_active"));
                assertEquals(12, rs.getLong("fine_amount"));
            }
        }
    }

    @Test
    void endToEndLibraryServiceWithSqlDatabase() throws Exception {
        BookService bookService = new BookService(bookRepository);
        MemberService memberService = new MemberService(memberRepository);
        LibraryService libraryService = new LibraryService(bookService, memberService, transactionRepository);

        bookService.addBook("ISBN-001", "Refactoring", "Martin Fowler", 1);
        memberService.registerMember("M100", "Rohan Verma", "rohan@example.com");

        // Borrow
        Transaction tx = libraryService.borrowBook("M100", "ISBN-001");
        assertNotNull(tx);
        assertEquals(0, bookService.getBookByIsbn("ISBN-001").getAvailableCopies());

        // Return
        Transaction returned = libraryService.returnBook("M100", "ISBN-001");
        assertTrue(returned.isReturned());
        assertEquals(1, bookService.getBookByIsbn("ISBN-001").getAvailableCopies());

        // Reconnect to database using a fresh repository instance to verify on-disk persistence
        SqlBookRepository freshBookRepo = new SqlBookRepository(database);
        SqlMemberRepository freshMemberRepo = new SqlMemberRepository(database);
        SqlTransactionRepository freshTxnRepo = new SqlTransactionRepository(database);

        assertEquals(1, freshBookRepo.count());
        assertEquals(1, freshMemberRepo.count());
        assertEquals(1, freshTxnRepo.count());
        assertEquals("Refactoring", freshBookRepo.findById("ISBN-001").orElseThrow().getTitle());
    }
}
