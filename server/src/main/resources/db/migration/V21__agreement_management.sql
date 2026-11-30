ALTER TABLE agreement_version ADD revision INT NOT NULL DEFAULT 1;
ALTER TABLE agreement_version ADD approval_ref VARCHAR(180);
CREATE TABLE agreement_publication_lock (agreement_type VARCHAR(16) PRIMARY KEY);
INSERT INTO agreement_publication_lock VALUES ('privacy'),('user'),('membership');
INSERT INTO permission(code,name,module) VALUES
    ('agreements:manage','维护协议版本','agreements'),
    ('agreements:publish','发布协议版本','agreements');
