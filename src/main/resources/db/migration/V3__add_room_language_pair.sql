ALTER TABLE chat_rooms
    ADD COLUMN language_a VARCHAR(12) NOT NULL DEFAULT 'vi',
    ADD COLUMN language_b VARCHAR(12) NOT NULL DEFAULT 'ja',
    ADD COLUMN language_a_user_id BINARY(16) NULL;

UPDATE chat_rooms cr
JOIN app_users creator ON creator.id = cr.created_by
SET cr.language_a = CASE
        WHEN creator.preferred_language IN ('en', 'vi', 'ja', 'ko', 'fr', 'de', 'es', 'zh')
            THEN creator.preferred_language
        ELSE 'vi'
    END,
    cr.language_b = CASE
        WHEN creator.preferred_language = 'ja' THEN 'vi'
        ELSE 'ja'
    END,
    cr.language_a_user_id = cr.created_by;

ALTER TABLE chat_rooms
    MODIFY COLUMN language_a_user_id BINARY(16) NOT NULL,
    ADD CONSTRAINT fk_chat_room_language_a_user
        FOREIGN KEY (language_a_user_id) REFERENCES app_users(id);
