# Library Management System (Java 17+ / Maven / SQLite)

A clean, framework-free Library Management System built with core Java (JDK 17+), Maven, an **embedded SQLite SQL database**, CSV persistence fallback, JUnit 5 tests, and both a **local Web UI** (default) and an interactive **Console UI** (`--console`).

## Features

- **SQL Database Storage**: All catalog books, registered borrowers (members), active borrow records, and return transactions are persistently stored in an embedded SQLite database (`data/library.db`).
- **Web UI (Default)** & **Console UI (`--console`)**: Built on pure JDK `HttpServer` + HTML/CSS/JS with zero external frameworks.
- **Books**: Add, update, remove, search (by title, author, ISBN, or all fields), and list all books with copy availability stored in SQL table `books`.
- **Members / Borrowers**: Register (custom or auto-generated ID), remove (blocked if unreturned books remain), and list all members stored in SQL table `members`.
- **Borrow & Return**:
  - 14-day loan period (`LocalDate.plusDays(14)`).
  - Automatic fine calculation at **₹2/day** after the due date.
  - Prevents borrowing unavailable books (`BookUnavailableException`) and caps active loans at **3 books per member** (`LimitExceededException`).
  - Stored in SQL table `transactions` with foreign key relations linking borrowers and books.
- **SQL View (`v_borrower_books`)**: Predefined view linking borrowers to their active and historical borrowed books.
- **Tracking & Reports**: View active borrowed books per member and all currently overdue books with accrued fines.
- **Persistence**: Data is committed to SQLite `data/library.db` and auto-synchronized to CSV on every change and exit.

## SQL Database Schema

The database is initialized automatically using [`schema.sql`](file:///c:/Users/OM%20PANKAJ%20JASWAL/OneDrive/Desktop/LMS/src/main/resources/schema.sql):

- **`books`**: `isbn` (PK), `title`, `author`, `total_copies`, `available_copies`
- **`members`**: `member_id` (PK), `name`, `email`, `membership_date`
- **`transactions`**: `transaction_id` (PK), `book_isbn` (FK &rarr; books), `member_id` (FK &rarr; members), `borrow_date`, `due_date`, `return_date`, `fine_amount`
- **`v_borrower_books`**: View querying borrowers and the books they have borrowed (`member_name`, `book_title`, `borrow_date`, `due_date`, `is_active`, `fine_amount`)

### Example SQL Queries on `library.db`

```sql
-- See all active borrowers and the books they currently hold
SELECT member_id, member_name, book_title, borrow_date, due_date
FROM v_borrower_books
WHERE is_active = 1;

-- See all overdue books and fines
SELECT transaction_id, member_name, book_title, due_date, fine_amount
FROM v_borrower_books
WHERE is_active = 1 AND date(due_date) < date('now');

-- Total book copies in library
SELECT COUNT(*) AS total_titles, SUM(total_copies) AS total_inventory, SUM(available_copies) AS on_shelf
FROM books;
```

## Project Structure

```text
src/
├── main/java/com/lms/
│   ├── Main.java                         # Entry point, DB initialization, sample data seeding
│   ├── exception/                        # Custom domain exceptions
│   │   ├── BookNotFoundException.java
│   │   ├── MemberNotFoundException.java
│   │   ├── BookUnavailableException.java
│   │   └── LimitExceededException.java
│   ├── model/                            # Encapsulated domain models
│   │   ├── Book.java
│   │   ├── Member.java
│   │   └── Transaction.java
│   ├── repository/                       # Repository interfaces & SQLite implementations
│   │   ├── Repository.java               # Generic repository contract
│   │   ├── InMemoryRepository.java       # In-memory HashMap implementation
│   │   ├── SqlDatabase.java              # SQLite connection & schema management
│   │   ├── SqlBookRepository.java        # SQLite-backed book repository
│   │   ├── SqlMemberRepository.java      # SQLite-backed member repository
│   │   └── SqlTransactionRepository.java # SQLite-backed transaction repository
│   ├── persistence/
│   │   └── CsvDataStore.java             # UTF-8 CSV sync & fallback
│   ├── service/                          # Business logic layer
│   │   ├── BookService.java
│   │   ├── MemberService.java
│   │   └── LibraryService.java
│   ├── ui/
│   │   ├── ConsoleMenu.java              # Interactive loop-based console menu (--console)
│   │   └── LibraryWebServer.java         # Built-in JDK HttpServer serving the Web UI & JSON API
│   └── util/
│       └── Validation.java               # Input & ID helpers
├── main/resources/
│   ├── schema.sql                        # SQL DDL tables, indexes, and views
│   └── web/                              # Static Web UI (HTML / CSS / JS, zero frameworks)
│       ├── index.html
│       ├── styles.css
│       └── app.js
└── test/java/com/lms/
    ├── repository/SqlRepositoryTest.java # SQLite CRUD, foreign keys & view tests
    ├── service/LibraryServiceTest.java   # Domain logic & loan rule unit tests
    └── ui/LibraryWebServerTest.java      # HTTP API & Web UI integration tests
```

## Prerequisites

- **JDK 17+** (`java -version`)
- **Apache Maven 3.8+** (`mvn -version`)

## Build & Test

Run all JUnit 5 unit tests and build the executable JAR:

```bash
mvn test
mvn package
```

## Run the Application

### Option 1 — Local Web UI (Default)

Starts a local web server (default `http://localhost:8080`, falling back to `8081`–`8090` if busy), opens your browser automatically, and auto-saves changes to `data/*.csv`. Press `Ctrl+C` in the terminal to stop the server.

Run the packaged JAR (after running `mvn package`):

```bash
java -jar target/library-management-system-1.0.0.jar
```

Or run directly from compiled classes / Maven (no JAR rebuild needed):

```bash
java -cp target/classes com.lms.Main
# or
mvn -q compile exec:java
```

*(Optional flags: `--port=8081`, `--no-browser`, or a custom data folder path.)*

> **Windows JAR rebuild tip**: If a previous `java -jar target/library-management-system-1.0.0.jar` process is still running, Windows locks the `.jar` file. Exit the running instance (`0` in console mode or `Ctrl+C` in Web UI mode) before running `mvn clean` or `mvn package`.

### Option 2 — Console Menu Mode

```bash
java -jar target/library-management-system-1.0.0.jar --console
```

Or via Maven / compiled classes:

```bash
mvn -q compile exec:java -Dexec.args="--console"
# or
java -cp target/classes com.lms.Main --console
```

> **Note for Windows PowerShell/CMD (Console mode)**: Run `[Console]::OutputEncoding = [System.Text.Encoding]::UTF8` (or `chcp 65001`) if the `₹` symbol does not display properly in your terminal.

