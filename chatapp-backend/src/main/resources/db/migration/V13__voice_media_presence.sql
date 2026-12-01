-- NULL preserves unknown media state for clients that do not announce it yet.
ALTER TABLE voice_presences ADD COLUMN muted BOOLEAN;
ALTER TABLE voice_presences ADD COLUMN camera_enabled BOOLEAN;
ALTER TABLE voice_presences ADD COLUMN sharing BOOLEAN;
