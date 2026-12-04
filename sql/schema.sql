-- HostelMessManager schema (PostgreSQL)
-- University Hostel Room Allocation & Monthly Mess Billing System

CREATE TABLE IF NOT EXISTS students (
    student_id          SERIAL PRIMARY KEY,
    roll_number         VARCHAR(32)  NOT NULL UNIQUE,
    full_name           VARCHAR(120) NOT NULL,
    phone               VARCHAR(20),
    fee_clearance_status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (fee_clearance_status IN ('PAID', 'PENDING')),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS rooms (
    room_id             SERIAL PRIMARY KEY,
    room_number         VARCHAR(16)  NOT NULL UNIQUE,
    hostel_block        VARCHAR(32)  NOT NULL,
    max_capacity        INT          NOT NULL CHECK (max_capacity > 0),
    current_occupancy   INT          NOT NULL DEFAULT 0 CHECK (current_occupancy >= 0),
    CONSTRAINT chk_occupancy_lte_capacity
        CHECK (current_occupancy <= max_capacity)
);

CREATE TABLE IF NOT EXISTS room_allocations (
    allocation_id       SERIAL PRIMARY KEY,
    student_id          INT          NOT NULL REFERENCES students(student_id),
    room_id             INT          NOT NULL REFERENCES rooms(room_id),
    allocated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    released_at         TIMESTAMPTZ,
    is_active           BOOLEAN      NOT NULL DEFAULT TRUE,
    allocated_by_admin  INT
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_active_student_allocation
    ON room_allocations (student_id)
    WHERE is_active = TRUE;

CREATE TABLE IF NOT EXISTS mess_bills (
    bill_id             SERIAL PRIMARY KEY,
    student_id          INT          NOT NULL REFERENCES students(student_id),
    billing_month       DATE         NOT NULL,
    base_fee            NUMERIC(10,2) NOT NULL DEFAULT 4500.00,
    leave_days          INT          NOT NULL DEFAULT 0,
    rebate_amount       NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    late_fine           NUMERIC(10,2) NOT NULL DEFAULT 0.00,
    total_amount        NUMERIC(10,2) NOT NULL,
    due_date            DATE         NOT NULL,
    payment_date        DATE,
    status              VARCHAR(16)  NOT NULL DEFAULT 'UNPAID'
        CHECK (status IN ('UNPAID', 'PAID', 'CANCELLED')),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS admin_users (
    admin_id            SERIAL PRIMARY KEY,
    username            VARCHAR(64)  NOT NULL UNIQUE,
    password_hash       VARCHAR(100) NOT NULL,
    failed_login_attempts INT        NOT NULL DEFAULT 0,
    locked_until        TIMESTAMPTZ,
    is_active           BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS audit_trail (
    audit_id            SERIAL PRIMARY KEY,
    event_type          VARCHAR(64)  NOT NULL,
    entity_type         VARCHAR(64)  NOT NULL,
    entity_id           INT,
    details             TEXT,
    admin_id            INT,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- Seed data for local demos
INSERT INTO rooms (room_number, hostel_block, max_capacity, current_occupancy) VALUES
    ('A-101', 'A', 3, 0),
    ('A-102', 'A', 2, 0),
    ('B-201', 'B', 4, 0)
ON CONFLICT (room_number) DO NOTHING;

INSERT INTO students (roll_number, full_name, phone, fee_clearance_status) VALUES
    ('CS2021-001', 'Asha Verma',   '9876500001', 'PAID'),
    ('CS2021-002', 'Rohan Mehta',  '9876500002', 'PENDING'),
    ('EE2022-014', 'Neha Kapoor',  '9876500003', 'PAID')
ON CONFLICT (roll_number) DO NOTHING;
