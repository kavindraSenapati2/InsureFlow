CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    email VARCHAR(160) NOT NULL UNIQUE,
    full_name VARCHAR(120) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE policies (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    policy_number VARCHAR(40) NOT NULL UNIQUE,
    customer_id BIGINT NOT NULL,
    customer_email VARCHAR(160) NOT NULL,
    holder_name VARCHAR(120) NOT NULL,
    policy_type VARCHAR(32) NOT NULL,
    coverage_amount DECIMAL(14, 2) NOT NULL,
    deductible DECIMAL(12, 2) NOT NULL,
    holder_age INT NOT NULL,
    risk_tier VARCHAR(16) NOT NULL,
    annual_premium DECIMAL(12, 2) NOT NULL,
    monthly_premium DECIMAL(12, 2) NOT NULL,
    status VARCHAR(24) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_policies_customer_id ON policies (customer_id);
CREATE INDEX idx_policies_status ON policies (status);
