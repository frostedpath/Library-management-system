package com.lms.ui;

import com.lms.model.Book;
import com.lms.model.Member;
import com.lms.model.Transaction;
import com.lms.repository.InMemoryRepository;
import com.lms.repository.Repository;
import com.lms.service.BookService;
import com.lms.service.LibraryService;
import com.lms.service.MemberService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class LibraryWebServerTest {

    private BookService bookService;
    private MemberService memberService;
    private LibraryService libraryService;
    private AtomicInteger persistCount;
    private LibraryWebServer server;
    private HttpClient client;
    private String baseUrl;

    @BeforeEach
    void setUp() throws Exception {
        Repository<Book, String> bookRepo = new InMemoryRepository<>(Book::getIsbn);
        Repository<Member, String> memberRepo = new InMemoryRepository<>(Member::getMemberId);
        Repository<Transaction, String> txnRepo = new InMemoryRepository<>(Transaction::getTransactionId);

        bookService = new BookService(bookRepo);
        memberService = new MemberService(memberRepo);
        libraryService = new LibraryService(bookService, memberService, txnRepo);
        persistCount = new AtomicInteger();

        bookService.addBook("ISBN-101", "Clean Code", "Robert C. Martin", 1);
        memberService.registerMember("M001", "Aarav Sharma", "aarav@example.com");
        libraryService.borrowBook("M001", "ISBN-101", LocalDate.now().minusDays(19)); // 5 days overdue -> ₹10

        server = new LibraryWebServer(0, bookService, memberService, libraryService, persistCount::incrementAndGet);
        server.start();
        client = HttpClient.newHttpClient();
        baseUrl = "http://127.0.0.1:" + server.getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    void servesStaticWebAssetsAndInitialState() throws Exception {
        HttpResponse<String> html = get("/");
        assertEquals(200, html.statusCode());
        assertTrue(html.body().contains("Library Management System"));

        assertEquals(200, get("/styles.css").statusCode());
        assertEquals(200, get("/app.js").statusCode());

        HttpResponse<String> state = get("/api/state");
        assertEquals(200, state.statusCode());
        assertTrue(state.body().contains("\"overdueCount\":1"));
        assertTrue(state.body().contains("\"totalAccruedFines\":10"));
        assertTrue(state.body().contains("Clean Code"));
    }

    @Test
    void supportsBookCrudSearchBorrowReturnAndErrorMapping() throws Exception {
        HttpResponse<String> added = post("/api/books", Map.of(
                "isbn", "ISBN-202",
                "title", "Effective Java",
                "author", "Joshua Bloch",
                "totalCopies", "2"
        ));
        assertEquals(200, added.statusCode());
        assertTrue(added.body().contains("Effective Java"));
        assertEquals(1, persistCount.get());

        HttpResponse<String> search = get("/api/books?by=author&q=bloch");
        assertEquals(200, search.statusCode());
        assertTrue(search.body().contains("ISBN-202"));

        HttpResponse<String> unavailable = post("/api/borrow", Map.of(
                "memberId", "M001",
                "isbn", "ISBN-101"
        ));
        assertEquals(409, unavailable.statusCode());
        assertTrue(unavailable.body().contains("no available copies"));

        HttpResponse<String> returned = post("/api/return", Map.of(
                "memberId", "M001",
                "isbn", "ISBN-101"
        ));
        assertEquals(200, returned.statusCode());
        assertTrue(returned.body().contains("\"fineAmount\":10"));
        assertTrue(returned.body().contains("\"overdueDays\":5"));

        HttpResponse<String> newMember = post("/api/members", Map.of(
                "memberId", "",
                "name", "Priya Patel",
                "email", "priya@example.com"
        ));
        assertEquals(200, newMember.statusCode());
        assertTrue(newMember.body().contains("M002"));

        HttpResponse<String> notFound = post("/api/borrow", Map.of(
                "memberId", "M999",
                "isbn", "ISBN-202"
        ));
        assertEquals(404, notFound.statusCode());
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path)).GET().build();
        return client.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, Map<String, String> form) throws Exception {
        String encoded = form.entrySet().stream()
                .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(encoded))
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}

