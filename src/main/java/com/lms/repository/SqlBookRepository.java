package com.lms.repository;

import com.lms.model.Book;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite-backed implementation of {@link Repository} for {@link Book} entities.
 */
public class SqlBookRepository implements Repository<Book, String> {

    private final SqlDatabase database;

    public SqlBookRepository(SqlDatabase database) {
        this.database = Objects.requireNonNull(database, "Database cannot be null.");
    }

    @Override
    public Book save(Book entity) {
        Objects.requireNonNull(entity, "Book entity cannot be null.");
        String sql = """
                INSERT INTO books (isbn, title, author, total_copies, available_copies)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(isbn) DO UPDATE SET
                    title = excluded.title,
                    author = excluded.author,
                    total_copies = excluded.total_copies,
                    available_copies = excluded.available_copies;
                """;
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, entity.getIsbn());
            ps.setString(2, entity.getTitle());
            ps.setString(3, entity.getAuthor());
            ps.setInt(4, entity.getTotalCopies());
            ps.setInt(5, entity.getAvailableCopies());
            ps.executeUpdate();
            return entity;
        } catch (SQLException e) {
            throw new RuntimeException("Database error saving book with ISBN " + entity.getIsbn() + ": " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<Book> findById(String isbn) {
        if (isbn == null || isbn.isBlank()) {
            return Optional.empty();
        }
        String sql = "SELECT isbn, title, author, total_copies, available_copies FROM books WHERE isbn = ?;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, isbn.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Database error finding book by ISBN " + isbn + ": " + e.getMessage(), e);
        }
    }

    @Override
    public List<Book> findAll() {
        String sql = "SELECT isbn, title, author, total_copies, available_copies FROM books;";
        List<Book> books = new ArrayList<>();
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                books.add(mapRow(rs));
            }
            return books;
        } catch (SQLException e) {
            throw new RuntimeException("Database error finding all books: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean existsById(String isbn) {
        if (isbn == null || isbn.isBlank()) {
            return false;
        }
        String sql = "SELECT 1 FROM books WHERE isbn = ? LIMIT 1;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, isbn.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Database error checking existence of book with ISBN " + isbn + ": " + e.getMessage(), e);
        }
    }

    @Override
    public boolean deleteById(String isbn) {
        if (isbn == null || isbn.isBlank()) {
            return false;
        }
        String sql = "DELETE FROM books WHERE isbn = ?;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, isbn.trim());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Database error deleting book with ISBN " + isbn + ": " + e.getMessage(), e);
        }
    }

    @Override
    public long count() {
        String sql = "SELECT COUNT(*) FROM books;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getLong(1);
            }
            return 0L;
        } catch (SQLException e) {
            throw new RuntimeException("Database error counting books: " + e.getMessage(), e);
        }
    }

    @Override
    public void clear() {
        String sql = "DELETE FROM books;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Database error clearing books: " + e.getMessage(), e);
        }
    }

    private Book mapRow(ResultSet rs) throws SQLException {
        return new Book(
                rs.getString("isbn"),
                rs.getString("title"),
                rs.getString("author"),
                rs.getInt("total_copies"),
                rs.getInt("available_copies")
        );
    }
}
