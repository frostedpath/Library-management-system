package com.lms.service;

import com.lms.exception.MemberNotFoundException;
import com.lms.model.Member;
import com.lms.repository.Repository;
import com.lms.util.Validation;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Handles library member registration, lookup, listing, and removal.
 */
public class MemberService {

    private final Repository<Member, String> memberRepository;

    public MemberService(Repository<Member, String> memberRepository) {
        this.memberRepository = Objects.requireNonNull(memberRepository, "Member repository cannot be null.");
    }

    public Member registerMember(String memberId, String name, String email) {
        String normalizedId = Validation.requireSingleLine(memberId, "Member ID");
        if (memberRepository.existsById(normalizedId)) {
            throw new IllegalArgumentException("Member with ID '" + normalizedId + "' already exists.");
        }
        Member member = new Member(normalizedId, name, email);
        return memberRepository.save(member);
    }

    public Member registerMemberWithAutoId(String name, String email) {
        List<String> existingIds = memberRepository.findAll().stream()
                .map(Member::getMemberId)
                .toList();
        String generatedId = Validation.nextSequentialId(existingIds, "M", 3);
        return registerMember(generatedId, name, email);
    }

    public void removeMember(String memberId) throws MemberNotFoundException {
        Member member = getMemberById(memberId);
        memberRepository.deleteById(member.getMemberId());
    }

    public Member getMemberById(String memberId) throws MemberNotFoundException {
        String normalizedId = Validation.requireSingleLine(memberId, "Member ID");
        return memberRepository.findById(normalizedId)
                .orElseThrow(() -> new MemberNotFoundException("No member found with ID: " + normalizedId));
    }

    public List<Member> listAllMembers() {
        return memberRepository.findAll().stream()
                .sorted(Comparator.comparing(Member::getMemberId, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}

