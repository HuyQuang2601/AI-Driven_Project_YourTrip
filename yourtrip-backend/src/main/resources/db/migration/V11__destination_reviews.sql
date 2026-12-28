CREATE TABLE destination_review (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    destination_id BIGINT NOT NULL,
    account_id BIGINT NOT NULL,
    stars TINYINT NOT NULL CHECK (stars BETWEEN 1 AND 5),
    comment_text VARCHAR(1000) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','HIDDEN')),
    revision BIGINT NOT NULL DEFAULT 1,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (destination_id, account_id),
    INDEX published (status, destination_id),
    FOREIGN KEY (destination_id) REFERENCES destination(id) ON DELETE CASCADE,
    FOREIGN KEY (account_id) REFERENCES app_account(id) ON DELETE CASCADE
);
