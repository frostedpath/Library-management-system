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

import java.io.PrintStream;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Scanner;

/**
 * Interactive loop-based console UI for the Library Management System.
 */
public class ConsoleMenu {

    private final BookService bookService;
    private final MemberService memberService;
    private final LibraryService libraryService;
    private final Scanner scanner;
    private final PrintStream out;

    public ConsoleMenu(BookService bookService,
                       MemberService memberService,
                       LibraryService libraryService,
                       Scanner scanner,
                       PrintStream out) {
        this.bookService = Objects.requireNonNull(bookService);
        this.memberService = Objects.requireNonNull(memberService);
        this.libraryService = Objects.requireNonNull(libraryService);
        this.scanner = Objects.requireNonNull(scanner);
        this.out = Objects.requireNonNull(out);
    }

    /**
     * Runs the main menu loop until the user chooses Save &amp; Exit or input closes.
     */
    public void start() {
        boolean running = true;
        while (running) {
            printMenu();
            String choice = readLine("Enter your choice: ");
            if (choice == null) {
                break;
            }

            try {
                switch (choice.trim()) {
                    case "1" -> handleAddBook();
                    case "2" -> handleUpdateBook();
                    case "3" -> handleRemoveBook();
                    case "4" -> handleSearchBooks();
                    case "5" -> handleListAllBooks();
                    case "6" -> handleRegisterMember();
                    case "7" -> handleRemoveMember();
                    case "8" -> handleListAllMembers();
                    case "9" -> handleBorrowBook();
                    case "10" -> handleReturnBook();
                    case "11" -> handleViewBorrowedByMember();
                    case "12" -> handleViewOverdueBooks();
                    case "0" -> running = false;
                    default -> out.println("Invalid choice. Please enter a number from 0 to 12.");
                }
            } catch (BookNotFoundException
                     | MemberNotFoundException
                     | BookUnavailableException
                     | LimitExceededException
                     | IllegalArgumentException
                     | IllegalStateException e) {
                out.println("Error: " + e.getMessage());
            }
        }
    }

    private void printMenu() {
        out.println();
        out.println("============================================");
        out.println("         LIBRARY MANAGEMENT SYSTEM");
        out.println("============================================");
        out.println("  1. Add Book");
        out.println("  2. Update Book");
        out.println("  3. Remove Book");
        out.println("  4. Search Books (Title / Author / ISBN)");
        out.println("  5. List All Books");
        out.println("  6. Register Member");
        out.println("  7. Remove Member");
        out.println("  8. List All Members");
        out.println("  9. Borrow Book");
        out.println(" 10. Return Book");
        out.println(" 11. View Borrowed Books by Member");
        out.println(" 12. View Overdue Books");
        out.println("  0. Save & Exit");
        out.println("--------------------------------------------");
    }

    private void handleAddBook() {
        String isbn = promptRequired("ISBN: ");
        String title = promptRequired("Title: ");
        String author = promptRequired("Author: ");
        int copies = promptInt("Total Copies: ");

        Book added = bookService.addBook(isbn, title, author, copies);
        out.println("Book added: " + added);
    }

    private void handleUpdateBook() throws BookNotFoundException {
        String isbn = promptRequired("Enter ISBN of book to update: ");
        Book existing = bookService.getBookByIsbn(isbn);
        out.println("Current details -> " + existing);

        String titleInput = promptOptional("New Title [press Enter to keep '" + existing.getTitle() + "']: ");
        String authorInput = promptOptional("New Author [press Enter to keep '" + existing.getAuthor() + "']: ");
        String copiesInput = promptOptional(
                "New Total Copies [press Enter to keep " + existing.getTotalCopies() + "]: ");

        String newTitle = titleInput.isEmpty() ? existing.getTitle() : titleInput;
        String newAuthor = authorInput.isEmpty() ? existing.getAuthor() : authorInput;
        int newCopies = copiesInput.isEmpty() ? existing.getTotalCopies() : parsePositiveInt(copiesInput);

        Book updated = bookService.updateBook(existing.getIsbn(), newTitle, newAuthor, newCopies);
        out.println("Book updated: " + updated);
    }

