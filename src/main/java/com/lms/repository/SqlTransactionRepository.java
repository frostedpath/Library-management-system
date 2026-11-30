package com.lms.repository;

import com.lms.model.Transaction;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite-backed implementation of {@link Repository} for {@link Transaction} entities.
 */
public class SqlTransactionRepository implements Repository<Transaction, String> {

    private final SqlDatabase database;

    public SqlTransactionRepository(SqlDatabase database) {
        this.database = Objects.requireNonNull(database, "Database cannot be null.");
    }

    @Override
    public Transaction save(Transaction entity) {
        Objects.requireNonNull(entity, "Transaction entity cannot be null.");
        String sql = """
                INSERT INTO transactions (transaction_id, book_isbn, member_id, borrow_date, due_date, return_date, fine_amount)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(transaction_id) DO UPDATE SET
                    return_date = excluded.return_date,
                    fine_amount = excluded.fine_amount;
                """;
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, entity.getTransactionId());
            ps.setString(2, entity.getBookIsbn());
            ps.setString(3, entity.getMemberId());
            ps.setString(4, entity.getBorrowDate().toString());
            ps.setString(5, entity.getDueDate().toString());
            ps.setString(6, entity.getReturnDate() != null ? entity.getReturnDate().toString() : null);
            ps.setLong(7, entity.getFineAmount());
            ps.executeUpdate();
            return entity;
        } catch (SQLException e) {
            throw new RuntimeException("Database error saving transaction " + entity.getTransactionId() + ": " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<Transaction> findById(String transactionId) {
        if (transactionId == null || transactionId.isBlank()) {
            return Optional.empty();
        }
        String sql = "SELECT transaction_id, book_isbn, member_id, borrow_date, due_date, return_date, fine_amount FROM transactions WHERE transaction_id = ?;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, transactionId.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Database error finding transaction by ID " + transactionId + ": " + e.getMessage(), e);
        }
    }

    @Override
    public List<Transaction> findAll() {
        String sql = "SELECT transaction_id, book_isbn, member_id, borrow_date, due_date, return_date, fine_amount FROM transactions;";
        List<Transaction> transactions = new ArrayList<>();
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                transactions.add(mapRow(rs));
            }
            return transactions;
        } catch (SQLException e) {
            throw new RuntimeException("Database error finding all transactions: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean existsById(String transactionId) {
        if (transactionId == null || transactionId.isBlank()) {
            return false;
        }
        String sql = "SELECT 1 FROM transactions WHERE transaction_id = ? LIMIT 1;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, transactionId.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Database error checking existence of transaction " + transactionId + ": " + e.getMessage(), e);
        }
    }

    @Override
    public boolean deleteById(String transactionId) {
        if (transactionId == null || transactionId.isBlank()) {
            return false;
        }
        String sql = "DELETE FROM transactions WHERE transaction_id = ?;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, transactionId.trim());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Database error deleting transaction " + transactionId + ": " + e.getMessage(), e);
        }
    }

    @Override
    public long count() {
        String sql = "SELECT COUNT(*) FROM transactions;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getLong(1);
            }
            return 0L;
        } catch (SQLException e) {
            throw new RuntimeException("Database error counting transactions: " + e.getMessage(), e);
        }
    }

    @Override
    public void clear() {
        String sql = "DELETE FROM transactions;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Database error clearing transactions: " + e.getMessage(), e);
        }
    }

    private Transaction mapRow(ResultSet rs) throws SQLException {
        String returnDateStr = rs.getString("return_date");
        LocalDate returnDate = (returnDateStr != null && !returnDateStr.isBlank()) ? LocalDate.parse(returnDateStr) : null;
        return new Transaction(
                rs.getString("transaction_id"),
                rs.getString("book_isbn"),
                rs.getString("member_id"),
                LocalDate.parse(rs.getString("borrow_date")),
                LocalDate.parse(rs.getString("due_date")),
                returnDate,
                rs.getLong("fine_amount")
        );
    }
}
