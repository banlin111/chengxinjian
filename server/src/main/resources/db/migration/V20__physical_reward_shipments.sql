CREATE TABLE physical_reward_shipment (
    id VARCHAR(36) PRIMARY KEY,
    order_id VARCHAR(36) NOT NULL UNIQUE,
    carrier_code VARCHAR(48) NOT NULL,
    carrier_name VARCHAR(64) NOT NULL,
    tracking_no VARCHAR(80) NOT NULL,
    version INT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    received_at TIMESTAMP(6),
    FOREIGN KEY(order_id) REFERENCES physical_reward_order(id),
    UNIQUE(carrier_code,tracking_no)
);
INSERT INTO permission(code,name,module) VALUES ('orders:ship','登记和更正奖励订单运单','orders');
