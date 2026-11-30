package com.lms;

import com.lms.model.Book;
import com.lms.model.Member;
import com.lms.model.Transaction;
import com.lms.persistence.CsvDataStore;
import com.lms.repository.Repository;
import com.lms.repository.SqlBookRepository;
import com.lms.repository.SqlDatabase;
import com.lms.repository.SqlMemberRepository;
import com.lms.repository.SqlTransactionRepository;
import com.lms.service.BookService;
import com.lms.service.LibraryService;
import com.lms.service.MemberService;
import com.lms.ui.ConsoleMenu;
import com.lms.ui.LibraryWebServer;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.net.BindException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;

/**
 * Application entry point: initializes repositories, loads persisted CSV data (or seeds sample data),
 * starts either the local Web UI (default) or Console Menu ({@code --console}), and persists state to CSV.
 */
public class Main {

    private static final Path DEFAULT_DATA_DIR = Paths.get("data");
    private static final int DEFAULT_PORT = 8080;

    public static void main(String[] args) {
        LaunchOptions options = parseArgs(args);
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);

        Path dbPath = options.dataDir.resolve("library.db");
        SqlDatabase database = new SqlDatabase(dbPath);
        try {
            database.initialize();
        } catch (Exception e) {
            out.println("Fatal: Failed to initialize SQLite database: " + e.getMessage());
            return;
        }

        Repository<Book, String> bookRepository = new SqlBookRepository(database);
        Repository<Member, String> memberRepository = new SqlMemberRepository(database);
        Repository<Transaction, String> transactionRepository = new SqlTransactionRepository(database);

        BookService bookService = new BookService(bookRepository);
        MemberService memberService = new MemberService(memberRepository);
        LibraryService libraryService = new LibraryService(bookService, memberService, transactionRepository);

        CsvDataStore dataStore = new CsvDataStore(options.dataDir);

        initializeData(database, dataStore, bookRepository, memberRepository, transactionRepository,
                bookService, memberService, libraryService, out);

