ALTER TABLE trip ADD COLUMN public_id CHAR(36);
UPDATE trip SET public_id = UUID();
ALTER TABLE trip MODIFY public_id CHAR(36) NOT NULL, ADD UNIQUE (public_id);
ALTER TABLE activity ADD COLUMN cost_vnd BIGINT NOT NULL DEFAULT 0 CHECK (cost_vnd >= 0);
UPDATE activity a JOIN destination d ON d.id = a.destination_id SET a.cost_vnd = d.estimated_vnd;
