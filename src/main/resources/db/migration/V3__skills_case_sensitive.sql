ALTER TABLE skills
    ADD COLUMN case_sensitive BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE skills
SET case_sensitive = TRUE
WHERE name IN ('C', 'R', 'Go', 'D', 'Rust', 'Gin', 'Fiber');
