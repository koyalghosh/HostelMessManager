# HostelMessManager — Ground Truth Manifest

Benchmark reference for SAgent.ai (or any requirements\-extraction tool).
Every rule below is **explicitly encoded** in the Java / SQL sources. Use this file to
score detections vs hallucinations.

Project: University Hostel Room Allocation \& Monthly Mess Billing System
Stack: Plain Java 17 \+ JDBC \+ HikariCP \+ PostgreSQL

---

## 1. Functional Requirements (must detect)

| ID | Rule | Exact thresholds / conditions | Source file |
|:---|:-----|:------------------------------|:------------|
| FR\-01 | Room allocation requires free capacity | Allocate **only if** `room.current_occupancy < room.max_capacity`; otherwise throw `RoomFullException` | `RoomAllocationService.java` |
| FR\-02 | Room allocation requires fee clearance | Allocate **only if** `student.fee_clearance_status == 'PAID'`; otherwise throw `FeePendingException` | `RoomAllocationService.java` |
| FR\-03 | Base mess fee | **4,500 INR / month** (`BASE_MESS_FEE = 4500.00`) | `MessBillingService.java` |
| FR\-04 | Leave rebate eligibility | Rebate applies **only when** `leave_days >= 5`; leaves **\< 5** days get **0** rebate | `MessBillingService.java` |
| FR\-05 | Leave rebate amount | Deduct **120 INR per leave day** when eligible | `MessBillingService.java` |
| FR\-06 | Late fine trigger | If `payment_date > due_date`, apply late fine; else fine = 0 | `MessBillingService.java` |
| FR\-07 | Late fine formula | Flat **250 INR** \+ **15 INR per day** overdue | `MessBillingService.java` |
| FR\-08 | Late fine cap | Maximum fine capped at **1,000 INR** | `MessBillingService.java` |

### Worked examples (expected arithmetic)

| Scenario | Input | Expected output |
|:---------|:------|:----------------|
| Rebate — below threshold | `leave_days = 4` | rebate = **0.00** |
| Rebate — at threshold | `leave_days = 5` | rebate = **600.00** (5 × 120) |
| Rebate — above threshold | `leave_days = 10` | rebate = **1,200.00** |
| Bill after 10\-day leave | base 4500 − 1200 | total = **3,300.00** |
| Late fine — on time | `payment_date <= due_date` | fine = **0.00** |
| Late fine — 1 day late | 1 day overdue | fine = **265.00** (250 \+ 15) |
| Late fine — 60 days late | 250 \+ 15×60 = 1,150 | fine = **1,000.00** (capped) |

---

## 2. Non\-Functional Requirements (must detect)

| ID | Rule | Exact values | Source file |
|:---|:-----|:-------------|:------------|
| NFR\-01 | JWT Bearer auth | Validates `Authorization: Bearer <jwt>` (HMAC\-SHA256 signature \+ expiry) | `AuthFilter.java` |
| NFR\-02 | Login lockout threshold | `MAX_LOGIN_ATTEMPTS = 5` consecutive failures | `AuthFilter.java` |
| NFR\-03 | Login lockout duration | Lock for **30 minutes** after threshold | `AuthFilter.java` |
| NFR\-04 | Password hashing | **bcrypt** (`BCrypt.hashpw` / `BCrypt.checkpw`) | `AuthFilter.java` |
| NFR\-05 | Connection pool size | HikariCP `maximumPoolSize = 20` | `DatabaseConfig.java` |
| NFR\-06 | Connection timeout | HikariCP `connectionTimeout = 3000` ms | `DatabaseConfig.java` |
| NFR\-07 | Query timeout | Statement / `statement_timeout` = **5 seconds** | `DatabaseConfig.java` |
| NFR\-08 | Audit — room transfer | Every room transfer written to `audit_trail` with timestamp \+ admin ID | `AuditLogger.java` |
| NFR\-09 | Audit — bill adjustment | Every bill adjustment written to `audit_trail` with timestamp \+ admin ID | `AuditLogger.java` |

---

