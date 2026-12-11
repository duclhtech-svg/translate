ALTER TABLE chat_messages ADD COLUMN original_language VARCHAR(12) NULL;

UPDATE chat_messages cm
JOIN app_users sender ON sender.id = cm.sender_id
SET cm.original_language = sender.preferred_language;

ALTER TABLE chat_messages MODIFY original_language VARCHAR(12) NOT NULL;
