CREATE TABLE search_hot_config (
    id INT PRIMARY KEY CHECK (id = 1),
    keywords_json TEXT NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL
);

INSERT INTO search_hot_config (id,keywords_json,updated_at)
VALUES (1,'[]',CURRENT_TIMESTAMP(6));