        if (options.consoleMode) {
            runConsole(bookService, memberService, libraryService, dataStore,
                    bookRepository, memberRepository, transactionRepository, out);
        } else {
            runWebUi(options, bookService, memberService, libraryService, dataStore,
                    bookRepository, memberRepository, transactionRepository, out);
        }
    }

    private static void runConsole(BookService bookService,
                                   MemberService memberService,
                                   LibraryService libraryService,
                                   CsvDataStore dataStore,
                                   Repository<Book, String> bookRepository,
                                   Repository<Member, String> memberRepository,
                                   Repository<Transaction, String> transactionRepository,
                                   PrintStream out) {
        try (Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8)) {
            ConsoleMenu menu = new ConsoleMenu(bookService, memberService, libraryService, scanner, out);
            menu.start();
        } finally {
            saveData(dataStore, bookRepository, memberRepository, transactionRepository, out, true);
        }
    }

    private static void runWebUi(LaunchOptions options,
                                 BookService bookService,
                                 MemberService memberService,
                                 LibraryService libraryService,
                                 CsvDataStore dataStore,
                                 Repository<Book, String> bookRepository,
                                 Repository<Member, String> memberRepository,
                                 Repository<Transaction, String> transactionRepository,
                                 PrintStream out) {
        Runnable persistOnMutation = () -> {
            try {
                dataStore.save(bookRepository, memberRepository, transactionRepository);
            } catch (IOException e) {
                throw new UncheckedIOException("Failed to save CSV data", e);
            }
        };

        LibraryWebServer server;
        try {
            server = createServerWithFallback(options, bookService, memberService, libraryService, persistOnMutation);
        } catch (IOException e) {
            out.println("Failed to start Web UI server: " + e.getMessage());
            return;
        }

        // Persist initial seeded state right away so data/*.csv is ready even on first run.
        saveData(dataStore, bookRepository, memberRepository, transactionRepository, out, false);

        CountDownLatch shutdownLatch = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop();
            saveData(dataStore, bookRepository, memberRepository, transactionRepository, out, true);
            shutdownLatch.countDown();
        }, "lms-shutdown"));

        server.start();
        String url = "http://localhost:" + server.getPort();
        out.println("Library Management System Web UI running at: " + url);
        out.println("Press Ctrl+C to stop the server.");

        if (options.openBrowser) {
            tryOpenBrowser(url, out);
        }

        try {
            shutdownLatch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            server.stop();
        }
    }

    private static LibraryWebServer createServerWithFallback(LaunchOptions options,
                                                             BookService bookService,
                                                             MemberService memberService,
                                                             LibraryService libraryService,
                                                             Runnable persistOnMutation) throws IOException {
        if (options.explicitPort) {
            return new LibraryWebServer(options.port, bookService, memberService, libraryService, persistOnMutation);
        }
        for (int candidate = DEFAULT_PORT; candidate <= DEFAULT_PORT + 10; candidate++) {
            try {
                return new LibraryWebServer(candidate, bookService, memberService, libraryService, persistOnMutation);
            } catch (BindException ignored) {
                // Try the next port if default 8080 is already bound.
            }
        }
        return new LibraryWebServer(0, bookService, memberService, libraryService, persistOnMutation);
    }

    private static void tryOpenBrowser(String url, PrintStream out) {
        try {
            if (!GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            }
        } catch (Exception e) {
            out.println("Open the URL above in your browser (" + e.getMessage() + ").");
        }
    }

    private static LaunchOptions parseArgs(String[] args) {
        boolean consoleMode = false;
        boolean openBrowser = true;
        int port = DEFAULT_PORT;
        boolean explicitPort = false;
        Path dataDir = DEFAULT_DATA_DIR;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--console".equalsIgnoreCase(arg)) {
                consoleMode = true;
            } else if ("--no-browser".equalsIgnoreCase(arg)) {
                openBrowser = false;
            } else if (arg.startsWith("--port=")) {
                port = parsePort(arg.substring("--port=".length()));
                explicitPort = true;
            } else if ("--port".equalsIgnoreCase(arg) && i + 1 < args.length) {
                port = parsePort(args[++i]);
                explicitPort = true;
            } else if (!arg.startsWith("--")) {
                dataDir = Paths.get(arg);
            }
        }
        return new LaunchOptions(consoleMode, openBrowser, port, explicitPort, dataDir);
    }

    private static int parsePort(String raw) {
        try {
            int port = Integer.parseInt(raw.trim());
            if (port < 0 || port > 65535) {
                throw new IllegalArgumentException("Port must be between 0 and 65535: " + port);
            }
            return port;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid port number: '" + raw + "'. Must be an integer between 0 and 65535.");
        }
    }

    private record LaunchOptions(boolean consoleMode, boolean openBrowser, int port, boolean explicitPort, Path dataDir) {
    }

    private static void initializeData(SqlDatabase database,
                                       CsvDataStore dataStore,
                                       Repository<Book, String> bookRepository,
                                       Repository<Member, String> memberRepository,
                                       Repository<Transaction, String> transactionRepository,
                                       BookService bookService,
                                       MemberService memberService,
                                       LibraryService libraryService,
                                       PrintStream out) {
        String dbLocation = database.getDbFilePath() != null ? database.getDbFilePath().toString() : database.getJdbcUrl();
        if (bookRepository.count() > 0 || memberRepository.count() > 0) {
            out.printf("Connected to SQLite database at '%s' (%d books, %d members, %d transactions).%n",
                    dbLocation, bookRepository.count(), memberRepository.count(), transactionRepository.count());
            return;
        }

        if (dataStore.hasSavedData()) {
            try {
                dataStore.load(bookRepository, memberRepository, transactionRepository);
                out.printf("Imported legacy CSV data into SQLite database (%d books, %d members, %d transactions).%n",
                        bookRepository.count(), memberRepository.count(), transactionRepository.count());
                return;
            } catch (Exception e) {
                out.println("Warning: Failed to import legacy CSV data (" + e.getMessage() + "). Seeding sample data.");
                bookRepository.clear();
                memberRepository.clear();
                transactionRepository.clear();
            }
        }

        seedSampleData(bookService, memberService, libraryService);
        out.printf("Initialized new SQLite database at '%s' with sample library data.%n", dbLocation);
    }

    /**
     * Populates an initial sample catalog, members, and transactions (including an overdue borrow)
     * on first run when no persisted CSV files exist.
     */
    static void seedSampleData(BookService bookService,
                               MemberService memberService,
                               LibraryService libraryService) {
        bookService.addBook("978-0132350884", "Clean Code", "Robert C. Martin", 2);
        bookService.addBook("978-0134685991", "Effective Java", "Joshua Bloch", 3);
        bookService.addBook("978-0201633610", "Design Patterns", "Erich Gamma", 1);
        bookService.addBook("978-0135957059", "The Pragmatic Programmer", "David Thomas", 2);
        bookService.addBook("978-0262046305", "Introduction to Algorithms", "Thomas H. Cormen", 1);

        memberService.registerMember("M001", "Aarav Sharma", "aarav.sharma@example.com");
        memberService.registerMember("M002", "Priya Patel", "priya.patel@example.com");
        memberService.registerMember("M003", "Rohan Verma", "rohan.verma@example.com");

        try {
            LocalDate today = LocalDate.now();
            // Active on-time borrow (borrowed 5 days ago, due in 9 days)
            libraryService.borrowBook("M001", "978-0134685991", today.minusDays(5));
            // Overdue borrow (borrowed 20 days ago -> 6 days overdue -> ₹12 accrued fine)
            libraryService.borrowBook("M002", "978-0201633610", today.minusDays(20));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to seed sample transactions.", e);
        }
    }

    private static void saveData(CsvDataStore dataStore,
                                 Repository<Book, String> bookRepository,
                                 Repository<Member, String> memberRepository,
                                 Repository<Transaction, String> transactionRepository,
                                 PrintStream out,
                                 boolean logSuccess) {
        try {
            dataStore.save(bookRepository, memberRepository, transactionRepository);
            if (logSuccess) {
                out.println("Data saved to database and CSV backup. Goodbye!");
            }
        } catch (IOException e) {
            out.println("Error saving data on exit: " + e.getMessage());
        }
    }
}
