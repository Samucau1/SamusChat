CREATE TABLE server_invites (
    id VARCHAR(36) PRIMARY KEY,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    server_id BIGINT NOT NULL REFERENCES servers(id),
    created_by VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    max_uses INTEGER NOT NULL,
    uses INTEGER NOT NULL DEFAULT 0,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT server_invite_limits CHECK (max_uses BETWEEN 1 AND 100 AND uses BETWEEN 0 AND max_uses)
);
CREATE INDEX server_invites_server_created ON server_invites(server_id, created_at);