    private void handleRemoveBook() throws BookNotFoundException, BookUnavailableException {
        String isbn = promptRequired("Enter ISBN of book to remove: ");
        bookService.removeBook(isbn);
        out.println("Book removed successfully (ISBN: " + isbn.trim() + ").");
    }

    private void handleSearchBooks() {
        out.println("Search by: (1) Title  (2) Author  (3) ISBN  (4) All Fields");
        String mode = promptRequired("Select search option (1-4): ");
        String query = promptRequired("Enter search text: ");

        List<Book> results = switch (mode) {
            case "1" -> bookService.searchByTitle(query);
            case "2" -> bookService.searchByAuthor(query);
            case "3" -> bookService.searchByIsbn(query);
            case "4" -> bookService.searchBooks(query);
            default -> throw new IllegalArgumentException("Invalid search option: " + mode);
        };

        printBookList("Search Results", results);
    }

    private void handleListAllBooks() {
        printBookList("Library Catalog", bookService.listAllBooks());
    }

    private void handleRegisterMember() {
        String memberId = promptOptional("Member ID [leave blank to auto-generate]: ");
        String name = promptRequired("Full Name: ");
        String email = promptRequired("Email: ");

        Member member = memberId.isEmpty()
                ? memberService.registerMemberWithAutoId(name, email)
                : memberService.registerMember(memberId, name, email);
        out.println("Member registered: " + member);
    }

    private void handleRemoveMember() throws MemberNotFoundException {
        String memberId = promptRequired("Enter Member ID to remove: ");
        libraryService.removeMember(memberId);
        out.println("Member removed successfully (ID: " + memberId.trim() + ").");
    }

    private void handleListAllMembers() throws MemberNotFoundException {
        List<Member> members = memberService.listAllMembers();
        if (members.isEmpty()) {
            out.println("No members registered.");
            return;
        }
        out.println("\n--- Registered Members (" + members.size() + ") ---");
        for (Member m : members) {
            int borrowedCount = libraryService.getActiveTransactionsByMember(m.getMemberId()).size();
            out.printf("%s | Borrowed: %d/%d%n", m, borrowedCount, LibraryService.MAX_BORROW_LIMIT);
        }
    }

    private void handleBorrowBook()
            throws MemberNotFoundException, BookNotFoundException, BookUnavailableException, LimitExceededException {
        String memberId = promptRequired("Member ID: ");
        String isbn = promptRequired("Book ISBN: ");

        Transaction tx = libraryService.borrowBook(memberId, isbn);
        Book book = bookService.getBookByIsbn(tx.getBookIsbn());
        Member member = memberService.getMemberById(tx.getMemberId());

        out.printf("Borrowed successfully!%n  Transaction: %s%n  Member: %s (%s)%n  Book: %s (%s)%n  Borrow Date: %s%n  Due Date: %s%n",
                tx.getTransactionId(), member.getName(), member.getMemberId(),
                book.getTitle(), book.getIsbn(), tx.getBorrowDate(), tx.getDueDate());
    }

    private void handleReturnBook() throws MemberNotFoundException, BookNotFoundException {
        String memberId = promptRequired("Member ID: ");
        String isbn = promptRequired("Book ISBN: ");

        Transaction tx = libraryService.returnBook(memberId, isbn);
        Book book = bookService.getBookByIsbn(tx.getBookIsbn());
        long overdueDays = tx.getOverdueDays(tx.getReturnDate());

        out.printf("Returned successfully!%n  Transaction: %s%n  Book: %s (%s)%n  Return Date: %s%n",
                tx.getTransactionId(), book.getTitle(), book.getIsbn(), tx.getReturnDate());
        if (overdueDays > 0) {
            out.printf("  Overdue: %d day(s) | Fine: ₹%d%n", overdueDays, tx.getFineAmount());
        } else {
            out.println("  Returned on time. Fine: ₹0");
        }
    }

