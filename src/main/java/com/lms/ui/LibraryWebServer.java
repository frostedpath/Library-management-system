package com.lms.ui;

import com.lms.exception.BookNotFoundException;
import com.lms.exception.BookUnavailableException;
import com.lms.exception.LimitExceededException;
import com.lms.exception.MemberNotFoundException;
import com.lms.model.Book;
import com.lms.model.Member;
import com.lms.model.Transaction;
import com.lms.service.BookService;
import com.lms.service.LibraryService;
import com.lms.service.MemberService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Lightweight zero-framework local HTTP server exposing a clean browser UI and JSON API
 * over the existing library services.
 */
public class LibraryWebServer {

    private final BookService bookService;
    private final MemberService memberService;
    private final LibraryService libraryService;
    private final Runnable onPersist;
    private final HttpServer server;
    private final Object stateLock = new Object();

    public LibraryWebServer(int port,
                            BookService bookService,
                            MemberService memberService,
                            LibraryService libraryService,
                            Runnable onPersist) throws IOException {
        this.bookService = Objects.requireNonNull(bookService);
        this.memberService = Objects.requireNonNull(memberService);
        this.libraryService = Objects.requireNonNull(libraryService);
        this.onPersist = Objects.requireNonNull(onPersist);

        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        registerRoutes();
    }

    private void registerRoutes() {
        server.createContext("/", ex -> serveStatic(ex, "/web/index.html", "text/html; charset=utf-8"));
        server.createContext("/styles.css", ex -> serveStatic(ex, "/web/styles.css", "text/css; charset=utf-8"));
        server.createContext("/app.js", ex -> serveStatic(ex, "/web/app.js", "application/javascript; charset=utf-8"));

        server.createContext("/api/state", ex -> handleJson(ex, "GET", () -> buildStateJson()));
        server.createContext("/api/books", ex -> handleBooksEndpoint(ex));
        server.createContext("/api/books/update", ex -> handleJson(ex, "POST", () -> {
            Map<String, String> form = parseFormBody(ex);
            Book updated = bookService.updateBook(
                    form.get("isbn"),
                    form.get("title"),
                    form.get("author"),
                    parseCopies(form.get("totalCopies"))
            );
            onPersist.run();
            return "{\"message\":" + jsonString("Updated '" + updated.getTitle() + "'.")
                    + ",\"book\":" + bookToJson(updated) + "}";
        }));
        server.createContext("/api/books/delete", ex -> handleJson(ex, "POST", () -> {
            Map<String, String> form = parseFormBody(ex);
            String isbn = form.get("isbn");
            bookService.removeBook(isbn);
            onPersist.run();
            return "{\"message\":" + jsonString("Removed book (" + (isbn == null ? "" : isbn.trim()) + ").") + "}";
        }));

        server.createContext("/api/members", ex -> handleJson(ex, "POST", () -> {
            Map<String, String> form = parseFormBody(ex);
            String id = form.getOrDefault("memberId", "").trim();
            Member member = id.isEmpty()
                    ? memberService.registerMemberWithAutoId(form.get("name"), form.get("email"))
                    : memberService.registerMember(id, form.get("name"), form.get("email"));
            onPersist.run();
            return "{\"message\":" + jsonString("Registered " + member.getName() + " (" + member.getMemberId() + ").")
                    + ",\"member\":" + memberToJson(member) + "}";
        }));
        server.createContext("/api/members/delete", ex -> handleJson(ex, "POST", () -> {
            Map<String, String> form = parseFormBody(ex);
            String memberId = form.get("memberId");
            libraryService.removeMember(memberId);
            onPersist.run();
            return "{\"message\":" + jsonString("Removed member " + (memberId == null ? "" : memberId.trim()) + ".") + "}";
        }));

        server.createContext("/api/borrow", ex -> handleJson(ex, "POST", () -> {
            Map<String, String> form = parseFormBody(ex);
            Transaction tx = libraryService.borrowBook(form.get("memberId"), form.get("isbn"));
            Book book = bookService.getBookByIsbn(tx.getBookIsbn());
            Member member = memberService.getMemberById(tx.getMemberId());
            onPersist.run();
            return "{\"message\":" + jsonString(
                    "Borrowed '" + book.getTitle() + "' for " + member.getName() + " (due " + tx.getDueDate() + ").")
                    + ",\"transaction\":" + transactionToJson(tx, LocalDate.now()) + "}";
        }));

        server.createContext("/api/return", ex -> handleJson(ex, "POST", () -> {
            Map<String, String> form = parseFormBody(ex);
            Transaction tx = libraryService.returnBook(form.get("memberId"), form.get("isbn"));
            Book book = bookService.getBookByIsbn(tx.getBookIsbn());
            long overdueDays = tx.getOverdueDays(tx.getReturnDate());
            onPersist.run();
            String msg = overdueDays > 0
                    ? "Returned '" + book.getTitle() + "' — " + overdueDays + " day(s) overdue, Fine: ₹" + tx.getFineAmount()
                    : "Returned '" + book.getTitle() + "' on time (Fine: ₹0).";
            return "{\"message\":" + jsonString(msg)
                    + ",\"fineAmount\":" + tx.getFineAmount()
                    + ",\"overdueDays\":" + overdueDays + "}";
        }));
    }

