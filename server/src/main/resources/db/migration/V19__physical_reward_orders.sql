ALTER TABLE recording_reward_rule MODIFY COLUMN course_id VARCHAR(36) NULL;
ALTER TABLE recording_reward_rule ADD physical_name VARCHAR(200);
ALTER TABLE recording_reward_rule ADD CHECK (
    (course_id IS NOT NULL AND physical_name IS NULL) OR (course_id IS NULL AND physical_name IS NOT NULL)
);

ALTER TABLE recording_reward_claim MODIFY COLUMN course_id VARCHAR(36) NULL;
ALTER TABLE recording_reward_claim MODIFY COLUMN entitlement_id VARCHAR(36) NULL;
ALTER TABLE recording_reward_claim ADD address_id VARCHAR(36);
ALTER TABLE recording_reward_claim ADD address_version INT;
ALTER TABLE recording_reward_claim ADD CHECK (
    (course_id IS NOT NULL AND entitlement_id IS NOT NULL AND address_id IS NULL AND address_version IS NULL)
    OR (course_id IS NULL AND entitlement_id IS NULL AND address_id IS NOT NULL AND address_version IS NOT NULL AND address_version>0)
);

-- One order per claim. The address book has a separate lifetime from the order.
CREATE TABLE physical_reward_order (
    id VARCHAR(36) PRIMARY KEY,
    user_id VARCHAR(36) NOT NULL,
    title VARCHAR(200) NOT NULL,
    total_fen INT NOT NULL DEFAULT 0 CHECK (total_fen=0),
    paid_fen INT NOT NULL DEFAULT 0 CHECK (paid_fen=0),
    recipient VARCHAR(64) NOT NULL,
    phone CHAR(11) NOT NULL,
    province_code CHAR(6) NOT NULL,
    city_code CHAR(6) NOT NULL,
    district_code CHAR(6) NOT NULL,
    detail VARCHAR(256) NOT NULL,
    was_default BOOLEAN NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    FOREIGN KEY(id) REFERENCES recording_reward_claim(id),
    FOREIGN KEY(user_id) REFERENCES app_user(id)
);
CREATE INDEX ix_physical_order_owner ON physical_reward_order(user_id,created_at,id);
INSERT INTO permission(code,name,module) VALUES ('orders:read-address','查看履约订单收件快照','orders');
