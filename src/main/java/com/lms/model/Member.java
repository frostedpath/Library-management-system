package com.lms.model;

import com.lms.util.Validation;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Represents a registered library member.
 */
public class Member {

    private final String memberId;
    private String name;
    private String email;
    private final LocalDate membershipDate;

    public Member(String memberId, String name, String email) {
        this(memberId, name, email, LocalDate.now());
    }

    public Member(String memberId, String name, String email, LocalDate membershipDate) {
        this.memberId = Validation.requireSingleLine(memberId, "Member ID");
        this.name = Validation.requireSingleLine(name, "Member name");
        this.email = Validation.requireValidEmail(email);
        this.membershipDate = Validation.requireNonNull(membershipDate, "Membership date");
    }

    public String getMemberId() {
        return memberId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = Validation.requireSingleLine(name, "Member name");
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = Validation.requireValidEmail(email);
    }

    public LocalDate getMembershipDate() {
        return membershipDate;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Member other)) return false;
        return memberId.equals(other.memberId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(memberId);
    }

    @Override
    public String toString() {
        return String.format("ID: %s | Name: %s | Email: %s | Joined: %s",
                memberId, name, email, membershipDate);
    }
}

