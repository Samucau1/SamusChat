CREATE TABLE bot_applications (
    id VARCHAR(36) PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    owner_email VARCHAR(255) NOT NULL,
    token_hash VARCHAR(64) UNIQUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE TABLE bot_installations (
    id BIGSERIAL PRIMARY KEY,
    bot_id VARCHAR(36) NOT NULL REFERENCES bot_applications(id),
    server_id BIGINT NOT NULL REFERENCES servers(id),
    read_messages BOOLEAN NOT NULL,
    send_messages BOOLEAN NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT bot_installation_unique UNIQUE(bot_id, server_id)
);
CREATE INDEX bot_installations_server ON bot_installations(server_id);
ALTER TABLE messages ADD COLUMN sender_bot BOOLEAN NOT NULL DEFAULT FALSE;
