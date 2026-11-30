package com.lms.repository;

import com.lms.model.Member;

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
 * SQLite-backed implementation of {@link Repository} for {@link Member} entities.
 */
public class SqlMemberRepository implements Repository<Member, String> {

    private final SqlDatabase database;

    public SqlMemberRepository(SqlDatabase database) {
        this.database = Objects.requireNonNull(database, "Database cannot be null.");
    }

    @Override
    public Member save(Member entity) {
        Objects.requireNonNull(entity, "Member entity cannot be null.");
        String sql = """
                INSERT INTO members (member_id, name, email, membership_date)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(member_id) DO UPDATE SET
                    name = excluded.name,
                    email = excluded.email;
                """;
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, entity.getMemberId());
            ps.setString(2, entity.getName());
            ps.setString(3, entity.getEmail());
            ps.setString(4, entity.getMembershipDate().toString());
            ps.executeUpdate();
            return entity;
        } catch (SQLException e) {
            throw new RuntimeException("Database error saving member with ID " + entity.getMemberId() + ": " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<Member> findById(String memberId) {
        if (memberId == null || memberId.isBlank()) {
            return Optional.empty();
        }
        String sql = "SELECT member_id, name, email, membership_date FROM members WHERE member_id = ?;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, memberId.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
                return Optional.empty();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Database error finding member by ID " + memberId + ": " + e.getMessage(), e);
        }
    }

    @Override
    public List<Member> findAll() {
        String sql = "SELECT member_id, name, email, membership_date FROM members;";
        List<Member> members = new ArrayList<>();
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                members.add(mapRow(rs));
            }
            return members;
        } catch (SQLException e) {
            throw new RuntimeException("Database error finding all members: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean existsById(String memberId) {
        if (memberId == null || memberId.isBlank()) {
            return false;
        }
        String sql = "SELECT 1 FROM members WHERE member_id = ? LIMIT 1;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, memberId.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Database error checking existence of member with ID " + memberId + ": " + e.getMessage(), e);
        }
    }

    @Override
    public boolean deleteById(String memberId) {
        if (memberId == null || memberId.isBlank()) {
            return false;
        }
        String sql = "DELETE FROM members WHERE member_id = ?;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, memberId.trim());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Database error deleting member with ID " + memberId + ": " + e.getMessage(), e);
        }
    }

    @Override
    public long count() {
        String sql = "SELECT COUNT(*) FROM members;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getLong(1);
            }
            return 0L;
        } catch (SQLException e) {
            throw new RuntimeException("Database error counting members: " + e.getMessage(), e);
        }
    }

    @Override
    public void clear() {
        String sql = "DELETE FROM members;";
        try (Connection conn = database.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Database error clearing members: " + e.getMessage(), e);
        }
    }

    private Member mapRow(ResultSet rs) throws SQLException {
        return new Member(
                rs.getString("member_id"),
                rs.getString("name"),
                rs.getString("email"),
                LocalDate.parse(rs.getString("membership_date"))
        );
    }
}
