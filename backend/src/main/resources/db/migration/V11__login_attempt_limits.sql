CREATE TABLE auth_login_attempts (
    role VARCHAR(8) NOT NULL,
    login_id VARCHAR(80) NOT NULL,
    failed_attempts INT NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (role, login_id),
    KEY idx_auth_login_attempts_expires_at (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
