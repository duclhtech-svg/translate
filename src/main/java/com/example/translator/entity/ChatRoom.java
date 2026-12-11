package com.example.translator.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "chat_rooms")
public class ChatRoom {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "language_a", nullable = false, length = 12)
    private String languageA;

    @Column(name = "language_b", nullable = false, length = 12)
    private String languageB;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private AppUser createdBy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "language_a_user_id", nullable = false)
    private AppUser languageAUser;

    @ManyToMany
    @JoinTable(name = "chat_room_members",
            joinColumns = @JoinColumn(name = "room_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id"),
            uniqueConstraints = @UniqueConstraint(columnNames = {"room_id", "user_id"}))
    private Set<AppUser> members = new HashSet<>();

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected ChatRoom() {}

    public ChatRoom(String name, AppUser creator, String languageA, String languageB) {
        this.name = name.trim();
        this.createdBy = creator;
        this.languageAUser = creator;
        this.languageA = languageA;
        this.languageB = languageB;
        this.members.add(creator);
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getLanguageA() { return languageA; }
    public String getLanguageB() { return languageB; }
    public AppUser getCreatedBy() { return createdBy; }
    public AppUser getLanguageAUser() { return languageAUser; }
    public Set<AppUser> getMembers() { return members; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean hasMember(UUID userId) { return members.stream().anyMatch(member -> member.getId().equals(userId)); }
    public void addMember(AppUser user) { members.add(user); }
    public void removeMember(UUID userId) { members.removeIf(member -> member.getId().equals(userId)); }
    public void assignLanguageAUser(AppUser user) { this.languageAUser = user; }
    public void promoteAndReverseLanguages(AppUser user) {
        this.languageAUser = user;
        String previousLanguageA = languageA;
        languageA = languageB;
        languageB = previousLanguageA;
    }
    public String getLanguageForMember(UUID userId) {
        return languageAUser.getId().equals(userId) ? languageA : languageB;
    }
    public String getOtherLanguageForMember(UUID userId) {
        return languageAUser.getId().equals(userId) ? languageB : languageA;
    }
}
