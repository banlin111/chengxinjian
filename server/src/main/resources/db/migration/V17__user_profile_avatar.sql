CREATE TABLE user_profile_avatar (
    user_id VARCHAR(36) PRIMARY KEY,
    asset_id VARCHAR(36) NOT NULL UNIQUE,
    FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE,
    FOREIGN KEY (asset_id) REFERENCES media_asset(id) ON DELETE CASCADE
);
