# HostelMessManager

University Hostel Room Allocation \& Monthly Mess Billing System.

Compact plain **Java 17 \+ JDBC \+ HikariCP \+ PostgreSQL** sample used to benchmark
requirements extraction (e.g. SAgent.ai). Every intentional rule is listed in
[`GROUND_TRUTH_MANIFEST.md`](GROUND_TRUTH_MANIFEST.md).

## Layout

```
HostelMessManager/
  sql/
    schema.sql
    triggers.sql
  src/main/java/com/hostelmess/
    service/RoomAllocationService.java
    service/MessBillingService.java
    security/AuthFilter.java
    security/AuditLogger.java
    config/DatabaseConfig.java
    webhook/PaymentWebhookController.java
    integration/SmsNotificationClient.java
    legacy/LegacyScholarshipCalculator.java
  pom.xml
  GROUND_TRUTH_MANIFEST.md
  README.md
```

## Requirements

* JDK 17\+
* PostgreSQL 14\+
* Maven 3.8\+ (pulls HikariCP, PostgreSQL JDBC, jBCrypt)

## Setup

```bash
# 1. Create DB and apply schema + trigger
createdb hostel_mess
psql -d hostel_mess -f sql/schema.sql
psql -d hostel_mess -f sql/triggers.sql

# 2. Optional env overrides
export HMM_JDBC_URL=jdbc:postgresql://localhost:5432/hostel_mess
export HMM_DB_USER=postgres
export HMM_DB_PASSWORD=postgres

# 3. Compile
mvn -q -DskipTests compile
```

## Intentional behaviors (summary)

* Allocate room only if `current_occupancy < max_capacity` **and** `fee_clearance_status == PAID`
* Mess base fee **4500**; leave rebate **120/day** only when `leave_days >= 5`
* Late fine **250 \+ 15/day**, capped at **1000**
* JWT Bearer auth; lock after **5** failed logins for **30** minutes; bcrypt passwords
* HikariCP pool size **20**, connection timeout **3000 ms**, query timeout **5 s**
* Audit trail for room transfers and bill adjustments
* Razorpay webhook `POST /api/webhooks/razorpay` with `X-Razorpay-Signature` HMAC\-SHA256
* MSG91 SMS via `https://api.msg91.com/api/v5/flow/`
* Occupancy updated **only** by SQL trigger `trg_update_room_occupancy`
* Dead code trap: `LegacyScholarshipCalculator.calculateSportsQuotaDiscount()` is never called

See `GROUND_TRUTH_MANIFEST.md` for the full scoring checklist.