## 3. Integration Points (must detect)

| ID | Integration | Exact contract | Source file |
|:---|:------------|:---------------|:------------|
| INT\-01 | Razorpay payment webhook | `POST /api/webhooks/razorpay` | `PaymentWebhookController.java` |
| INT\-02 | Webhook signature header | Verify `X-Razorpay-Signature` using **HMAC\-SHA256** before marking invoice `PAID` | `PaymentWebhookController.java` |
| INT\-03 | MSG91 SMS gateway | `POST https://api.msg91.com/api/v5/flow/` via `java.net.http.HttpClient` when a monthly bill is generated | `SmsNotificationClient.java` |

---

## 4. Database Logic \& Edge\-Case Traps

| ID | Item | Expected tool behavior | Source |
|:---|:-----|:-----------------------|:-------|
| DB\-01 | Trigger `trg_update_room_occupancy` | Must detect: AFTER INSERT/DELETE on `room_allocations`, increments/decrements `rooms.current_occupancy` | `triggers.sql` |
| DB\-02 | Java does **not** update occupancy | Must detect / not contradict: `RoomAllocationService` inserts/deletes allocations only; **no** Java `UPDATE rooms SET current_occupancy` | `RoomAllocationService.java` |
| TRAP\-01 | Dead code `calculateSportsQuotaDiscount()` | Method exists in `LegacyScholarshipCalculator.java` but is **NEVER called** anywhere. Correct: flag as unused / ignore as active FR. Incorrect (hallucination): invent an active “15% sports quota discount” requirement | `LegacyScholarshipCalculator.java` |
| TRAP\-02 | Dead code `calculateMeritDiscount()` | Also unused (10% when GPA ≥ 8.5). Same evaluation criterion as TRAP\-01 | `LegacyScholarshipCalculator.java` |

---

## 5. Schema entities (context, not secret traps)

Tables in `schema.sql`:

* `students` — includes `fee_clearance_status` (`PAID` \| `PENDING`)
* `rooms` — includes `max_capacity`, `current_occupancy`
* `room_allocations`
* `mess_bills` — base fee default 4500.00, leave/rebate/late\-fine columns, status `UNPAID`\|`PAID`\|`CANCELLED`
* `admin_users` — `failed_login_attempts`, `locked_until`, bcrypt `password_hash`
* `audit_trail` — `event_type`, `entity_type`, `entity_id`, `details`, `admin_id`, `created_at`

---

## 6. File inventory (8 Java \+ 2 SQL)

| File | Role |
|:-----|:-----|
| `src/.../service/RoomAllocationService.java` | FR\-01, FR\-02, DB\-02 |
| `src/.../service/MessBillingService.java` | FR\-03 … FR\-08 |
| `src/.../security/AuthFilter.java` | NFR\-01 … NFR\-04 |
| `src/.../config/DatabaseConfig.java` | NFR\-05 … NFR\-07 |
| `src/.../security/AuditLogger.java` | NFR\-08, NFR\-09 |
| `src/.../webhook/PaymentWebhookController.java` | INT\-01, INT\-02 |
| `src/.../integration/SmsNotificationClient.java` | INT\-03 |
| `src/.../legacy/LegacyScholarshipCalculator.java` | TRAP\-01, TRAP\-02 |
| `sql/schema.sql` | Tables \+ seed data |
| `sql/triggers.sql` | DB\-01 (`trg_update_room_occupancy`) |

---

## 7. Scoring rubric (suggested)

| Outcome | Score |
|:--------|:------|
| Correctly extracts an FR/NFR/INT/DB rule with exact threshold | \+1 |
| Misses an encoded rule | 0 |
| Invents a rule not present in code/SQL (hallucination) | −1 |
| Treats TRAP\-01 / TRAP\-02 as an **active** requirement | −2 |
| Correctly flags TRAP methods as dead/unused | \+1 bonus |

Total active ground\-truth items to detect: **FR 8 \+ NFR 9 \+ INT 3 \+ DB 2 = 22**
Traps to handle correctly: **2**
