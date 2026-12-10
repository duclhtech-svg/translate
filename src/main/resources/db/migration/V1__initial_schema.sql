CREATE TABLE app_users (
    id BINARY(16) NOT NULL PRIMARY KEY,
    email VARCHAR(190) NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    preferred_language VARCHAR(12) NOT NULL DEFAULT 'en',
    created_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_app_users_email UNIQUE (email)
);

CREATE TABLE translation_jobs (
    id BINARY(16) NOT NULL PRIMARY KEY,
    owner_id BINARY(16) NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    raw_object_key VARCHAR(512) NOT NULL,
    translated_object_key VARCHAR(512),
    source_language VARCHAR(12) NOT NULL,
    target_language VARCHAR(12) NOT NULL,
    status VARCHAR(20) NOT NULL,
    failure_reason VARCHAR(1000),
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6),
    INDEX idx_translation_owner_created (owner_id, created_at),
    CONSTRAINT fk_translation_owner FOREIGN KEY (owner_id) REFERENCES app_users(id)
);

CREATE TABLE chat_rooms (
    id BINARY(16) NOT NULL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    created_by BINARY(16) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    INDEX idx_chat_room_creator (created_by),
    CONSTRAINT fk_chat_room_creator FOREIGN KEY (created_by) REFERENCES app_users(id)
);

CREATE TABLE chat_room_members (
    room_id BINARY(16) NOT NULL,
    user_id BINARY(16) NOT NULL,
    PRIMARY KEY (room_id, user_id),
    CONSTRAINT fk_room_member_room FOREIGN KEY (room_id) REFERENCES chat_rooms(id),
    CONSTRAINT fk_room_member_user FOREIGN KEY (user_id) REFERENCES app_users(id)
);

CREATE TABLE chat_messages (
    id BINARY(16) NOT NULL PRIMARY KEY,
    room_id BINARY(16) NOT NULL,
    sender_id BINARY(16) NOT NULL,
    content VARCHAR(4000) NOT NULL,
    translations_json TEXT,
    sent_at TIMESTAMP(6) NOT NULL,
    INDEX idx_chat_messages_room_sent (room_id, sent_at),
    CONSTRAINT fk_chat_message_room FOREIGN KEY (room_id) REFERENCES chat_rooms(id),
    CONSTRAINT fk_chat_message_sender FOREIGN KEY (sender_id) REFERENCES app_users(id)
);
