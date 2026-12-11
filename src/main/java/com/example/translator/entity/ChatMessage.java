package com.example.translator.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_messages", indexes = @Index(name = "idx_chat_messages_room_sent", columnList = "room_id, sent_at"))
public class ChatMessage {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private ChatRoom room;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private AppUser sender;

    @Column(nullable = false, length = 4000)
    private String content;

    @Column(name = "original_language", nullable = false, length = 12)
    private String originalLanguage;

    @Column(name = "translations_json", columnDefinition = "TEXT")
    private String translationsJson;

    @Column(nullable = false, updatable = false)
    private Instant sentAt = Instant.now();

    protected ChatMessage() {}

    public ChatMessage(ChatRoom room, AppUser sender, String content, String originalLanguage) {
        this.room = room;
        this.sender = sender;
        this.content = content;
        this.originalLanguage = originalLanguage;
    }

    public UUID getId() { return id; }
    public ChatRoom getRoom() { return room; }
    public AppUser getSender() { return sender; }
    public String getContent() { return content; }
    public String getOriginalLanguage() { return originalLanguage; }
    public String getTranslationsJson() { return translationsJson; }
    public Instant getSentAt() { return sentAt; }
    public void setTranslationsJson(String translationsJson) { this.translationsJson = translationsJson; }
}
