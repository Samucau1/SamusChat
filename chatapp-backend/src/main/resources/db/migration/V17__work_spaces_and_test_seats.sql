-- Existing servers stay communities; personal direct messages are unchanged.
ALTER TABLE servers ADD COLUMN space_type VARCHAR(255) NOT NULL DEFAULT 'COMMUNITY';
ALTER TABLE servers ADD COLUMN premium_seat_limit INTEGER NOT NULL DEFAULT 0;
ALTER TABLE servers ADD COLUMN premium_plan VARCHAR(255);
ALTER TABLE servers ADD CONSTRAINT valid_space_type CHECK (space_type IN ('COMMUNITY','WORK'));
ALTER TABLE servers ADD CONSTRAINT valid_test_seats CHECK (
 (space_type='COMMUNITY' AND premium_seat_limit=0 AND premium_plan IS NULL) OR
 (space_type='WORK' AND premium_seat_limit=10 AND premium_plan IS NOT NULL AND premium_plan='TEST'));
