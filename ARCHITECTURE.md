<div align="center">

<img src="./docs/animations/banner.svg" width="100%" alt="Tomato Live"/>

# System Architecture

**Asynchronous Dispatch · Transactional Consistency · Real-Time Tracking**

![Architecture](https://img.shields.io/badge/Architecture-Modular_Monolith-8B5CF6?style=for-the-badge)
![Concurrency](https://img.shields.io/badge/Concurrency-Database_Locking-2563EB?style=for-the-badge)
![Realtime](https://img.shields.io/badge/Realtime-SSE-16A34A?style=for-the-badge)
![Storage](https://img.shields.io/badge/Storage-PostgreSQL_and_Redis-DC2626?style=for-the-badge)

[Overview](#1-architecture-overview) ·
[Data Model](#3-data-model) ·
[Dispatch](#6-asynchronous-dispatch) ·
[Concurrency](#7-concurrency-and-consistency) ·
[Tracking](#10-realtime-tracking) ·
[Scaling](#16-scalability) ·
[Walkthrough](#20-technical-walkthrough)

</div>

---

## 1. Architecture Overview

Tomato Live is a backend-first food delivery application implemented as a
feature-oriented modular monolith using Java 21 and Spring Boot.

The architecture separates transactional business operations,
high-frequency rider location updates, asynchronous dispatch processing,
and realtime customer communication.

### Primary Design Goals

- Prevent duplicate order creation.
- Prevent multiple riders from owning the same order.
- Enforce rider capacity under concurrent assignment.
- Decouple delivery dispatch from HTTP request processing.
- Maintain durable order and payment state.
- Efficiently ingest frequent location updates.
- Provide realtime delivery information.
- Generate support responses grounded in actual application data.

### High-Level Design

```mermaid
flowchart TD

    subgraph CLIENT["Client Applications"]
        CUSTOMER[Customer]
        RESTAURANT[Restaurant]
        RIDER[Rider]
        ADMIN[Administrator]
    end

    subgraph FRONTEND["Presentation Layer"]
        REACT[React Application]
    end

    CUSTOMER --> REACT
    RESTAURANT --> REACT
    RIDER --> REACT
    ADMIN --> REACT

    REACT --> REST[REST API]

    subgraph BACKEND["Spring Boot Modular Monolith"]

        REST --> SECURITY[JWT and Role Authorization]

        SECURITY --> ORDER[Order Module]
        SECURITY --> PAYMENT[Payment Module]
        SECURITY --> LOCATION[Rider Location Module]
        SECURITY --> SUPPORT[AI Support Module]
        SECURITY --> TRACKING[Tracking Module]

        ORDER --> QUEUE[Dispatch Queue Service]

        QUEUE --> WORKER[Scheduled Dispatch Worker]

        WORKER --> ENGINE[Dispatch Engine]

        ENGINE --> OFFER[Rider Offer Lifecycle]

        SIMULATION[Autonomous Simulation] --> LOCATION

        SIMULATION --> ORDER

        SUPPORT --> TOOLS[Support Tool Registry]

    end

    ORDER --> POSTGRES[(PostgreSQL)]
    PAYMENT --> POSTGRES
    QUEUE --> POSTGRES
    ENGINE --> POSTGRES
    OFFER --> POSTGRES

    LOCATION --> REDIS[(Redis GEO and PubSub)]

    ENGINE --> REDIS

    TRACKING --> POSTGRES
    TRACKING --> REDIS

    TOOLS --> POSTGRES
    TOOLS --> REDIS

    TRACKING --> SSE[SSE Gateway]
    SSE --> REACT

    classDef client fill:#302348,stroke:#a78bfa,color:#ffffff
    classDef application fill:#172b42,stroke:#60a5fa,color:#ffffff
    classDef dispatch fill:#4a2334,stroke:#fb7185,color:#ffffff
    classDef storage fill:#163b30,stroke:#34d399,color:#ffffff

    class CUSTOMER,RESTAURANT,RIDER,ADMIN,REACT client
    class REST,SECURITY,ORDER,PAYMENT,LOCATION,SUPPORT,TRACKING,TOOLS,SSE application
    class QUEUE,WORKER,ENGINE,OFFER,SIMULATION dispatch
    class POSTGRES,REDIS storage
```

### Why a Modular Monolith?

The system is designed around independent feature modules without requiring
multiple backend deployments.

This architecture provides:

- Lower operational complexity.
- Straightforward local development.
- Shared transactional boundaries.
- Reduced inter-service network overhead.
- Simplified debugging and testing.
- Clear separation of business responsibilities.

A modular monolith is not equivalent to a distributed microservices system.

Individual modules may be extracted into independent services in the
future if workload and operational requirements justify the complexity.

---

## 2. Module Responsibilities

| Module | Responsibility |
|:---|:---|
| `auth` | Registration, login and authentication sessions |
| `security` | JWT configuration and request authorization |
| `user` | User identities and roles |
| `order` | Order creation, lifecycle and delivery confirmation |
| `dispatch` | Persistent jobs, rider selection and offers |
| `dispatch.optimization` | Optional route, batching and surge policies |
| `rider` | Rider profiles, capacity and location updates |
| `restaurant` | Restaurant information and pickup operations |
| `kitchen` | Preparation workflow |
| `payment` | Signed webhook processing |
| `wallet` | Coin balances, checkout and refunds |
| `tracking` | Tracking snapshots, ETA and SSE subscriptions |
| `realtime` | Redis-backed application event distribution |
| `simulation` | Autonomous demonstration riders |
| `support` | Grounded assistance and delay classification |
| `ai` | Optional external AI integration |
| `notification` | Operational and customer notifications |
| `rewards` | Daily and weekly rewards and challenges |
| `admin` | Administrative management |
| `operations` | Operational inspection and monitoring |
| `eval` | Automated evaluation actor provisioning |
| `common` | Shared helpers and error handling |

### Layered Responsibilities

```mermaid
flowchart TD

    A[HTTP Request] --> B[Controller]

    B --> C[Authentication and Validation]

    C --> D[Service Layer]

    D --> E[Domain Rules]

    E --> F[Repository or JDBC Layer]

    F --> G[(Database)]

    D --> H[Redis Integration]

    G --> I[Response DTO]

    I --> J[HTTP Response]
```

Controllers handle the API boundary.

Services coordinate business operations and transactions.

Domain objects enforce lifecycle and capacity rules.

Repositories and JDBC operations implement persistence and locking.

---

## 3. Data Model

PostgreSQL is the authoritative database for durable business state.

Redis stores current rider location information and short-lived
operational state.

### Core Entity Relationships

The following diagram is a simplified logical model rather than an
exhaustive representation of the physical database schema.

```mermaid
erDiagram

    USERS ||--o| CUSTOMER_PROFILES : owns
    USERS ||--o| RESTAURANT_PROFILES : owns
    USERS ||--o| RIDER_PROFILES : owns

    USERS ||--o{ ORDERS : places
    USERS ||--o{ ORDERS : fulfills

    ORDERS ||--o{ ORDER_ITEMS : contains

    ORDERS ||--o| DISPATCH_JOBS : schedules

    ORDERS ||--o{ RIDER_OFFERS : receives

    RIDER_PROFILES ||--o{ RIDER_OFFERS : offered

    ORDERS ||--o| PAYMENT_WEBHOOK_EVENTS : payment

    ORDERS ||--o{ ORDER_PICKUP_STOPS : requires

    ORDERS ||--o| DELIVERY_CONFIRMATIONS : confirms

    USERS ||--o| WALLETS : owns

    WALLETS ||--o{ WALLET_TRANSACTIONS : records

    RIDER_PROFILES ||--o| SIMULATED_RIDERS : simulates

    USERS {
        UUID id PK
        string email
        string role
        boolean enabled
    }

    ORDERS {
        UUID id PK
        UUID customer_id FK
        UUID restaurant_id FK
        UUID rider_id FK
        string status
        string payment_status
        decimal total
        string idempotency_key
        string request_hash
    }

    RIDER_PROFILES {
        UUID user_id PK
        int capacity
        int occupied_slots
        boolean available
    }

    DISPATCH_JOBS {
        UUID order_id PK
        datetime next_attempt_at
        int attempt_count
        datetime completed_at
        string last_error
    }

    RIDER_OFFERS {
        UUID id PK
        UUID order_id FK
        UUID rider_id FK
        string status
        datetime expires_at
        datetime responded_at
    }
```

### Important Business Tables

| Table | Purpose |
|:---|:---|
| `users` | Authenticated actor identity |
| `orders` | Order state and lifecycle timestamps |
| `order_items` | Purchased food items |
| `restaurant_profiles` | Restaurant configuration and coordinates |
| `rider_profiles` | Rider capacity and availability |
| `dispatch_jobs` | Durable asynchronous dispatch queue |
| `rider_offers` | Offer lifecycle and assignment history |
| `payment_webhook_events` | Payment event deduplication and audit |
| `order_pickup_stops` | Multi-restaurant pickup route |
| `delivery_confirmations` | Demo arrival and OTP state |
| `simulated_riders` | Autonomous rider state |
| `simulation_pickup_waits` | Simulation pickup waiting state |
| `wallets` | Customer coin balances |
| `wallet_transactions` | Wallet transaction history |

### Database Migrations

Flyway manages schema evolution.

Important migrations include:

| Migration | Purpose |
|:---|:---|
| `V1__create_users_table.sql` | Users |
| `V2__create_actor_profiles.sql` | Actor profiles and rider capacity |
| `V3__create_orders_table.sql` | Orders and idempotency constraints |
| `V4__create_payment_tables.sql` | Payment event persistence |
| `V5__create_dispatch_tables.sql` | Dispatch queue and offer constraints |
| `V11__create_dispatch_optimization_indexes.sql` | Dispatch query indexes |
| `V12__create_simulation_tables.sql` | Autonomous simulation state |
| `V203__create_delivery_confirmation.sql` | Demo delivery confirmation |
| `V310__create_multi_restaurant_pickups.sql` | Multi-restaurant pickup stops |
| `V312__create_simulation_pickup_waits.sql` | Pickup waits |

---

## 4. Authentication and Authorization

Tomato Live supports four roles:

- CUSTOMER
- RESTAURANT
- RIDER
- ADMIN

### Authentication Flow

```mermaid
sequenceDiagram

    participant User
    participant AuthAPI
    participant Security
    participant Database

    User->>AuthAPI: Login credentials

    AuthAPI->>Database: Retrieve user account

    Database-->>AuthAPI: User and password hash

    AuthAPI->>Security: Validate credentials

    Security-->>AuthAPI: Authentication result

    AuthAPI-->>User: Signed JWT

    User->>Security: Protected request with JWT

    Security->>Security: Validate signature and expiration

    Security-->>User: Authorized API response
```

### Security Mechanisms

| Mechanism | Implementation |
|:---|:---|
| Token signing | HS256 |
| Password protection | BCrypt |
| Access token validity | 3600 seconds |
| Session continuation | Refresh-session workflow |
| Credential configuration | Environment-based JWT secret |
| Actor permissions | Role checks |
| Resource permissions | Ownership validation |

Access tokens are not permanent. Session-renewal logic allows the client
to obtain new access tokens while the refresh session remains valid.

Role validation alone is insufficient. A customer must not access another
customer's orders, and a rider must not accept another rider's offer.

Administrative access does not bypass domain-level order transition rules.

---

## 5. Order Management

### Order Creation Idempotency

Primary implementation:

- `OrderController.java`
- `OrderService.java`
- `OrderRepository.java`
- `Order.java`

Order creation uses the `Idempotency-Key` HTTP header.

The key is scoped to the authenticated customer.

### Idempotency Workflow

```mermaid
flowchart TD

    A[Create Order Request] --> B[Validate Customer and Key]

    B --> C[Lock Customer Database Row]

    C --> D[Generate Request Fingerprint]

    D --> E{Existing Order for Customer and Key?}

    E -->|No| F[Create New Order]

    E -->|Yes| G{Fingerprint Matches?}

    G -->|Yes| H[Return Existing Order]

    G -->|No| I[Return HTTP 409 Conflict]

    F --> J[Commit Transaction]

    J --> K[Return Created Order]
```

### Actual Concurrency Mechanism

`OrderService.createOrder()` is transactional.

Before checking for a previous order, it locks the customer row using:

```sql
SELECT id
FROM users
WHERE id = ?
  AND role = 'CUSTOMER'
  AND enabled = TRUE
FOR UPDATE;
```

This serializes concurrent order-creation operations for the same
customer.

A request fingerprint is generated and compared with the stored
`request_hash`.

The database also enforces:

```sql
UNIQUE (customer_id, idempotency_key)
```

The database uniqueness constraint protects the invariant even if
application-level assumptions fail.

### Expected Behavior

| Scenario | Result |
|:---|:---|
| New key | New order created |
| Same customer, same key, same request | Existing order returned |
| Same customer, same key, different request | HTTP 409 |
| Different customer, same key | Independently scoped request |
| Invalid or missing key | Request rejected |

### Trade-Off

Customer-level locking simplifies correctness but serializes order creation
for one customer, even when different idempotency keys are used.

This is acceptable for the current workload but could be refined to
key-level coordination for higher per-customer concurrency.

---

### Order State Machine

```mermaid
stateDiagram-v2

    [*] --> PLACED

    PLACED --> ACCEPTED: Payment succeeded

    ACCEPTED --> READY: Preparation completed

    READY --> PICKED_UP: Assigned rider collects food

    PICKED_UP --> DELIVERED: Delivery completed

    PLACED --> CANCELLED: Authorized cancellation

    ACCEPTED --> CANCELLED: Authorized cancellation

    DELIVERED --> [*]

    CANCELLED --> [*]
```

### Legal Transitions

| Current State | Allowed Next States |
|:---|:---|
| PLACED | ACCEPTED, CANCELLED |
| ACCEPTED | READY, CANCELLED |
| READY | PICKED_UP |
| PICKED_UP | DELIVERED |
| DELIVERED | None |
| CANCELLED | None |

These transitions are enforced by `OrderStatus.canTransitionTo()`.

`Order.transitionTo()` adds further business validation.

For example:

- ACCEPTED requires successful payment.
- PICKED_UP requires an assigned rider.
- Terminal orders cannot transition again.
- Customers cannot cancel a READY or PICKED_UP order through the
  ordinary state machine.

Order assignment is represented by `rider_id` and `assigned_at`, not
by a separate main order status.

Order status mutations take place under an order row lock.

---

## 6. Asynchronous Dispatch

The dispatch engine is a central component of Tomato Live.

Dispatch is queue-driven and does not execute rider selection inside the
restaurant's HTTP status-update request.

### Main Classes

| Class | Responsibility |
|:---|:---|
| `DispatchQueueService` | Persistent queue insertion and due-job retrieval |
| `DispatchJobRepository` | Database queue operations |
| `DispatchWorker` | Scheduled parallel job execution |
| `DispatchEngine` | Rider candidate selection and offer creation |
| `RiderOfferService` | Offer acceptance and rejection |
| `RiderOfferRepository` | Offer persistence and locking |
| `DeliveryPoolPolicy` | Separation of actor pools |
| `RiderProfileRepository` | Capacity-aware rider locking |

### Transactional Queue Insertion

When an order becomes READY:

1. The order is updated in the current business transaction.
2. `DispatchQueueService.enqueue()` is called.
3. A dispatch job is inserted if it does not already exist.
4. The order transition and queue insertion commit together.

The queue insertion uses:

```sql
INSERT INTO dispatch_jobs (
    order_id,
    created_at,
    next_attempt_at,
    attempt_count
)
VALUES (
    :orderId,
    :now,
    :now,
    0
)
ON CONFLICT (order_id) DO NOTHING;
```

`enqueue()` uses transaction propagation `MANDATORY`.

This requires an existing transaction and prevents the enqueue operation
from silently creating an unrelated transaction.

The persistent queue reduces the risk of committing a READY order
without committing its dispatch job.

### Worker Configuration

| Configuration | Value |
|:---|---:|
| Worker threads | 4 |
| Maximum batch size | 64 |
| Default polling interval | 500 ms |
| Normal retry interval | 2 seconds |
| Processing-failure retry | 5 seconds |
| Offer expiration | 30 seconds |
| Previous rider reoffer cooldown | 30 seconds |

The worker uses a fixed-size executor and `CompletableFuture`.

A new batch is not fetched until the current submitted batch completes.

This bounds per-poll work accumulation and prevents unlimited
submission of additional batches.

### Dispatch Sequence

```mermaid
sequenceDiagram

    autonumber

    participant Restaurant
    participant API
    participant Database
    participant Worker
    participant Redis
    participant Rider

    Restaurant->>API: Mark order READY

    API->>Database: Begin transaction

    API->>Database: Update order state

    API->>Database: Insert dispatch job

    API->>Database: Commit

    API-->>Restaurant: Return response

    Worker->>Database: Retrieve due jobs

    Worker->>Database: Lock order

    Worker->>Database: Validate job and order state

    Worker->>Redis: Search nearest online riders

    Redis-->>Worker: Distance-ordered candidates

    Worker->>Database: Lock available rider with SKIP LOCKED

    Worker->>Database: Reserve capacity

    Worker->>Database: Create pending offer

    Worker->>Database: Schedule offer expiration check

    Rider->>API: Poll offers

    API-->>Rider: Available pending offer

    Rider->>API: Accept offer

    API->>Database: Lock order, offer and rider

    API->>Database: Validate state and deadline

    API->>Database: Accept and assign atomically

    API-->>Rider: Assigned order
```

### Rider Selection

Candidate discovery uses:

1. Pickup coordinates.
2. Configured search radius.
3. Redis geospatial queries.
4. Last-seen freshness filtering.
5. Delivery pool eligibility.
6. Previous offer history.
7. Rider availability.
8. Rider capacity.

Candidates are initially ordered by geographic distance.

Previously untried riders are prioritized while retaining nearest-first
order within the relevant candidate groups.

A locked, offline, full, or otherwise ineligible rider may be skipped.

Therefore, the policy selects the nearest eligible candidate according
to the current checks and offer history, rather than guaranteeing the
geographically nearest rider under every possible concurrent condition.

---

## 7. Concurrency and Consistency

### Central Business Invariants

The system must preserve:

```text
At most one accepted assignment per order.

0 <= occupied_slots <= capacity

Accepted offers must be accepted before expires_at.

Orders cannot be accepted before successful payment.

Terminal delivery operations must not release capacity twice.
```

Concurrency protection is implemented using PostgreSQL transactions
and row locks rather than relying solely on Java synchronization.

### Layer 1 — Order Row Lock

`OrderRepository.findByIdForUpdate()` uses:

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
```

Dispatch processing obtains this lock before determining whether
the order remains eligible.

A competing transaction processing the same order must wait for
the current order transaction to finish.

The next transaction then rechecks the persisted order and job state.

### Layer 2 — Offer Row Lock

Existing pending offers are retrieved with pessimistic write locking.

Offer acceptance and rejection also lock the relevant offer row.

The dispatch and offer-processing paths follow the same main
lock acquisition order:

```text
Order -> Offer -> Rider
```

Consistent lock ordering helps reduce deadlock risk.

It is not a claim that all database deadlocks are impossible.

### Layer 3 — Rider Capacity Lock

The dispatch candidate query uses:

```sql
SELECT r.*
FROM rider_profiles r
WHERE r.user_id = :riderId
  AND r.available = TRUE
  AND r.occupied_slots < r.capacity
  AND EXISTS (
      SELECT 1
      FROM users u
      WHERE u.id = r.user_id
        AND u.enabled = TRUE
        AND u.role = 'RIDER'
  )
FOR UPDATE OF r SKIP LOCKED;
```

The query performs availability and capacity filtering while obtaining
the rider row lock.

`SKIP LOCKED` allows the dispatch worker to skip a rider currently
locked by another transaction instead of waiting unnecessarily.

The worker checks availability and online state again before reserving
capacity.

### Layer 4 — Database Constraints

The application does not depend exclusively on service-layer validation.

Rider capacity is constrained at database level:

```sql
CHECK (
    occupied_slots >= 0
    AND occupied_slots <= capacity
)
```

The offer table includes a partial unique index:

```sql
CREATE UNIQUE INDEX uq_order_active_offer
ON rider_offers(order_id)
WHERE status IN ('PENDING', 'ACCEPTED');
```

This prevents multiple pending or accepted offers from existing for
the same order.

The offer table also enforces the accepted-offer deadline:

```sql
CHECK (
    status <> 'ACCEPTED'
    OR responded_at < expires_at
)
```

These constraints provide additional protection against inconsistent
writes.

### Concurrent Dispatch Example

```mermaid
sequenceDiagram

    participant WorkerA
    participant Database
    participant WorkerB

    WorkerA->>Database: Lock rider with capacity = 1

    Database-->>WorkerA: Rider row lock acquired

    WorkerB->>Database: Attempt same rider with SKIP LOCKED

    Database-->>WorkerB: Locked candidate skipped

    WorkerA->>Database: Reserve slot and create offer

    WorkerA->>Database: Commit

    WorkerB->>Database: Select another candidate or retry
```

### Capacity Reservation

Capacity is reserved when a pending offer is created.

It is not reserved again when the rider accepts that offer.

This protects capacity against simultaneous offers as well as
simultaneous accepted assignments.

| Event | Capacity Effect |
|:---|:---|
| Create pending offer | Reserve one slot |
| Accept pending offer | No additional reservation |
| Reject pending offer | Release reserved slot |
| Expire pending offer | Release reserved slot |
| Complete assigned delivery | Release occupied slot |
| Duplicate successful acceptance | No additional reservation |

A multi-restaurant customer order reserves one delivery slot, because
its pickup stops belong to the same order.

The demo and multi-stop policy applies additional restrictions to
concurrent deliveries.

---

## 8. Offer Lifecycle and Expiration

### Offer States

```mermaid
stateDiagram-v2

    [*] --> PENDING

    PENDING --> ACCEPTED: Valid acceptance before deadline

    PENDING --> REJECTED: Rider rejection

    PENDING --> EXPIRED: Deadline passed

    ACCEPTED --> [*]

    REJECTED --> [*]

    EXPIRED --> [*]
```

### Offer Acceptance Transaction

`RiderOfferService.acceptOffer()`:

1. Validates the authenticated rider.
2. Identifies the order belonging to the offer.
3. Locks the order.
4. Locks the offer.
5. Handles repeated successful acceptance idempotently.
6. Verifies that the offer is PENDING.
7. Rejects expired offers.
8. Verifies that the order remains READY and unassigned.
9. Locks the rider profile.
10. Validates current availability and reserved capacity.
11. Checks the dispatch job.
12. Checks offer expiration again after obtaining relevant locks.
13. Marks the offer ACCEPTED.
14. Assigns the rider.
15. Completes the dispatch job.
16. Commits the transaction.

The offer, order assignment, and job completion are coordinated
within one transaction.

### Why Check the Deadline Twice?

A request may arrive before the deadline but wait for database locks.

By the time those locks become available, the offer may have expired.

A second deadline check prevents acceptance based only on the
initial request-arrival time.

### Late Acceptance Scenario

```mermaid
sequenceDiagram

    participant RiderA
    participant Worker
    participant Database
    participant RiderB

    Worker->>Database: Create offer for Rider A

    Note over RiderA,Database: Offer expires after 30 seconds

    Worker->>Database: Lock order and expired offer

    Worker->>Database: Mark offer EXPIRED

    Worker->>Database: Release reserved capacity

    Worker->>Database: Create another eligible offer

    RiderA->>Database: Acceptance attempted through API

    Database-->>RiderA: Rejected by offer service

    RiderB->>Database: Valid acceptance through API

    Database-->>RiderB: Assignment succeeds
```

The rider cannot override an expired offer or another completed
assignment.

### Retry Behavior

When no nearby online rider exists, the job is rescheduled.

Representative error reasons include:

```text
NO_NEARBY_ONLINE_RIDER
NO_ELIGIBLE_RIDER
ORDER_ACTOR_UNAVAILABLE
RIDER_REJECTED
DISPATCH_PROCESSING_FAILURE
```

The job retains attempt counts and next-attempt timestamps for
operational visibility.

A processing failure can be rescheduled in a separate transaction
using propagation `REQUIRES_NEW`.

---

## 9. Rider Location Architecture

### Redis Key Structure

| Key | Purpose |
|:---|:---|
| `tomato:riders:geo` | Current rider geospatial positions |
| `tomato:riders:last_seen` | Last-seen timestamps |
| `tomato:riders:location_events` | Location update PubSub channel |

The GEO index stores the latest coordinate for each rider rather than
a continuously growing history of every location update.

The last-seen sorted set stores timestamps used for online eligibility.

### Atomic Location Write

Primary implementation:

```text
RiderLocationService.java
```

Location updates use a Redis Lua script.

The script:

1. Retrieves the Redis server time.
2. Updates coordinates using GEOADD.
3. Updates the last-seen timestamp using ZADD.
4. Publishes a location event.
5. Returns the timestamp.

```mermaid
flowchart LR

    A[Rider Heartbeat] --> B[Location API]

    B --> C[Coordinate and Rider Validation]

    C --> D[Redis Lua Script]

    D --> E[GEOADD]

    D --> F[ZADD Last Seen]

    D --> G[PUBLISH Location Event]

    G --> H[Tracking Subscriber]
```

The Redis commands execute within one script on the configured
Redis instance.

Using server time reduces inconsistencies caused by different rider
device clocks.

### Nearest Rider Search

Redis GEOSEARCH is used to query riders around the restaurant:

```text
GEOSEARCH tomato:riders:geo
FROMLONLAT <longitude> <latitude>
BYRADIUS 5 km
ASC
```

The actual Lua query also checks rider freshness through the
last-seen sorted set.

Candidates with stale timestamps are excluded.

### Offline Detection

```text
Online if:

current_redis_time - last_seen < 60 seconds
```

A rider that has been silent for 60 seconds is no longer eligible for
new assignments.

The underlying GEO entry may remain stored; eligibility is determined
by freshness filtering.

A new valid heartbeat can restore online eligibility.

Offline detection does not automatically imply reassignment of every
already accepted delivery.

### Coordinate Validation

Redis GEO-compatible coordinate limits are enforced:

```text
Latitude:  -85.05112878 to 85.05112878
Longitude: -180 to 180
```

### Why Redis Instead of PostgreSQL for Location Writes?

Rider locations are frequently changing operational data.

Redis provides:

- Efficient current-position updates.
- Geospatial radius search.
- Distance-ordered candidate retrieval.
- Sorted-set timestamp filtering.
- Built-in PubSub.
- Atomic multi-command Lua execution.

The location API still checks rider existence through its repository.
The high-frequency coordinate write itself is performed in Redis
rather than persisted as a new PostgreSQL location-history row.

---

## 10. Realtime Tracking

Tomato Live uses Server-Sent Events for customer delivery tracking.

### Main Components

- `TrackingController`
- `TrackingService`
- `TrackingBroadcastService`
- `TrackingEmitterRegistry`
- `EtaService`
- `PickupRouteMetrics`
- `PickupTimelineService`

### Tracking Architecture

```mermaid
sequenceDiagram

    participant Customer
    participant Gateway as SSE Gateway
    participant Service as Tracking Service
    participant Database
    participant Redis
    participant Rider

    Customer->>Gateway: Subscribe with JWT

    Gateway->>Service: Authorize and retrieve snapshot

    Service->>Database: Read order state

    Service->>Redis: Read rider coordinates

    Service-->>Gateway: Tracking snapshot

    Gateway-->>Customer: Initial tracking event

    Rider->>Redis: Updated position through location API

    Redis-->>Gateway: Location event

    Gateway->>Service: Refresh tracking information

    Service-->>Gateway: Updated snapshot and ETA

    Gateway-->>Customer: Tracking event
```

### Subscription Lifecycle

`TrackingBroadcastService` creates Spring MVC `SseEmitter` connections.

| Setting | Value |
|:---|---:|
| SSE timeout | 30 minutes |
| Periodic refresh | 2 seconds |
| Event name | tracking |
| Suggested reconnect interval | 3 seconds |

A new subscription:

1. Verifies order access.
2. Retrieves an initial tracking snapshot.
3. Registers an emitter.
4. Sends the initial event.
5. Refreshes on relevant location events.
6. Refreshes periodically.
7. Closes on terminal order state, timeout, errors, or token expiration.

The registry uses concurrent in-memory structures for local
subscription management.

### Tracking Contract

```http
GET /api/orders/{id}/track
Authorization: Bearer <CUSTOMER_TOKEN>
Accept: text/event-stream
```

An additional snapshot endpoint is available:

```http
GET /api/orders/{id}/tracking
```

The periodic refresh helps recover current state when a PubSub event
is missed.

### Redis PubSub Semantics

Redis PubSub is used as a low-latency event distribution mechanism.

It is not a durable event log.

Missed events are not guaranteed to be replayable.

Important business state remains in PostgreSQL, and current tracking
state can be retrieved through fresh snapshots.

---

## 11. ETA Estimation

ETA computation uses order lifecycle, current coordinates, preparation
information, pickup routes, and available simulation state.

### Normal Delivery Estimation

The baseline ETA implementation uses geographical distance and an
approximate road-distance factor.

Source constants include:

| Setting | Value |
|:---|---:|
| Average baseline speed | 20 km/h |
| Road distance multiplier | 1.25 |
| Default preparation duration | 600 seconds |
| Dispatch buffer | 180 seconds |
| Pickup buffer | 120 seconds |

A simplified representation is:

```text
Estimated road distance =
    Geographical distance × 1.25

Travel seconds =
    Estimated road distance / 20 × 3600
```

Preparation and dispatch-related time depend on the current lifecycle stage.

The complete implementation includes separate simulation and multi-stop
route logic.

### Multi-Stop Tracking

Remaining travel is estimated across uncompleted route legs.

```mermaid
flowchart LR

    A[Current Rider Location]

    A --> B[Pending Restaurant Stop]

    B --> C[Remaining Pickup Stops]

    C --> D[Customer Destination]
```

Pickup processing may introduce waiting time at restaurant stops.

After delivery arrival, customer tracking must no longer represent
subsequent rider travel as part of the delivered customer order.

### Limitations

The ETA algorithm is heuristic.

It does not provide comprehensive traffic prediction or full
road-network pathfinding.

Real-world navigation and traffic-aware estimation would require an
additional routing integration.

---

## 12. Payment Architecture

### Signed Webhook Verification

Primary classes:

- `PaymentController`
- `WebhookSignatureVerifier`
- `PaymentService`
- `PaymentWebhookRepository`

Webhook signature:

```text
HMAC-SHA256(secret, timestamp + "." + raw_body)
```

The verifier uses the original request body rather than reserialized JSON.

The timestamp tolerance is 300 seconds.

The generated and received digest values are compared using
`MessageDigest.isEqual()`.

### Payment Sequence

```mermaid
sequenceDiagram

    participant Provider
    participant API
    participant Verifier
    participant Service
    participant Database

    Provider->>API: Signed webhook

    API->>Verifier: Raw body and signature

    Verifier->>Verifier: Validate timestamp and HMAC

    alt Invalid signature
        Verifier-->>Provider: Reject request

    else Valid signature

        API->>Service: Verified payment event

        Service->>Database: Lock order

        Service->>Database: Validate payment and actor eligibility

        Service->>Database: Insert unique event

        Service->>Database: Mark payment SUCCEEDED

        Service->>Database: Commit

        Service-->>Provider: Processed response

    end
```

### Idempotency and Replay Protection

Processing uses a transaction and an order row lock.

The event ID is checked against persisted webhook events.

The repository inserts the payment event using conflict-safe
database insertion.

Additional safeguards include:

- Unique payment event identity.
- Unique successful payment record per order.
- Exact amount matching.
- Valid payment and order state.
- Stored payload fingerprint.

Repeated processed webhook event IDs are rejected with a conflict
response rather than performing the payment effect again.

The payment state changes to SUCCEEDED, while the order remains PLACED
until restaurant acceptance.

### Evaluation Provider Isolation

The signed mock webhook is enabled by an evaluation feature flag.

Because the required contest test secret is public, the implementation
also limits mock payment processing to provisioned evaluation orders.

Normal customer wallet checkout follows a separate payment workflow.

---

## 13. Multi-Restaurant Fulfillment

Multi-restaurant checkout allows one supported customer order to include
items prepared by more than one restaurant.

### Main Responsibilities

- Resolve restaurant item availability.
- Create restaurant-specific pickup stops.
- Track preparation state.
- Determine pickup order.
- Coordinate rider collection.
- Complete the final customer delivery.

### Pickup Route

```mermaid
flowchart TD

    A[Customer Cart] --> B[Checkout and Payment]

    B --> C[Create One Customer Order]

    C --> D[Restaurant Pickup Stops]

    D --> E[Restaurant 1 Preparation]

    D --> F[Restaurant 2 Preparation]

    D --> G[Restaurant 3 Preparation]

    E --> H[Required Stops Ready]

    F --> H

    G --> H

    H --> I[Dispatch Order]

    I --> J[Collect Food from Pickup Stops]

    J --> K[Deliver to Customer]
```

The primary pickup coordinates refer to the initial restaurant in the
route.

Pickup stops belong to the same order and do not independently consume
additional rider slots.

### Delivery Pool Separation

`DeliveryPoolPolicy` distinguishes:

```text
NORMAL
DEMO
EVALUATION
```

Each order is matched with eligible riders from the appropriate pool.

This helps prevent autonomous demo actors from interfering with
evaluation orders.

The demo simulator and multi-stop route policy restrict assignments
more tightly than ordinary single-stop capacity-based dispatch.

### Batching Distinction

A multi-restaurant order is not the same as batching multiple customer
orders.

Multi-restaurant fulfillment means several pickup locations for one
customer order.

Batching means one rider handles more than one customer order.

Optional batching policy introduces route compatibility checks beyond
the existing capacity-based behavior.

---

## 14. Autonomous Delivery and OTP Confirmation

The autonomous simulation demonstrates delivery operations without
requiring physically moving riders.

### Simulation Workflow

```mermaid
stateDiagram-v2

    [*] --> IDLE

    IDLE --> Assigned

    Assigned --> MovingToPickup

    MovingToPickup --> PickupWaiting

    PickupWaiting --> MovingToPickup: More stops

    PickupWaiting --> MovingToCustomer: Final pickup completed

    MovingToCustomer --> AwaitingConfirmation: Destination reached

    AwaitingConfirmation --> IDLE: Delivery verified
```

The diagram represents the logical demonstration workflow, not the
literal list of all persisted simulation-state enum values.

### Simulation Responsibilities

- Publish rider heartbeats.
- Accept eligible simulated offers.
- Advance simulated coordinates.
- Handle restaurant pickup waiting.
- Follow remaining pickup stops.
- Detect arrival at the customer destination.
- Wait for customer confirmation where required.

### OTP Confirmation

Primary implementation:

```text
DeliveryConfirmationService.java
DeliveryConfirmationController.java
```

At arrival:

1. Validate the assigned rider and order state.
2. Generate a six-digit demo OTP using SecureRandom.
3. Record the arrival and confirmation data.
4. Preserve the existing confirmation on repeated arrival events.

At verification:

1. Validate customer ownership.
2. Lock the order.
3. Verify that arrival has occurred.
4. Validate the submitted OTP.
5. Atomically update the verification timestamp.
6. Complete delivery through the order service.
7. Release rider capacity through the delivery lifecycle.

Repeated successful confirmation does not release capacity again.

### Evaluation Compatibility

Demo OTP confirmation is not imposed on ordinary contest evaluation
deliveries.

Evaluation riders can complete their orders using the required
order-status API.

### Security Boundary

This is a demonstration confirmation workflow, not a production OTP
service.

The demo code is accessible to the authorized customer within the
application and is stored in the confirmation record.

Production-grade OTP delivery would require separate secure code
distribution, protected secret storage, expiration and attempt controls.

---

## 15. AI Support Architecture

### Main Components

- `AiSupportController`
- `AiSupportService`
- `SupportToolRegistry`
- `OrderSupportTools`
- `DelayClassificationService`
- `SmartSupportService`
- Optional external AI integration

### Grounded Tool Definitions

| Tool | Responsibility |
|:---|:---|
| `get_order_status` | Retrieve actual persisted order information |
| `get_delivery_eta` | Retrieve current tracking and ETA information |
| `classify_order_delay` | Determine delay reason using application state |

### Support Workflow

```mermaid
flowchart TD

    A[Authenticated Customer Question]

    A --> B[Support Controller]

    B --> C[Support Service]

    C --> D[Intent and Tool Selection]

    D --> E[Support Tool Registry]

    E --> F[Order Status Tool]

    E --> G[Delivery ETA Tool]

    E --> H[Delay Classification Tool]

    F --> I[Grounded Result]

    G --> I

    H --> I

    I --> J[Customer Response]
```

The AI layer does not become the source of truth for delivery status.

The order database and tracking services remain authoritative.

Core support logic can use deterministic tool selection and response
generation when external AI functionality is unavailable.

### Delay Classification Examples

```text
AWAITING_PAYMENT
RESTAURANT_ACCEPTANCE_PENDING
RESTAURANT_ACCEPTANCE_DELAY
PREPARATION_IN_PROGRESS
PREPARATION_OVERDUE
DISPATCH_IN_PROGRESS
RIDER_ASSIGNMENT_DELAY
RIDER_LOCATION_UNAVAILABLE
RIDER_OFFLINE
AWAITING_PICKUP
PICKUP_DELAY
OUT_FOR_DELIVERY
DELIVERY_TAKING_LONGER
DELIVERED
CANCELLED
INSUFFICIENT_DATA
```

Operational delay classification is exposed through an
authorized operations endpoint.

### Conversational Memory

Application-level conversation history and support memory provide
context for continued conversations.

This should not be confused with training or fine-tuning the
underlying provider model.

External AI responses remain dependent on provider availability and
configuration.

---

## 16. Scalability

The contest scenario specifies approximately 50,000 orders per day.

This represents an average order arrival rate of:

```text
50,000 / 86,400 = approximately 0.58 orders per second
```

However, peak demand is more important than the daily average.

The evaluation workload of 300 orders in two minutes corresponds
to an average arrival rate of:

```text
300 / 120 = 2.5 orders per second
```

The verified local stress test completed 300 synthetic orders
in 17.44 seconds.

```text
300 / 17.44 = approximately 17.2 completed orders per second
```

This is a measured synthetic completion rate, not a proven
production arrival-rate capacity.

### Location Write Scaling

For a fleet sending location updates every five seconds:

| Active Riders | Location Updates per Second |
|---:|---:|
| 100 | 20 |
| 1,000 | 200 |
| 5,000 | 1,000 |
| 10,000 | 2,000 |

The calculation is:

```text
Location updates per second = Active riders / 5
```

These values are theoretical incoming request rates. They have not
all been benchmarked.

Redis GEO maintains the latest position for each rider rather than
persisting every position in the main order database.

### Database Optimization

Important indexes support:

- Customer order history.
- Restaurant status queries.
- Rider active-order queries.
- READY order lookup.
- Due dispatch jobs.
- Pending rider offers.
- Expiring rider offers.
- Offer history.

Database indexing reduces unnecessary table scans for common
operational requests.

### Potential Horizontal Scaling

```mermaid
flowchart TD

    A[Clients] --> LB[Load Balancer]

    LB --> B[Backend Instance 1]

    LB --> C[Backend Instance 2]

    LB --> D[Backend Instance N]

    B --> PG[(Shared PostgreSQL)]

    C --> PG

    D --> PG

    B --> R[(Shared Redis)]

    C --> R

    D --> R
```

The shared transaction and locking model provides a basis for
coordinating competing dispatch operations across application instances.

However, multi-instance deployment is a future scaling target,
not a verified production configuration.

Important considerations include:

- Scheduled worker coordination.
- Autonomous simulator ownership.
- SSE connection management.
- Redis PubSub fanout.
- Database connection pool sizing.
- Queue contention.
- Retry storms.
- Location query cost.
- Per-instance memory and executor limits.

The current worker retrieves due job IDs before obtaining order locks.

Under multiple backend instances, workers may discover overlapping jobs.
Order locking and state revalidation protect assignment correctness,
but duplicate discovery increases contention.

A dedicated job-claiming strategy could improve distributed worker
efficiency.

---

## 17. Failure Handling and Recovery

| Failure Scenario | Current Handling |
|:---|:---|
| Duplicate order request | Customer-scoped idempotency |
| Concurrent order dispatch | Order row lock and state validation |
| Rider capacity exhausted | Candidate excluded or skipped |
| Duplicate offer acceptance | Existing assignment returned when applicable |
| Expired offer | Expiration and capacity release |
| Late acceptance | Deadline validation and rejection |
| No online rider | Reschedule dispatch job |
| Dispatch processing exception | Separate retry transaction |
| Rider heartbeat becomes stale | Exclude from new assignments |
| Duplicate payment event | Reject repeated processed event |
| Invalid payment signature | Reject webhook |
| Incorrect payment amount | Reject payment |
| Invalid state transition | Reject transition |
| SSE stream failure | Close and allow fresh subscription |
| Missing realtime event | Periodic tracking snapshot refresh |
| Duplicate OTP completion | Idempotent verification completion |
| External AI unavailable | Deterministic core support fallback |

### Persistent Queue Recovery

Because dispatch jobs are stored in PostgreSQL, they survive normal
application restarts as long as database state is preserved.

Due unfinished jobs can be discovered after the worker resumes.

If an offer expires while the application is unavailable, the
worker can process its expiration after recovery.

There is no guarantee of an exact 30-second reassignment while the
entire backend or database is unavailable.

### Redis Recovery

If Redis loses location data, fresh rider heartbeats rebuild
current location and last-seen information.

Existing transactional assignments remain in PostgreSQL.

Redis availability remains important for dispatch eligibility and
tracking freshness.

---

## 18. Testing Strategy

The project includes multiple testing layers.

```mermaid
flowchart TD

    A[Unit Tests] --> B[Business Rule Validation]

    C[Integration Tests] --> D[PostgreSQL and Redis Behavior]

    E[API Contract Tests] --> F[Evaluation Compatibility]

    G[Resilience Tests] --> H[Concurrency and Expiration]

    I[Stress Tests] --> J[Parallel Delivery Workload]

    J --> K[Database Consistency Audit]
```

### Dispatch Resilience Coverage

- Concurrent acceptance of the same offer.
- Capacity exhaustion.
- Expired offers.
- Late acceptance.
- Offline rider eligibility.
- Rider heartbeat restoration.
- Rider reassignment.

### Verified Local Results

| Measurement | Result |
|:---|---:|
| Backend tests passed across runs | 613 |
| Frontend tests passed | 70 |
| Multi-restaurant regression tests passed | 14 |
| Total automated tests passed | 683 |
| Provisioned stress riders | 100 |
| Stress orders | 300 |
| Delivered orders | 300 |
| Duplicate assignments observed | 0 |
| Capacity violations observed | 0 |
| Uncompleted orders | 0 |
| Stress duration | 17.44 seconds |
| Average assignment latency | 5.72 seconds |
| P95 assignment latency | 9.00 seconds |
| Maximum assignment latency | 9.33 seconds |

The application context test was run separately when its conditional
test flag was enabled.

### Post-Stress Database Audit

The audit verifies durable business invariants after concurrent
test execution.

Checks include:

- Unique order IDs.
- Successful payment records.
- Matching accepted rider offers.
- No duplicate assignments.
- No acceptance after offer expiration.
- No unfinished dispatch jobs.
- No remaining occupied rider slots.
- No final capacity violations.
- No orders accepted before payment.
- No invalid order lifecycle timestamps.
- No assignment outside the stress rider pool.

These checks passed for the verified local stress workload.

---

### Cumulative Volume and Transactional Integrity Validation

The system was validated against 50,000 simulated orders
across 50 sequential batches of 1,000 orders.

Each batch exercised order creation, payment verification,
restaurant acceptance, asynchronous dispatch, rider offer
acceptance, pickup, delivery, and database integrity checks.

An independent cumulative PostgreSQL audit confirmed:

- 50,000 unique orders and successful payments.
- 50,000 delivered orders and completed dispatch jobs.
- 50,000 accepted rider offers.
- Zero duplicate accepted assignments.
- Zero overlapping historical rider assignments.
- Zero pending rider offers or unfinished dispatch jobs.
- Zero remaining occupied rider slots.
- Zero invalid lifecycle timestamps.
- Zero orders accepted before payment.
- All 15 cumulative audit checks passed.

A separate 1,000-order stress benchmark achieved 21.23
simulated deliveries per second, with P95 READY-to-assignment
latency of 27.534 seconds.

The tests provide evidence of cumulative workload handling
and concurrency correctness under local test conditions.

Production readiness at 50,000 orders per day would require
additional sustained load testing, peak-demand modeling,
resource monitoring, and infrastructure capacity validation.

## 19. Deployment Design

### Runtime Components

```mermaid
flowchart TD

    U[Customer and Evaluation Clients]

    U --> FE[Frontend Hosting or Static Assets]

    U --> API[HTTPS Backend]

    FE --> API

    API --> APP[Spring Boot Application]

    APP --> PG[(Persistent PostgreSQL)]

    APP --> REDIS[(Redis)]

    APP --> AI[Optional Gemini Provider]

    APP --> HEALTH[Health Endpoint]

    APP --> DOCS[OpenAPI Documentation]
```

The diagram describes the intended deployment architecture.

The final hosting configuration and live URLs are documented after
deployment verification.

### Operational Requirements

- Persistent PostgreSQL storage.
- Reachable Redis instance.
- Configured JWT signing secret.
- Configured payment webhook secret.
- Correct frontend API base URL.
- Compatible CORS and session configuration.
- HTTPS connectivity.
- SSE-compatible proxy behavior.
- Correct demo and simulation feature flags.
- Public evaluation endpoints enabled only where required.

### Monitoring

Useful operational indicators include:

- Application health.
- Database connectivity.
- Redis connectivity.
- Pending dispatch jobs.
- Dispatch processing failures.
- Rider freshness.
- Rider availability.
- Offer expiration counts.
- Assignment latency.
- Active tracking subscriptions.

Health endpoint:

```text
/actuator/health
```

OpenAPI documentation:

```text
/docs
```

### Evaluation Deployment Configuration

```text
EVAL_ENABLED=true

PAYMENT_WEBHOOK_SECRET=whsec_aiopen_r2_test
```

Other production credentials must be securely configured.

The public contest secret is only suitable for the intentionally
isolated mock evaluation provider.

---

## 20. Technical Walkthrough

The following questions summarize the most important engineering
decisions likely to arise during a backend project review.

<details>

<summary><strong>1. How do you prevent two riders from being assigned to the same order?</strong></summary>

<br/>

The dispatch engine and offer acceptance service lock the order row
using pessimistic write locking.

A competing transaction must recheck the order after acquiring the lock.

The order is assigned only when it remains READY and unassigned.

The database also has a partial unique index preventing more than one
PENDING or ACCEPTED offer for an order.

These mechanisms work together to protect the assignment invariant.

</details>

<details>

<summary><strong>2. How do you prevent riders from exceeding their capacity?</strong></summary>

<br/>

Capacity is reserved when a pending offer is created.

The worker selects an available rider using a capacity-filtered
`FOR UPDATE SKIP LOCKED` query.

This prevents competing dispatch transactions from simultaneously
reserving the same available slot.

The database additionally enforces:

```text
0 <= occupied_slots <= capacity
```

Acceptance does not reserve the same capacity again.

</details>

<details>

<summary><strong>3. What happens if a rider accepts after the 30-second timeout?</strong></summary>

<br/>

The acceptance service checks the offer deadline after locking
the order and offer.

It checks the deadline again after acquiring the other required locks.

An expired offer is rejected.

The dispatch worker can mark the offer expired, release its reserved
slot, and create another eligible offer.

A late acceptance cannot overwrite the new assignment.

</details>

<details>

<summary><strong>4. Why does dispatch use a queue?</strong></summary>

<br/>

Dispatch can involve Redis queries, database locks, offer retries,
and expiration handling.

Performing these operations inside a restaurant status-update request
would increase HTTP latency and couple the request to the dispatch
process.

The persistent queue allows READY orders to be processed asynchronously.

</details>

<details>

<summary><strong>5. Why is the dispatch queue stored in PostgreSQL?</strong></summary>

<br/>

The READY state and its dispatch job can be committed atomically in
one database transaction.

This avoids introducing a separate message broker for the current
deployment and keeps unfinished jobs durable across normal application
restarts.

The trade-off is database polling and potential contention at larger scale.

</details>

<details>

<summary><strong>6. Why use Redis for rider locations?</strong></summary>

<br/>

Rider locations change frequently.

Redis GEO supports fast position updates and radius-based nearest-rider
searches.

A separate sorted set tracks last-seen timestamps.

Atomic Lua scripts update coordinates, freshness, and location events.

This avoids writing a new PostgreSQL location-history record for
every heartbeat.

</details>

<details>

<summary><strong>7. What happens when a rider becomes offline?</strong></summary>

<br/>

The nearest-rider query filters stale last-seen timestamps.

A rider whose last update is at least 60 seconds old is excluded
from new assignments.

A fresh valid heartbeat can restore eligibility.

</details>

<details>

<summary><strong>8. Why check expiration after acquiring locks?</strong></summary>

<br/>

The request may have entered the application before its deadline
but waited for a lock until the deadline passed.

Checking the current time after obtaining the relevant locks prevents
that delayed request from accepting an expired offer.

</details>

<details>

<summary><strong>9. How do you prevent duplicate payments?</strong></summary>

<br/>

Webhook signatures and timestamps are validated before processing.

The payment service locks the order, verifies the amount and order
state, and inserts a unique webhook event.

Repeated events are rejected without repeating the payment effect.

</details>

<details>

<summary><strong>10. Why use SSE instead of WebSockets?</strong></summary>

<br/>

Delivery tracking mainly requires server-to-client event delivery.

SSE supports continuous updates over HTTP without introducing
unnecessary bidirectional messaging for this use case.

Clients can also retrieve a fresh tracking snapshot.

</details>

<details>

<summary><strong>11. How do you prevent AI from inventing order status?</strong></summary>

<br/>

The core support service uses tools that retrieve actual order,
tracking, and delay information.

The application data is the source of truth, not the language model.

If required information is unavailable, the assistant should indicate
insufficient data instead of inventing a status.

</details>

<details>

<summary><strong>12. Is the system ready for 50,000 real orders per day?</strong></summary>

<br/>

The architecture is designed around asynchronous work processing,
efficient location updates, database indexes, and concurrency
protection.

The local synthetic stress test demonstrated 300 completed orders
without observed duplicate assignments or capacity violations.

However, a real 50,000-orders-per-day production claim requires
long-duration load testing, peak-demand analysis, cloud infrastructure
measurements, and failure-recovery validation.

</details>

---

## 21. Architectural Trade-Offs

| Decision | Benefit | Trade-Off |
|:---|:---|:---|
| Modular monolith | Simple deployment | Shared application resources |
| PostgreSQL queue | Durable transactional enqueue | Polling overhead |
| Pessimistic locking | Strong coordination | Lock contention under load |
| SKIP LOCKED | Avoid waiting on busy riders | May skip the closest locked candidate |
| Redis GEO | Efficient location search | Requires Redis availability |
| Latest-location storage | Bounded per-rider state | No complete movement history |
| Redis PubSub | Low-latency events | No durable replay log |
| SSE | Simple server-to-client updates | Long-lived connections |
| Periodic tracking refresh | Current-state recovery | Additional read workload |
| Heuristic ETA | Low computation overhead | Approximate travel prediction |
| Autonomous simulation | Repeatable demonstration | Not a real physical delivery system |
| Demo OTP | Demonstrates confirmation flow | Not production-grade OTP security |
| Optional AI integration | Improved conversational flexibility | Provider dependency |

The architecture prioritizes correctness and reproducible evaluation
over unnecessary distributed-system complexity.

---

## 22. Future Architecture Improvements

Potential production improvements include:

- Distributed dispatch job claiming.
- Independent worker scaling.
- Dead-letter and retry-backoff policies.
- Durable realtime event streams.
- Redis stale-location cleanup.
- Redis cluster-aware key and script design.
- More efficient subscription indexing and event coalescing.
- Improved multi-order route scheduling.
- Commercial road-routing integration.
- Production payment provider integration.
- Secure external OTP delivery.
- Distributed tracing.
- Structured monitoring and alerting.
- Long-duration load testing.
- Chaos and infrastructure failure testing.
- Automated continuous integration and deployment.

These are future improvements rather than claims about the current
verified implementation.

---

## 23. Implementation Reference

| Engineering Concern | Source File |
|:---|:---|
| Order creation | `order/OrderService.java` |
| Order transitions | `order/OrderStatus.java` |
| Domain validation | `order/Order.java` |
| Order locking | `order/OrderRepository.java` |
| Queue insertion | `dispatch/DispatchQueueService.java` |
| Queue retrieval | `dispatch/DispatchJobRepository.java` |
| Parallel execution | `dispatch/DispatchWorker.java` |
| Dispatch selection | `dispatch/DispatchEngine.java` |
| Rider locking | `rider/RiderProfileRepository.java` |
| Offer acceptance | `dispatch/RiderOfferService.java` |
| Offer locking | `dispatch/RiderOfferRepository.java` |
| Location ingestion | `rider/RiderLocationService.java` |
| Delivery pool isolation | `dispatch/DeliveryPoolPolicy.java` |
| Pickup route | `order/OrderPickupRouteService.java` |
| Webhook verification | `payment/WebhookSignatureVerifier.java` |
| Payment processing | `payment/PaymentService.java` |
| SSE communication | `tracking/TrackingBroadcastService.java` |
| Tracking registry | `tracking/TrackingEmitterRegistry.java` |
| Tracking calculation | `tracking/TrackingService.java` |
| ETA estimation | `tracking/EtaService.java` |
| Delivery verification | `order/DeliveryConfirmationService.java` |
| AI support | `support/AiSupportService.java` |
| Tool registry | `support/SupportToolRegistry.java` |
| Delay classification | `support/DelayClassificationService.java` |
| Database constraints | `src/main/resources/db/migration/` |

Java source paths are relative to:

```text
src/main/java/Tomato_live/
```

---

<div align="center">

## Architecture Summary

**Correctness First. Performance Second. Complexity Only When Required.**

Tomato Live combines transactional business operations, asynchronous
dispatch, capacity-aware rider assignment, efficient location storage,
and realtime customer communication in a modular backend.

The verified local tests and stress workload demonstrate the
implemented concurrency and lifecycle invariants under the tested
conditions.

<br/>

![Concurrency](https://img.shields.io/badge/Observed_Duplicate_Assignments-0-22C55E?style=for-the-badge)
![Capacity](https://img.shields.io/badge/Observed_Capacity_Violations-0-22C55E?style=for-the-badge)
![Delivery](https://img.shields.io/badge/Synthetic_Delivery_Success-100%25-22C55E?style=for-the-badge)

<br/>

**Designed and Developed by Nishu Gupta**

[Return to Project README](./README.md)

</div>

## Transactional Delivery Confirmation Timeout

### Delivery Lifecycle

```mermaid
flowchart TD
    A[PICKED_UP] --> B[Rider arrives]
    B --> C[Generate OTP and persist deadline]
    C --> D{OTP verified before deadline?}
    D -->|Yes| E[DELIVERED]
    D -->|Deadline expires| F[Background expiry worker]
    F --> G[Lock order and recheck eligibility]
    G --> H[Record expiry and CANCELLED status]
    H --> I[Preserve SUCCEEDED payment]
    I --> J[Release rider capacity]
    E --> K[Release rider capacity]
```

### Backend Design

| Component | Responsibility |
|---|---|
| DeliveryConfirmationService | OTP generation, persisted deadline and verification |
| DeliveryConfirmationTimeoutWorker | Background processing of expired confirmations |
| OrderService | Transactional cancellation and rider capacity release |
| Order entity | Cancellation reason and lifecycle state |
| PostgreSQL | Persistent timestamps, row locks and integrity constraints |
| Flyway V313 | Additive schema migration and transition validation |
| React | Countdown, expiry warning and terminal-state rendering |

### Consistency Guarantees

- The confirmation deadline is enforced by the backend.
- Repeated arrival events for the same rider do not reset the deadline.
- Order-level locking serializes confirmation and timeout processing.
- Expiry processing rechecks the order state and confirmation deadline.
- Cancellation and rider capacity release execute in one transaction.
- Reprocessing a terminal order must not release capacity again.
- Timeout cancellation does not invoke the normal refund workflow.
- Ordinary evaluation deliveries retain their existing lifecycle.

### Operational Behavior

The expiry worker checks pending deadlines every five seconds by
default while the backend runs. If the service is unavailable,
expired confirmations can be processed after it resumes.

The no-refund behavior applies to simulated payments for eligible
customer-unavailable deliveries, not to every cancellation.
