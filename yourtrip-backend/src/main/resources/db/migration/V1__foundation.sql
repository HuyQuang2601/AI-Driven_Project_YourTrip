CREATE TABLE area (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    city VARCHAR(120) NOT NULL,
    name VARCHAR(120) NOT NULL,
    UNIQUE (city, name)
);
CREATE TABLE destination (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    area_id BIGINT NOT NULL,
    name VARCHAR(180) NOT NULL,
    category VARCHAR(80) NOT NULL,
    estimated_vnd BIGINT NOT NULL CHECK (estimated_vnd >= 0),
    is_open BOOLEAN NOT NULL DEFAULT TRUE,
    FOREIGN KEY (area_id) REFERENCES area(id)
);
CREATE TABLE crowd_report (
    area_id BIGINT NOT NULL,
    period_type VARCHAR(8) NOT NULL CHECK (period_type IN ('WEEK','MONTH')),
    period_start DATE NOT NULL,
    crowd_level VARCHAR(8) NOT NULL CHECK (crowd_level IN ('BUSY','QUIET')),
    source VARCHAR(250) NOT NULL,
    PRIMARY KEY (area_id, period_type, period_start),
    CHECK ((period_type = 'WEEK' AND WEEKDAY(period_start) = 0)
        OR (period_type = 'MONTH' AND DAYOFMONTH(period_start) = 1)),
    FOREIGN KEY (area_id) REFERENCES area(id)
);
CREATE TABLE trip (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(180) NOT NULL,
    budget_vnd BIGINT NOT NULL CHECK (budget_vnd >= 0)
);
CREATE TABLE trip_day (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    trip_id BIGINT NOT NULL,
    day_number INTEGER NOT NULL CHECK (day_number > 0),
    UNIQUE (trip_id, day_number),
    FOREIGN KEY (trip_id) REFERENCES trip(id) ON DELETE CASCADE
);
CREATE TABLE activity (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    day_id BIGINT NOT NULL,
    destination_id BIGINT NOT NULL,
    position INTEGER NOT NULL CHECK (position > 0),
    UNIQUE (day_id, position),
    FOREIGN KEY (day_id) REFERENCES trip_day(id) ON DELETE CASCADE,
    FOREIGN KEY (destination_id) REFERENCES destination(id)
);
CREATE TABLE expense (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    day_id BIGINT NOT NULL,
    label VARCHAR(160) NOT NULL,
    amount_vnd BIGINT NOT NULL CHECK (amount_vnd >= 0),
    FOREIGN KEY (day_id) REFERENCES trip_day(id) ON DELETE CASCADE
);
