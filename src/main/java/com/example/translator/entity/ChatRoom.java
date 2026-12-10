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

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private AppUser createdBy;

    @ManyToMany
    @JoinTable(name = "chat_room_members",
            joinColumns = @JoinColumn(name = "room_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id"),
            uniqueConstraints = @UniqueConstraint(columnNames = {"room_id", "user_id"}))
    private Set<AppUser> members = new HashSet<>();

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected ChatRoom() {}

    public ChatRoom(String name, AppUser creator) {
        this.name = name.trim();
        this.createdBy = creator;
        this.members.add(creator);
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public AppUser getCreatedBy() { return createdBy; }
    public Set<AppUser> getMembers() { return members; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean hasMember(UUID userId) { return members.stream().anyMatch(member -> member.getId().equals(userId)); }
    public void addMember(AppUser user) { members.add(user); }
}
