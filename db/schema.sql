-- Mind Canvas schema (MySQL 8).
-- This file is the single source of truth for table creation.
-- Spring Boot runs it on startup (classpath:db/schema.sql, idempotent);
-- it can also be applied manually:
--   mysql --defaults-extra-file=... mind_canvas < db/schema.sql

CREATE TABLE IF NOT EXISTS subject (
    id CHAR(36) PRIMARY KEY,
    created_at DATETIME NOT NULL
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS analysis_case (
    id CHAR(36) PRIMARY KEY,
    subject_id CHAR(36) NOT NULL,
    created_at DATETIME NOT NULL,
    completed_at DATETIME NULL,
    FOREIGN KEY (subject_id) REFERENCES subject (id),
    INDEX idx_case_subject_created (subject_id, created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS artwork (
    id CHAR(36) PRIMARY KEY,
    case_id CHAR(36) NOT NULL UNIQUE,
    storage_key VARCHAR(512) NOT NULL,
    original_filename VARCHAR(255) NULL,
    content_type VARCHAR(100) NOT NULL,
    file_size BIGINT NOT NULL,
    created_at DATETIME NOT NULL,
    FOREIGN KEY (case_id) REFERENCES analysis_case (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS artwork_analysis (
    artwork_id CHAR(36) PRIMARY KEY,
    width INT NOT NULL,
    height INT NOT NULL,
    foreground_ratio DOUBLE NOT NULL,
    bbox_width_ratio DOUBLE NOT NULL,
    bbox_height_ratio DOUBLE NOT NULL,
    center_x DOUBLE NOT NULL,
    center_y DOUBLE NOT NULL,
    left_ratio DOUBLE NOT NULL,
    center_ratio DOUBLE NOT NULL,
    right_ratio DOUBLE NOT NULL,
    upper_ratio DOUBLE NOT NULL,
    middle_ratio DOUBLE NOT NULL,
    lower_ratio DOUBLE NOT NULL,
    edge_density DOUBLE NOT NULL,
    connected_component_count INT NOT NULL,
    created_at DATETIME NOT NULL,
    FOREIGN KEY (artwork_id) REFERENCES artwork (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS assessment (
    case_id CHAR(36) PRIMARY KEY,
    answers JSON NOT NULL,
    depression_score INT NOT NULL,
    anxiety_score INT NOT NULL,
    stress_score INT NOT NULL,
    created_at DATETIME NOT NULL,
    FOREIGN KEY (case_id) REFERENCES analysis_case (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS report (
    case_id CHAR(36) PRIMARY KEY,
    content TEXT NOT NULL,
    provider VARCHAR(100) NOT NULL,
    model_id VARCHAR(255) NOT NULL,
    retrieved_chunk_ids JSON NULL,
    input_tokens INT NULL,
    output_tokens INT NULL,
    latency_ms INT NULL,
    created_at DATETIME NOT NULL,
    FOREIGN KEY (case_id) REFERENCES analysis_case (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS appointment (
    id CHAR(36) PRIMARY KEY,
    subject_id CHAR(36) NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    FOREIGN KEY (subject_id) REFERENCES subject (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4;