    private void handleViewBorrowedByMember() throws MemberNotFoundException {
        String memberId = promptRequired("Member ID: ");
        Member member = memberService.getMemberById(memberId);
        List<Transaction> active = libraryService.getActiveTransactionsByMember(member.getMemberId());

        out.printf("%n--- Borrowed Books for %s (%s) [%d/%d] ---%n",
                member.getName(), member.getMemberId(), active.size(), LibraryService.MAX_BORROW_LIMIT);
        if (active.isEmpty()) {
            out.println("No books currently borrowed.");
            return;
        }

        LocalDate today = LocalDate.now();
        for (Transaction tx : active) {
            String title = resolveBookTitle(tx.getBookIsbn());
            long fine = tx.calculateFine(today);
            String overdueInfo = tx.isOverdue(today)
                    ? String.format(" | OVERDUE by %d day(s) (Fine: ₹%d)", tx.getOverdueDays(today), fine)
                    : "";
            out.printf("  [%s] %s (ISBN: %s) | Borrowed: %s | Due: %s%s%n",
                    tx.getTransactionId(), title, tx.getBookIsbn(), tx.getBorrowDate(), tx.getDueDate(), overdueInfo);
        }
    }

    private void handleViewOverdueBooks() {
        LocalDate today = LocalDate.now();
        List<Transaction> overdue = libraryService.getOverdueTransactions(today);
        out.println("\n--- Overdue Books (" + overdue.size() + ") ---");
        if (overdue.isEmpty()) {
            out.println("No overdue books as of " + today + ".");
            return;
        }

        for (Transaction tx : overdue) {
            String title = resolveBookTitle(tx.getBookIsbn());
            String memberName = resolveMemberName(tx.getMemberId());
            long days = tx.getOverdueDays(today);
            long fine = tx.calculateFine(today);
            out.printf("  [%s] %s (ISBN: %s) | Member: %s (%s) | Due: %s | Overdue: %d day(s) | Fine: ₹%d%n",
                    tx.getTransactionId(), title, tx.getBookIsbn(), memberName, tx.getMemberId(),
                    tx.getDueDate(), days, fine);
        }
    }

    private void printBookList(String header, List<Book> books) {
        out.println("\n--- " + header + " (" + books.size() + ") ---");
        if (books.isEmpty()) {
            out.println("No books found.");
            return;
        }
        for (Book book : books) {
            out.println("  " + book);
        }
    }

    private String resolveBookTitle(String isbn) {
        try {
            return bookService.getBookByIsbn(isbn).getTitle();
        } catch (BookNotFoundException e) {
            return "<Unknown Title>";
        }
    }

    private String resolveMemberName(String memberId) {
        try {
            return memberService.getMemberById(memberId).getName();
        } catch (MemberNotFoundException e) {
            return "<Unknown Member>";
        }
    }

    private String promptRequired(String label) {
        String input = readLine(label);
        if (input == null) {
            throw new IllegalStateException("Input stream closed.");
        }
        String trimmed = input.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Input cannot be empty.");
        }
        return trimmed;
    }

    private String promptOptional(String label) {
        String input = readLine(label);
        if (input == null) {
            throw new IllegalStateException("Input stream closed.");
        }
        return input.trim();
    }

    private int promptInt(String label) {
        return parsePositiveInt(promptRequired(label));
    }

    private static int parsePositiveInt(String raw) {
        try {
            int val = Integer.parseInt(raw.trim());
            if (val < 1) {
                throw new IllegalArgumentException("Number must be at least 1.");
            }
            return val;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid integer: '" + raw + "'.");
        }
    }

    private String readLine(String prompt) {
        out.print(prompt);
        out.flush();
        if (!scanner.hasNextLine()) {
            return null;
        }
        return scanner.nextLine();
    }
}

