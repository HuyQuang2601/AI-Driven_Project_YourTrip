-- Earlier imports assumed every result of a radius search belonged to its centre.
-- Keep activity references and admin edits intact until a fresh, scoped import confirms each ID.
ALTER TABLE destination ADD COLUMN region_verified BOOLEAN NOT NULL DEFAULT TRUE;
UPDATE destination SET region_verified=FALSE WHERE geoapify_key IS NOT NULL;
INSERT IGNORE INTO area(city,name) VALUES ('Hà Nội','Khu vực Geoapify');