    private void handleBooksEndpoint(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        if ("GET".equalsIgnoreCase(method)) {
            handleJson(ex, "GET", () -> {
                Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());
                String q = query.getOrDefault("q", "").trim();
                String by = query.getOrDefault("by", "all").trim();
                List<Book> books;
                if (q.isEmpty()) {
                    books = bookService.listAllBooks();
                } else {
                    books = switch (by) {
                        case "title" -> bookService.searchByTitle(q);
                        case "author" -> bookService.searchByAuthor(q);
                        case "isbn" -> bookService.searchByIsbn(q);
                        default -> bookService.searchBooks(q);
                    };
                }
                return "{\"books\":" + booksToJson(books) + "}";
            });
            return;
        }
        handleJson(ex, "POST", () -> {
            Map<String, String> form = parseFormBody(ex);
            Book added = bookService.addBook(
                    form.get("isbn"),
                    form.get("title"),
                    form.get("author"),
                    parseCopies(form.get("totalCopies"))
            );
            onPersist.run();
            return "{\"message\":" + jsonString("Added '" + added.getTitle() + "'.")
                    + ",\"book\":" + bookToJson(added) + "}";
        });
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
    }

    public int getPort() {
        return server.getAddress().getPort();
    }

    private String buildStateJson() throws MemberNotFoundException {
        LocalDate today = LocalDate.now();
        List<Book> books = bookService.listAllBooks();
        List<Member> members = memberService.listAllMembers();

        List<Transaction> activeTxns = libraryService.getAllTransactions().stream()
                .filter(tx -> !tx.isReturned())
                .toList();
        List<Transaction> overdueTxns = libraryService.getOverdueTransactions(today);

        int totalAvailableCopies = books.stream().mapToInt(Book::getAvailableCopies).sum();
        int totalCopies = books.stream().mapToInt(Book::getTotalCopies).sum();
        long totalAccruedFines = overdueTxns.stream().mapToLong(tx -> tx.calculateFine(today)).sum();

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"today\":").append(jsonString(today.toString())).append(',');
        sb.append("\"stats\":{")
                .append("\"totalTitles\":").append(books.size()).append(',')
                .append("\"totalCopies\":").append(totalCopies).append(',')
                .append("\"availableCopies\":").append(totalAvailableCopies).append(',')
                .append("\"totalMembers\":").append(members.size()).append(',')
                .append("\"activeBorrows\":").append(activeTxns.size()).append(',')
                .append("\"overdueCount\":").append(overdueTxns.size()).append(',')
                .append("\"totalAccruedFines\":").append(totalAccruedFines)
                .append("},");
        sb.append("\"books\":").append(booksToJson(books)).append(',');
        sb.append("\"members\":").append(membersToJson(members)).append(',');
        sb.append("\"activeTransactions\":").append(transactionsToJson(activeTxns, today)).append(',');
        sb.append("\"overdueTransactions\":").append(transactionsToJson(overdueTxns, today));
        sb.append("}");
        return sb.toString();
    }

    private String booksToJson(List<Book> books) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < books.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(bookToJson(books.get(i)));
        }
        return sb.append(']').toString();
    }

    private String bookToJson(Book b) {
        return "{"
                + "\"isbn\":" + jsonString(b.getIsbn()) + ","
                + "\"title\":" + jsonString(b.getTitle()) + ","
                + "\"author\":" + jsonString(b.getAuthor()) + ","
                + "\"totalCopies\":" + b.getTotalCopies() + ","
                + "\"availableCopies\":" + b.getAvailableCopies() + ","
                + "\"borrowedCopies\":" + b.getBorrowedCopies() + ","
                + "\"available\":" + b.isAvailable()
                + "}";
    }

    private String membersToJson(List<Member> members) throws MemberNotFoundException {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < members.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(memberToJson(members.get(i)));
        }
        return sb.append(']').toString();
    }

    private String memberToJson(Member m) throws MemberNotFoundException {
        int activeCount = libraryService.getActiveTransactionsByMember(m.getMemberId()).size();
        return "{"
                + "\"memberId\":" + jsonString(m.getMemberId()) + ","
                + "\"name\":" + jsonString(m.getName()) + ","
                + "\"email\":" + jsonString(m.getEmail()) + ","
                + "\"membershipDate\":" + jsonString(m.getMembershipDate().toString()) + ","
                + "\"activeBorrowCount\":" + activeCount + ","
                + "\"maxBorrowLimit\":" + LibraryService.MAX_BORROW_LIMIT
                + "}";
    }

    private String transactionsToJson(List<Transaction> txns, LocalDate asOfDate) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < txns.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(transactionToJson(txns.get(i), asOfDate));
        }
        return sb.append(']').toString();
    }

    private String transactionToJson(Transaction tx, LocalDate asOfDate) {
        return "{"
                + "\"transactionId\":" + jsonString(tx.getTransactionId()) + ","
                + "\"bookIsbn\":" + jsonString(tx.getBookIsbn()) + ","
                + "\"bookTitle\":" + jsonString(resolveBookTitle(tx.getBookIsbn())) + ","
                + "\"memberId\":" + jsonString(tx.getMemberId()) + ","
                + "\"memberName\":" + jsonString(resolveMemberName(tx.getMemberId())) + ","
                + "\"borrowDate\":" + jsonString(tx.getBorrowDate().toString()) + ","
                + "\"dueDate\":" + jsonString(tx.getDueDate().toString()) + ","
                + "\"overdue\":" + tx.isOverdue(asOfDate) + ","
                + "\"overdueDays\":" + tx.getOverdueDays(asOfDate) + ","
                + "\"accruedFine\":" + tx.calculateFine(asOfDate)
                + "}";
    }

    private String resolveBookTitle(String isbn) {
        try {
            return bookService.getBookByIsbn(isbn).getTitle();
        } catch (BookNotFoundException e) {
            return "<Unknown Book>";
        }
    }

    private String resolveMemberName(String memberId) {
        try {
            return memberService.getMemberById(memberId).getName();
        } catch (MemberNotFoundException e) {
            return "<Unknown Member>";
        }
    }

    private void serveStatic(HttpExchange ex, String resourcePath, String contentType) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendResponse(ex, 405, "text/plain; charset=utf-8", "Method Not Allowed".getBytes(StandardCharsets.UTF_8));
            return;
        }
        try (InputStream is = LibraryWebServer.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                sendResponse(ex, 404, "text/plain; charset=utf-8", "Not Found".getBytes(StandardCharsets.UTF_8));
                return;
            }
            sendResponse(ex, 200, contentType, is.readAllBytes());
        }
    }

    @FunctionalInterface
    private interface JsonAction {
        String execute() throws Exception;
    }

    private void handleJson(HttpExchange ex, String expectedMethod, JsonAction action) throws IOException {
        if (!expectedMethod.equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, "{\"error\":\"Method not allowed.\"}");
            return;
        }
        int status;
        String body;
        synchronized (stateLock) {
            try {
                body = action.execute();
                status = "POST".equalsIgnoreCase(expectedMethod) ? 200 : 200;
            } catch (BookNotFoundException | MemberNotFoundException e) {
                status = 404;
                body = "{\"error\":" + jsonString(e.getMessage()) + "}";
            } catch (BookUnavailableException | LimitExceededException | IllegalStateException e) {
                status = 409;
                body = "{\"error\":" + jsonString(e.getMessage()) + "}";
            } catch (IllegalArgumentException e) {
                status = 400;
                body = "{\"error\":" + jsonString(e.getMessage()) + "}";
            } catch (Exception e) {
                status = 500;
                body = "{\"error\":" + jsonString("Unexpected error: " + e.getMessage()) + "}";
            }
        }
        sendJson(ex, status, body);
    }

    private static Map<String, String> parseFormBody(HttpExchange ex) throws IOException {
        String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return parseQuery(raw);
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return map;
        }
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) continue;
            int idx = pair.indexOf('=');
            String key = idx >= 0 ? urlDecode(pair.substring(0, idx)) : urlDecode(pair);
            String val = idx >= 0 ? urlDecode(pair.substring(idx + 1)) : "";
            map.put(key, val);
        }
        return map;
    }

    private static String urlDecode(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }

    private static int parseCopies(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Total copies cannot be blank.");
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Total copies must be a valid integer.");
        }
    }

    private static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        sendResponse(ex, status, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendResponse(HttpExchange ex, int status, String contentType, byte[] bytes) throws IOException {
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}

