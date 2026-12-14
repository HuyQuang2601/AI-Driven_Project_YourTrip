CREATE TABLE plan_preview (
    id CHAR(36) PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    name VARCHAR(180) NOT NULL,
    budget BIGINT NOT NULL,
    itinerary JSON NOT NULL,
    saved_trip CHAR(36),
    expires_at TIMESTAMP NOT NULL,
    INDEX (expires_at),
    FOREIGN KEY (owner_id) REFERENCES app_account(id)
);
