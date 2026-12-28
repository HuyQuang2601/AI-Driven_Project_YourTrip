ALTER TABLE destination
    ADD COLUMN geo_lon DOUBLE NULL,
    ADD COLUMN geo_lat DOUBLE NULL,
    ADD COLUMN geo_groups VARCHAR(120) NULL,
    ADD COLUMN geo_address VARCHAR(512) NULL;
-- Revalidate previously imported points against the radius on the next sync.
UPDATE destination SET region_verified=FALSE WHERE geoapify_key IS NOT NULL;
