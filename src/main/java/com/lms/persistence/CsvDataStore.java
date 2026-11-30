package com.lms.persistence;

import com.lms.model.Book;
import com.lms.model.Member;
import com.lms.model.Transaction;
import com.lms.repository.Repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Persists books, members, and transactions to UTF-8 CSV files and reloads them on startup.
 */
public class CsvDataStore {

    private static final String BOOKS_HEADER = "isbn,title,author,totalCopies,availableCopies";
    private static final String MEMBERS_HEADER = "memberId,name,email,membershipDate";
    private static final String TRANSACTIONS_HEADER =
            "transactionId,bookIsbn,memberId,borrowDate,dueDate,returnDate,fineAmount";

    private final Path dataDirectory;
    private final Path booksFile;
    private final Path membersFile;
    private final Path transactionsFile;

    public CsvDataStore(Path dataDirectory) {
        this.dataDirectory = Objects.requireNonNull(dataDirectory, "Data directory cannot be null.");
        this.booksFile = dataDirectory.resolve("books.csv");
        this.membersFile = dataDirectory.resolve("members.csv");
        this.transactionsFile = dataDirectory.resolve("transactions.csv");
    }

    /**
     * Returns true if at least one persisted CSV data file already exists.
     */
    public boolean hasSavedData() {
        return Files.exists(booksFile) || Files.exists(membersFile) || Files.exists(transactionsFile);
    }

    /**
     * Saves all repository records to CSV files inside the configured data directory.
     */
    public void save(Repository<Book, String> bookRepository,
                     Repository<Member, String> memberRepository,
                     Repository<Transaction, String> transactionRepository) throws IOException {
        Files.createDirectories(dataDirectory);

        List<String> bookLines = new ArrayList<>();
        bookLines.add(BOOKS_HEADER);
        for (Book b : bookRepository.findAll()) {
            bookLines.add(toCsvRow(
                    b.getIsbn(),
                    b.getTitle(),
                    b.getAuthor(),
                    String.valueOf(b.getTotalCopies()),
                    String.valueOf(b.getAvailableCopies())
            ));
        }
        Files.write(booksFile, bookLines, StandardCharsets.UTF_8);

        List<String> memberLines = new ArrayList<>();
        memberLines.add(MEMBERS_HEADER);
        for (Member m : memberRepository.findAll()) {
            memberLines.add(toCsvRow(
                    m.getMemberId(),
                    m.getName(),
                    m.getEmail(),
                    m.getMembershipDate().toString()
            ));
        }
        Files.write(membersFile, memberLines, StandardCharsets.UTF_8);

        List<String> txnLines = new ArrayList<>();
        txnLines.add(TRANSACTIONS_HEADER);
        for (Transaction tx : transactionRepository.findAll()) {
            txnLines.add(toCsvRow(
                    tx.getTransactionId(),
                    tx.getBookIsbn(),
                    tx.getMemberId(),
                    tx.getBorrowDate().toString(),
                    tx.getDueDate().toString(),
                    tx.getReturnDate() != null ? tx.getReturnDate().toString() : "",
                    String.valueOf(tx.getFineAmount())
            ));
        }
        Files.write(transactionsFile, txnLines, StandardCharsets.UTF_8);
    }

    /**
     * Loads persisted CSV files into the target repositories, clearing any prior in-memory entries.
     */
    public void load(Repository<Book, String> bookRepository,
                     Repository<Member, String> memberRepository,
                     Repository<Transaction, String> transactionRepository) throws IOException {
        bookRepository.clear();
        memberRepository.clear();
        transactionRepository.clear();

        if (Files.exists(booksFile)) {
            for (List<String> cols : readCsvRows(booksFile, 5)) {
                Book book = new Book(
                        cols.get(0),
                        cols.get(1),
                        cols.get(2),
                        Integer.parseInt(cols.get(3)),
                        Integer.parseInt(cols.get(4))
                );
                bookRepository.save(book);
            }
        }

        if (Files.exists(membersFile)) {
            for (List<String> cols : readCsvRows(membersFile, 4)) {
                Member member = new Member(
                        cols.get(0),
                        cols.get(1),
                        cols.get(2),
                        LocalDate.parse(cols.get(3))
                );
                memberRepository.save(member);
            }
        }

        if (Files.exists(transactionsFile)) {
            for (List<String> cols : readCsvRows(transactionsFile, 7)) {
                LocalDate returnDate = cols.get(5).isEmpty() ? null : LocalDate.parse(cols.get(5));
                Transaction tx = new Transaction(
                        cols.get(0),
                        cols.get(1),
                        cols.get(2),
                        LocalDate.parse(cols.get(3)),
                        LocalDate.parse(cols.get(4)),
                        returnDate,
                        Long.parseLong(cols.get(6))
                );
                transactionRepository.save(tx);
            }
        }
    }

    private List<List<String>> readCsvRows(Path file, int expectedColumns) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<List<String>> rows = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            List<String> cols = parseCsvLine(line);
            if (cols.size() != expectedColumns) {
                throw new IOException("Malformed CSV row in " + file.getFileName() + " at line " + (i + 1)
                        + ": expected " + expectedColumns + " columns, got " + cols.size());
            }
            rows.add(cols);
        }
        return rows;
    }

    static String toCsvRow(String... fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escapeCsvField(fields[i]));
        }
        return sb.toString();
    }

    private static String escapeCsvField(String field) {
        if (field == null) {
            return "";
        }
        boolean needsQuotes = field.indexOf(',') >= 0
                || field.indexOf('"') >= 0
                || field.indexOf('\n') >= 0
                || field.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return field;
        }
        return '"' + field.replace("\"", "\"\"") + '"';
    }

    static List<String> parseCsvLine(String line) throws IOException {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
            }
        }
        if (inQuotes) {
            throw new IOException("Malformed CSV line with unclosed quote: " + line);
        }
        fields.add(current.toString());
        return fields;
    }
}

