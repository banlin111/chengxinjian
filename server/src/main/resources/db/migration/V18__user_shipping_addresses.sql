CREATE TABLE user_shipping_address (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL,
    recipient VARCHAR(64) NOT NULL,
    phone CHAR(11) NOT NULL,
    province_code CHAR(6) NOT NULL,
    city_code CHAR(6) NOT NULL,
    district_code CHAR(6) NOT NULL,
    detail VARCHAR(256) NOT NULL,
    default_slot SMALLINT,
    version INT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CHECK (default_slot IS NULL OR default_slot=1),
    UNIQUE (user_id, default_slot),
    FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE
);
