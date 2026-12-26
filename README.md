<div align="center">

<img src="./docs/animations/banner.svg" width="100%" alt="Tomato Live Animated Banner" />

<br/>

![Java](https://img.shields.io/badge/Java-21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.2.1-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
![React](https://img.shields.io/badge/React-Frontend-61DAFB?style=for-the-badge&logo=react&logoColor=black)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Database-4169E1?style=for-the-badge&logo=postgresql&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-Geospatial-DC382D?style=for-the-badge&logo=redis&logoColor=white)

![Docker](https://img.shields.io/badge/Docker-Infrastructure-2496ED?style=for-the-badge&logo=docker&logoColor=white)
![JWT](https://img.shields.io/badge/JWT-Authentication-7457FF?style=for-the-badge&logo=jsonwebtokens&logoColor=white)
![Gemini](https://img.shields.io/badge/Gemini-Optional_AI-8E75B2?style=for-the-badge&logo=googlegemini&logoColor=white)
![OpenAPI](https://img.shields.io/badge/OpenAPI-Documentation-6BA539?style=for-the-badge&logo=openapiinitiative&logoColor=white)

<br/>

**Intelligent dispatch. Real-time delivery. Transactional correctness.**

A backend-first, full-stack food delivery platform built to solve concurrent
order assignment, high-frequency rider tracking, secure payments,
multi-restaurant fulfillment, and data-grounded customer support.

<br/>

<!-- LIVE_DEPLOYMENT_START -->

<!-- VISIBLE_LIVE_URL -->

<p align="center">
  <strong>Live Application:</strong>
  <a href="https://tomato-live-yljp.onrender.com">
    https://tomato-live-yljp.onrender.com
  </a>
</p>


[![Live Demo](https://img.shields.io/badge/Live_Demo-Launch_Application-22C55E?style=for-the-badge&logo=render&logoColor=white)](https://tomato-live-yljp.onrender.com)
[![API Documentation](https://img.shields.io/badge/API_Docs-Swagger_UI-85EA2D?style=for-the-badge&logo=swagger&logoColor=black)](https://tomato-live-yljp.onrender.com/docs)
[![Health Check](https://img.shields.io/badge/Backend-Health_Check-0EA5E9?style=for-the-badge&logo=springboot&logoColor=white)](https://tomato-live-yljp.onrender.com/actuator/health)

**Cloud-deployed application | Render · Supabase · Redis**

> Free-tier hosting: the first request after inactivity may take approximately one minute.

<!-- LIVE_DEPLOYMENT_END -->

<br/>

[Project Showcase](#project-showcase) ·
[Performance](#performance) ·
[Architecture](#architecture) ·
[Features](#features) ·
[API Reference](#api-reference) ·
[Getting Started](#getting-started) ·
[Testing](#testing)

<br/>

![Backend Tests](https://img.shields.io/badge/Backend_Tests-612_Passed-22C55E?style=flat-square)
![Frontend Tests](https://img.shields.io/badge/Frontend_Tests-70_Passed-22C55E?style=flat-square)
![Stress Test](https://img.shields.io/badge/Stress_Test-300%2F300_Orders-22C55E?style=flat-square)
![Concurrency](https://img.shields.io/badge/Observed_Duplicate_Assignments-0-22C55E?style=flat-square)

### Backend Engineering Portfolio Project

</div>

---

## Project Showcase

<div align="center">

<img src="./docs/animations/project-showcase.gif"
     width="100%"
     alt="Animated showcase of thirteen Tomato Live application screens"/>

<sub>
Animated screenshot showcase of the Tomato Live application.
</sub>

</div>

<br/>

Tomato Live provides a complete food delivery ecosystem, supported by an
independent REST API backend and a responsive customer-facing application.

The frontend demonstrates the system's capabilities. Automated evaluation
can operate directly against the backend without requiring the frontend.

---

## Performance

<div align="center">

### Verified Local Engineering Results

<table>
<tr>
<td align="center" width="33%">
<h1>683</h1>
<strong>Automated Tests Passed</strong>
<br/>
<sub>Across backend and frontend test runs</sub>
</td>
<td align="center" width="33%">
<h1>300 / 300</h1>
<strong>Orders Delivered</strong>
<br/>
<sub>Synthetic dispatch stress test</sub>
</td>
<td align="center" width="33%">
<h1>100%</h1>
<strong>Delivery Success</strong>
<br/>
<sub>Under the tested workload</sub>
</td>
</tr>
<tr>
<td align="center">
<h1>0</h1>
<strong>Duplicate Assignments</strong>
<br/>
<sub>Observed during stress testing</sub>
</td>
<td align="center">
<h1>0</h1>
<strong>Capacity Violations</strong>
<br/>
<sub>Observed during stress testing</sub>
</td>
<td align="center">
<h1>17.44s</h1>
<strong>Stress Test Duration</strong>
<br/>
<sub>300 orders and 100 provisioned riders</sub>
</td>
</tr>
</table>

</div>

### Dispatch Performance

| Metric | Verified Result |
|:---|---:|
| Riders provisioned | 100 |
| Orders created | 300 |
| Successful payments | 300 |
| Accepted assignments | 300 |
| Delivered orders | 300 |
| Average assignment latency | 5.72 seconds |
| P95 assignment latency | 9.00 seconds |
| P99 assignment latency | 9.27 seconds |
| Maximum assignment latency | 9.33 seconds |
| Synthetic delivery throughput | 17.21 orders/sec |
| Failed deliveries | 0 |
| Unfinished dispatch jobs | 0 |

```mermaid
xychart-beta
    title "READY Request to Assignment Latency"
    x-axis ["Average", "P50", "P95", "P99", "Maximum"]
    y-axis "Seconds" 0 --> 10
    bar [5.72, 5.87, 9.00, 9.27, 9.33]
```

> [!NOTE]
> Results were recorded on December 25, 2026, using isolated local PostgreSQL
> and Redis infrastructure. Stress-test deliveries are completed by synthetic
> API clients rather than physical rider travel. These measurements demonstrate
> local dispatch correctness and performance under the tested workload, not
> guaranteed production throughput.

---

### 50,000-Order Cumulative Volume Validation

**Test date:** December 26, 2026

The backend successfully processed 50,000 simulated orders
using 50 sequential batches of 1,000 orders in an isolated
local PostgreSQL and Redis test environment.

| Metric | Verified Result |
|---|---:|
| Total orders | 50,000 |
| Successful payments | 50,000 |
| Delivered orders | 50,000 |
| Delivery success rate | 100% |
| Completed dispatch jobs | 50,000 |
| Accepted rider offers | 50,000 |
| Successful batches | 50/50 |
| Duplicate accepted assignments | 0 |
| Overlapping rider assignments | 0 |
| Pending rider offers | 0 |
| Unfinished dispatch jobs | 0 |
| Remaining occupied rider slots | 0 |
| Invalid lifecycle timestamps | 0 |
| Orders accepted before payment | 0 |
| Independent cumulative database audit | 15/15 passed |

#### 1,000-Order Stress Benchmark

| Metric | Result |
|---|---:|
| Delivered orders | 1,000/1,000 |
| Duration | 47.11 seconds |
| Delivery throughput | 21.23 orders/sec |
| P95 READY-to-assignment latency | 27.534 seconds |
| Maximum READY-to-assignment latency | 28.430 seconds |
| Provisioned riders | 100 |
| Observed rider capacity violations | 0 |

The final 45,000 orders were processed in 50.17 minutes of
additional wall-clock time, including batch execution and audits.

These results demonstrate local cumulative workload processing
and transactional correctness. They do not represent 50,000
simultaneous orders or a sustained 24-hour production load test.

## Features

<table>
<tr>
<td width="50%" valign="top">

### ⚡ Asynchronous Dispatch

- Persistent dispatch jobs.
- Nearby rider discovery.
- Capacity-aware assignment.
- Time-limited rider offers.
- Automatic retries.
- Offer expiration and reassignment.
- Concurrency-safe acceptance.

</td>
<td width="50%" valign="top">

### 📍 Real-Time Tracking

- Server-Sent Events.
- Rider location updates.
- Interactive delivery maps.
- Dynamic ETA estimation.
- Multi-stop pickup tracking.
- Rider speed and remaining distance.
- Automatic arrival detection.

</td>
</tr>

<tr>
<td valign="top">

### 🔐 Secure Order Management

- JWT authentication.
- Four application roles.
- Resource ownership validation.
- Idempotent order creation.
- Order state machine.
- Transactional business operations.
- Consistent API errors.

</td>
<td valign="top">

### 💳 Payments and Wallet

- HMAC-SHA256 webhook signatures.
- Replay protection.
- Idempotent payment processing.
- Payment-dependent acceptance.
- Tomato Coins wallet.
- Transaction history.
- Refund support.

</td>
</tr>

<tr>
<td valign="top">

### 🤖 Intelligent AI Support

- Actual order data retrieval.
- Delay reason classification.
- Account-aware assistance.
- Wallet and rewards queries.
- Educational quiz explanations.
- Conversation history.
- Optional Gemini integration.

</td>
<td valign="top">

### 🚴 Autonomous Delivery

- Configurable simulated riders.
- Automated location updates.
- Simulated offer acceptance.
- Multiple restaurant pickups.
- Distance-aware movement.
- Customer arrival confirmation.
- Demo OTP verification.

</td>
</tr>

<tr>
<td valign="top">

### 🎯 Customer Experience

- Multi-restaurant shopping cart.
- Order history.
- Daily and weekly rewards.
- Educational challenges.
- Voice notifications.
- Light and dark themes.
- Responsive interface.

</td>
<td valign="top">

### 🛠 Administration

- Restaurant management.
- Rider management.
- Food item management.
- Operational monitoring.
- Simulation management.
- Delay classification.
- Delivery workflow visibility.

</td>
</tr>
</table>

---

## Screenshot Gallery

### Food Discovery and Shopping

<table>
<tr>
<td align="center" width="50%">
<a href="./docs/screenshots/Home_page_1.png">
<img src="./docs/screenshots/Home_page_1.png" width="100%" alt="Tomato Live Homepage"/>
</a>
<br/>
<strong>Home Page</strong>
</td>

<td align="center" width="50%">
<a href="./docs/screenshots/Home_page_2.png">
<img src="./docs/screenshots/Home_page_2.png" width="100%" alt="Food Discovery"/>
</a>
<br/>
<strong>Food Discovery</strong>
</td>
</tr>
</table>

<div align="center">

<a href="./docs/screenshots/Order_and_cart.png">
<img src="./docs/screenshots/Order_and_cart.png" width="90%" alt="Orders and Shopping Cart"/>
</a>

**Order Management and Shopping Cart**

</div>

---

### Real-Time Delivery Tracking

<table>
<tr>
<td align="center" width="50%">
<a href="./docs/screenshots/live_tracking_1.png">
<img src="./docs/screenshots/live_tracking_1.png" width="100%" alt="Tracking Dashboard"/>
</a>
<br/>
<strong>Delivery Tracking Dashboard</strong>
</td>

<td align="center" width="50%">
<a href="./docs/screenshots/live_tracking_2.png">
<img src="./docs/screenshots/live_tracking_2.png" width="100%" alt="Live Rider Tracking"/>
</a>
<br/>
<strong>Live Delivery Experience</strong>
</td>
</tr>
</table>

---

### Wallet and Educational Challenges

<table>
<tr>
<td align="center" width="50%">
<a href="./docs/screenshots/My_Wallet.png">
<img src="./docs/screenshots/My_Wallet.png" width="100%" alt="Tomato Coins Wallet"/>
</a>
<br/>
<strong>Tomato Coins Wallet</strong>
</td>

<td align="center" width="50%">
<a href="./docs/screenshots/Daily_challenges.png">
<img src="./docs/screenshots/Daily_challenges.png" width="100%" alt="Daily Challenges"/>
</a>
<br/>
<strong>Daily Challenges</strong>
</td>
</tr>
</table>

<div align="center">

<a href="./docs/screenshots/Quiz.png">
<img src="./docs/screenshots/Quiz.png" width="80%" alt="Interactive Educational Quiz"/>
</a>

**Interactive Quiz Experience**

</div>

---

### Intelligent AI Assistance

<div align="center">

<a href="./docs/screenshots/AI_support.png">
<img src="./docs/screenshots/AI_support.png" width="95%" alt="Tomato AI Support"/>
</a>

**Context-Aware Application Assistant**

</div>

---

### Profile and Notifications

<table>
<tr>
<td align="center" width="50%">
<a href="./docs/screenshots/My_Profile.png">
<img src="./docs/screenshots/My_Profile.png" width="100%" alt="Customer Profile"/>
</a>
<br/>
<strong>Customer Profile</strong>
</td>

<td align="center" width="50%">
<a href="./docs/screenshots/Notification.png">
<img src="./docs/screenshots/Notification.png" width="100%" alt="Notification Center"/>
</a>
<br/>
<strong>Notification Center</strong>
</td>
</tr>
</table>

---

<details>

<summary><strong>Authentication Screens — Click to Expand</strong></summary>

<br/>

<table>
<tr>
<td align="center" width="50%">
<a href="./docs/screenshots/Ragister.png">
<img src="./docs/screenshots/Ragister.png" width="100%" alt="Registration Page"/>
</a>
<br/>
<strong>Registration</strong>
</td>

<td align="center" width="50%">
<a href="./docs/screenshots/Sign_in.png">
<img src="./docs/screenshots/Sign_in.png" width="100%" alt="Sign In Page"/>
</a>
<br/>
<strong>Sign In</strong>
</td>
</tr>
</table>

</details>

---

## Problem Statement

Tomato operates in a city handling approximately 50,000 orders per day.

The challenge requires a reliable backend capable of:

- Assigning nearby available riders within seconds.
- Preventing duplicate order assignments.
- Enforcing rider capacity.
- Processing concurrent delivery requests.
- Ingesting frequent rider location updates.
- Delivering live customer tracking and ETA updates.
- Handling secure and idempotent payments.
- Providing support answers grounded in real order data.

### Engineering Approach

Tomato Live separates asynchronous delivery processing from synchronous HTTP
requests, uses PostgreSQL for authoritative transactional state, and uses
Redis for frequently changing location and operational information.

The backend is organized as a feature-oriented modular monolith to reduce
deployment complexity without sacrificing separation of responsibilities.

---

## Architecture

```mermaid
flowchart TD
    subgraph Clients["Application Clients"]
        C[Customer]
        R[Restaurant]
        D[Rider]
        A[Administrator]
    end

    C --> API
    R --> API
    D --> API
    A --> API

    subgraph Backend["Spring Boot Backend"]
        API[REST API]
        AUTH[Authentication and Authorization]
        ORD[Order Service]
        PAY[Payment Service]
        LOC[Rider Location Service]
        AI[AI Support]
        JOB[Dispatch Job Queue]
        WORKER[Asynchronous Dispatch Worker]
        RT[Realtime Tracking Service]
    end

    API --> AUTH
    API --> ORD
    API --> PAY
    API --> LOC
    API --> AI

    ORD --> DB[(PostgreSQL)]
    PAY --> DB
    ORD --> JOB
    JOB --> WORKER
    JOB --> DB

    WORKER --> DB
    WORKER --> REDIS[(Redis GEO)]
    LOC --> REDIS

    DB --> RT
    REDIS --> RT

    RT --> SSE[SSE Gateway]
    SSE --> C

    AI --> TOOLS[Grounded Support Tools]
    TOOLS --> DB
    TOOLS --> REDIS

    classDef client fill:#312447,color:#ffffff,stroke:#a78bfa
    classDef service fill:#17283e,color:#ffffff,stroke:#60a5fa
    classDef database fill:#153a30,color:#ffffff,stroke:#34d399
    classDef dispatch fill:#492535,color:#ffffff,stroke:#fb7185

    class C,R,D,A client
    class API,AUTH,ORD,PAY,LOC,AI,RT,SSE,TOOLS service
    class DB,REDIS database
    class JOB,WORKER dispatch
```

### Component Responsibilities

| Component | Responsibility |
|:---|:---|
| REST API | Validated application requests and authenticated access |
| Order Service | Order lifecycle, creation and business rules |
| Payment Service | Signed webhooks and payment state consistency |
| Dispatch Worker | Asynchronous rider selection and assignment |
| PostgreSQL | Durable transactional business state |
| Redis | Geospatial rider discovery and short-lived operational data |
| SSE Gateway | Live tracking events |
| AI Support | Data-grounded customer assistance |
| Simulation Engine | Autonomous demonstration workflow |

For a detailed explanation of concurrency, transactions, persistence,
dispatch retries, rider freshness, and architectural decisions:

**[Read the complete Architecture Document](./ARCHITECTURE.md)**

---

## Order Lifecycle

```mermaid
stateDiagram-v2
    [*] --> PLACED

    PLACED --> ACCEPTED: Payment verified
    ACCEPTED --> READY: Food prepared
    READY --> PICKED_UP: Rider collects food
    PICKED_UP --> DELIVERED: Delivery completed

    PLACED --> CANCELLED: Authorized cancellation
    ACCEPTED --> CANCELLED: Permitted cancellation

    DELIVERED --> [*]
    CANCELLED --> [*]
```

### State Machine Guarantees

1. Orders begin in the `PLACED` state.
2. Restaurant acceptance requires successful payment.
3. Only valid lifecycle transitions are permitted.
4. READY orders become eligible for asynchronous dispatch.
5. Pickup requires the appropriate assignment and actor authorization.
6. Delivery completion releases occupied rider capacity.
7. Cancellation follows actor permissions and business rules.

Rider assignment is maintained separately from the main order state.

For the autonomous customer demonstration, arrival can trigger OTP
confirmation before final delivery completion. The standard API lifecycle remains separately accessible.

---

## Dispatch Engine

### Asynchronous Assignment Workflow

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
    API->>Database: Update order and persist dispatch job
    API-->>Restaurant: HTTP response

    Worker->>Database: Process eligible dispatch job
    Worker->>Redis: Find nearby online riders
    Redis-->>Worker: Nearby rider candidates

    Worker->>Database: Validate capacity and create offer

    Rider->>API: Retrieve pending offers
    API-->>Rider: Available offer

    alt Accepted before expiration
        Rider->>API: Accept offer
        API->>Database: Transactional assignment
        API-->>Rider: Assignment response
    else Offer expired
        Worker->>Database: Expire offer and release reservation
        Worker->>Database: Schedule dispatch retry
    end
```

### Concurrency Protection

The dispatch implementation combines transactional database operations,
assignment-state validation, and rider capacity checks.

It is designed to prevent:

- Multiple accepted assignments for one order.
- Rider capacity exhaustion races.
- Acceptance after offer expiration.
- Repeated assignment side effects.
- Inconsistent dispatch job completion.

<details>

<summary><strong>Default Dispatch Settings</strong></summary>

<br/>

| Configuration | Default |
|:---|---:|
| Rider search radius | 5 km |
| Offer timeout | 30 seconds |
| Rider offline threshold | 60 seconds |
| Expected location ping interval | 5 seconds |
| Maximum optional optimized radius | 12 km |

Optional batching and surge-aware dispatch can be controlled through
environment flags.

</details>

<details>

<summary><strong>How Expired Offers Are Handled</strong></summary>

<br/>

When a rider does not accept an offer within the permitted interval:

1. The offer becomes expired.
2. The reserved rider capacity is released.
3. The order remains eligible for dispatch.
4. The worker schedules another assignment attempt.
5. Another eligible rider may receive an offer.
6. Late acceptance must not override an expired offer or a successful
   reassignment.

</details>

---

## Technology Stack

<div align="center">

### Backend

<img src="https://skillicons.dev/icons?i=java,spring,postgres,redis,maven&theme=dark" alt="Backend Technologies"/>

### Frontend

<img src="https://skillicons.dev/icons?i=react,vite,js,html,css&theme=dark" alt="Frontend Technologies"/>

### Infrastructure and Development

<img src="https://skillicons.dev/icons?i=docker,git,github,vscode&theme=dark" alt="Infrastructure Technologies"/>

</div>

<details>

<summary><strong>Complete Technology Reference</strong></summary>

<br/>

| Technology | Purpose |
|:---|:---|
| Java 21 | Core backend development |
| Spring Boot 4.2.1 | Application framework |
| Spring MVC | REST APIs |
| Spring Security | Authentication and authorization |
| Spring Data JPA | Object-relational persistence |
| JDBC / JdbcTemplate | Explicit database operations |
| PostgreSQL | Transactional data storage |
| Redis | Geospatial and realtime infrastructure |
| Flyway | Database migrations |
| JWT | Authentication tokens |
| BCrypt | Password hashing |
| Spring Actuator | Health monitoring |
| Springdoc OpenAPI | Interactive API documentation |
| React | Frontend application |
| Vite | Frontend build tooling |
| Axios | HTTP communication |
| Leaflet | Maps and delivery visualization |
| Lucide | Interface icons |
| Web Speech API | Voice notifications |
| Gemini | Optional external AI provider |
| JUnit | Backend testing |
| Mockito | Unit testing and mocking |
| Vitest | Frontend testing |
| Docker Compose | Local infrastructure |
| PowerShell | Test automation and stress testing |

</details>

---

## Implemented Capabilities

| Requirement | Implementation |
|:---|:---|
| M1 — Authentication and roles | JWT, role-based authorization, input validation and error handling |
| M2 — Order state machine | Validated transitions and idempotent order creation |
| M3 — Rider locations | Redis GEO and offline detection |
| M4 — Asynchronous dispatch | Persistent jobs, nearest eligible rider discovery, offer expiration and concurrency protection |
| M5 — Live tracking | SSE updates, status, rider location and ETA |
| M6 — Payments | Signed webhooks, replay protection and payment gating |
| M7 — AI support | Grounded support tools and delay classification |
| G1 — Integration tests | Race conditions, capacity, expiry, reassignment and offline handling |
| G2 — Simulator | Configurable rider and order stress-testing infrastructure |

### Additional Capabilities

| Feature | Implementation Status |
|:---|:---|
| Multi-restaurant checkout | Implemented |
| Autonomous delivery | Implemented |
| Arrival confirmation and demo OTP | Implemented |
| Wallet and rewards | Implemented |
| Voice notifications | Implemented |
| Rate limiting | Configurable |
| Delivery batching | Optional feature flag |
| Surge-aware dispatch | Optional feature flag |

> [!IMPORTANT]
> The table describes implemented application capabilities. Live verification depends on the deployed environment and its configuration.
> Optional dispatch optimizations require separate configuration and verification.

---

## Getting Started

### Prerequisites

- Java Development Kit 21.
- Docker Desktop and Docker Compose.
- Node.js compatible with frontend dependencies.
- npm.
- Git.
- PowerShell for automation scripts.

Maven Wrapper is included.

### 1. Start Local Infrastructure

```powershell
docker compose up -d
```

Verify the services:

```powershell
docker compose ps
```

### 2. Configure Backend Secrets

Generate a cryptographically random JWT secret:

```powershell
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$rng.Dispose()
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
```

Configure the local test sandbox and demo environment:

```powershell
$env:PAYMENT_WEBHOOK_SECRET = "YOUR_LOCAL_TEST_WEBHOOK_SECRET"
$env:EVAL_ENABLED = "true"
$env:DEMO_ENABLED = "true"
$env:SIMULATION_ENABLED = "true"
$env:DEMO_AUTO_RIDERS = "true"
$env:DEMO_RIDER_COUNT = "12"
```

> [!WARNING]
> The example webhook secret is intended for local testing only. Do not reuse it for real payment processing.
>
> Store production credentials securely. Changing the JWT signing secret
> invalidates existing tokens.

### 3. Start the Backend

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=multi-restaurant"
```

Flyway automatically applies database migrations.

### 4. Start the Frontend

Open a separate terminal in the project root.

```powershell
npm.cmd --prefix frontend ci
```

```powershell
npm.cmd --prefix frontend run dev
```

### 5. Explore the Application

| Service | Local URL |
|:---|:---|
| Customer application | [localhost:5173](http://localhost:5173) |
| Swagger documentation | [localhost:8080/docs](http://localhost:8080/docs) |
| OpenAPI specification | [localhost:8080/v3/api-docs](http://localhost:8080/v3/api-docs) |
| Backend health | [localhost:8080/actuator/health](http://localhost:8080/actuator/health) |

### Local Infrastructure Ports

| Service | Port |
|:---|---:|
| PostgreSQL | 5433 |
| Redis | 6379 |
| Backend | 8080 |
| Frontend | 5173 |

---

## Environment Configuration

<details>

<summary><strong>Backend Environment Variables</strong></summary>

<br/>

| Variable | Purpose | Default / Requirement |
|:---|:---|:---|
| `PORT` | HTTP port | 8080 |
| `DB_URL` | PostgreSQL JDBC URL | Local database |
| `DB_USERNAME` | Database username | Local configuration |
| `DB_PASSWORD` | Database password | Local configuration |
| `REDIS_HOST` | Redis hostname | localhost |
| `REDIS_PORT` | Redis port | 6379 |
| `JWT_SECRET` | JWT signing secret | Required |
| `PAYMENT_WEBHOOK_SECRET` | HMAC signing secret | Required for webhooks |
| `EVAL_ENABLED` | Evaluation endpoints | false |
| `DEMO_ENABLED` | Demo data initialization | false |
| `DEMO_AUTO_RIDERS` | Simulated rider initialization | Profile-dependent |
| `DEMO_RIDER_COUNT` | Demo rider fleet size | 12 |
| `SIMULATION_ENABLED` | Autonomous simulation | Profile-dependent |
| `AI_ENABLED` | External AI integration | true |
| `GEMINI_API_KEY` | Gemini credentials | Optional |
| `GEMINI_MODEL` | Gemini provider model | Application configuration |
| `REALTIME_EVENTS_ENABLED` | Realtime events | true |
| `RATE_LIMIT_ENABLED` | Rate limiting | true |
| `DISPATCH_OPTIMIZATION_ENABLED` | Advanced dispatch optimization | false |
| `DISPATCH_BATCHING_ENABLED` | Delivery batching | false |
| `DISPATCH_SURGE_ENABLED` | Surge-aware dispatch | false |

Example database URL:

```text
jdbc:postgresql://localhost:5433/tomato_db
```

Configure externally provisioned database and Redis services using the
deployment environment.

External AI responses require valid provider credentials and a supported
model configuration.

</details>

<details>

<summary><strong>Frontend Environment Variables</strong></summary>

<br/>

| Variable | Purpose |
|:---|:---|
| `VITE_API_BASE_URL` | Frontend API base URL |
| `TOMATO_BACKEND_URL` | Development proxy destination |

The default API base is `/api`.

The local Vite server proxies requests to `http://localhost:8080`.

For separately deployed frontend and backend services, configure the correct
API base and compatible CORS and authentication settings.

</details>

---

## API Reference

### Interactive Documentation

<div align="center">

[![Swagger Documentation](https://img.shields.io/badge/Explore-Swagger_API-85EA2D?style=for-the-badge&logo=swagger&logoColor=black)](http://localhost:8080/docs)

[![OpenAPI JSON](https://img.shields.io/badge/OpenAPI-JSON_Specification-4263EB?style=for-the-badge&logo=openapiinitiative&logoColor=white)](http://localhost:8080/v3/api-docs)

</div>

### Core Endpoints

| Method | Endpoint | Purpose |
|:---|:---|:---|
| POST | `/api/auth/register` | Register account |
| POST | `/api/auth/login` | Authenticate |
| GET | `/api/auth/me` | Authenticated user |
| POST | `/api/orders` | Create idempotent order |
| GET | `/api/orders/{id}` | Retrieve order |
| POST | `/api/orders/{id}/status` | Update order status |
| GET | `/api/orders/history` | Retrieve order history |
| POST | `/api/riders/{id}/location` | Update rider location |
| GET | `/api/riders/{id}/offers` | Retrieve rider offers |
| POST | `/api/riders/{id}/offers/{offerId}/accept` | Accept offer |
| GET | `/api/orders/{id}/track` | SSE tracking stream |
| GET | `/api/orders/{id}/tracking` | Tracking snapshot |
| POST | `/api/payments/webhook` | Process payment event |
| POST | `/api/support/ask` | AI support |
| GET | `/api/ops/orders/{orderId}/delay` | Delay classification |
| POST | `/api/eval/actors` | Provision evaluation actors |

<details>

<summary><strong>Authentication and Order Creation Examples</strong></summary>

<br/>

Protected endpoints use:

```http
Authorization: Bearer <JWT_TOKEN>
```

Create an order:

```http
POST /api/orders
Authorization: Bearer <CUSTOMER_TOKEN>
Idempotency-Key: unique-order-request-001
Content-Type: application/json
```

```json
{
  "restaurant_id": "<RESTAURANT_UUID>",
  "total": 250.00,
  "description": "Evaluation food order",
  "delivery_lat": 28.9905,
  "delivery_lng": 77.7104
}
```

Repeated equivalent requests using the same idempotency key return the
existing order instead of creating duplicate orders.

Update order status:

```http
POST /api/orders/<ORDER_UUID>/status
Authorization: Bearer <AUTHORIZED_ACTOR_TOKEN>
Content-Type: application/json
```

```json
{
  "status": "ACCEPTED"
}
```

</details>

<details>

<summary><strong>Rider Location and Offer Examples</strong></summary>

<br/>

Update rider location:

```http
POST /api/riders/<RIDER_UUID>/location
Authorization: Bearer <RIDER_TOKEN>
Content-Type: application/json
```

```json
{
  "lat": 28.9845,
  "lng": 77.7064
}
```

Riders should send location and heartbeat updates approximately every
five seconds.

Retrieve rider offers:

```http
GET /api/riders/<RIDER_UUID>/offers
Authorization: Bearer <RIDER_TOKEN>
```

Accept an offer:

```http
POST /api/riders/<RIDER_UUID>/offers/<OFFER_UUID>/accept
Authorization: Bearer <RIDER_TOKEN>
```

</details>

<details>

<summary><strong>Additional Application APIs</strong></summary>

<br/>

| Method | Endpoint |
|:---|:---|
| POST | `/api/wallet/checkout-quote` |
| POST | `/api/payments/wallet/checkout` |
| GET | `/api/orders/{orderId}/delivery-confirmation` |
| POST | `/api/orders/{orderId}/delivery-confirmation/verify` |
| POST | `/api/support/ask?mode=chat` |
| POST | `/api/support/ask?mode=history` |

Refer to OpenAPI documentation for complete request and response schemas.

</details>

---

## Evaluation Contract

Enable evaluation hooks:

```powershell
$env:EVAL_ENABLED = "true"
```

### Provision Actors

```http
POST /api/eval/actors
Content-Type: application/json
```

```json
{
  "riders": 100,
  "restaurants": 5,
  "customers": 30,
  "near": {
    "lat": 28.9845,
    "lng": 77.7064
  },
  "rider_capacity": 2
}
```

Expected response structure:

```json
{
  "riders": [
    {
      "id": "<UUID>",
      "token": "<JWT>",
      "capacity": 2
    }
  ],
  "restaurants": [
    {
      "id": "<UUID>",
      "token": "<JWT>"
    }
  ],
  "customers": [
    {
      "id": "<UUID>",
      "token": "<JWT>"
    }
  ]
}
```

### Required Order Response

```json
{
  "id": "<ORDER_UUID>",
  "status": "PLACED",
  "total": 250.00
}
```

### Required Rider Offer Response

```json
{
  "offers": [
    {
      "offer_id": "<OFFER_UUID>",
      "order_id": "<ORDER_UUID>"
    }
  ]
}
```

<details>

<summary><strong>Complete Evaluation Workflow</strong></summary>

<br/>

1. Provision customers, restaurants, and riders.
2. Send rider location updates.
3. Create orders with idempotency keys.
4. Send valid signed payment success events.
5. Accept orders using restaurant credentials.
6. Mark orders READY.
7. Poll rider offers.
8. Accept offers before expiration.
9. Mark assigned orders PICKED_UP.
10. Complete deliveries.
11. Verify rider capacity and assignment consistency.

Evaluation clients operate directly against the REST APIs.

</details>

---

## Payment Webhooks

The mock payment provider submits signed payment events.

```http
POST /api/payments/webhook
Content-Type: application/json
X-Signature: t=<unix_timestamp>,v1=<hex_signature>
```

Example body:

```json
{
  "id": "evt_payment_001",
  "type": "payment.succeeded",
  "data": {
    "order_id": "<ORDER_UUID>",
    "amount": 250.00
  }
}
```

### Signature Calculation

```text
HMAC-SHA256(secret, timestamp + "." + raw_request_body)
```

The signature is encoded as hexadecimal.

Example local test webhook secret (use the configured secret when running integration tests):

```text
YOUR_LOCAL_TEST_WEBHOOK_SECRET
```

### Payment Protection

- Raw request body signature verification.
- Timestamp validation.
- Replay and duplicate event handling.
- Payment amount validation.
- Persistent webhook event records.
- Payment-dependent order acceptance.

```mermaid
flowchart LR
    A[Payment Event] --> B{Valid Signature?}
    B -->|No| C[Reject]
    B -->|Yes| D{Valid Event and Order?}
    D -->|No| C
    D -->|Yes| E[Transactional Processing]
    E --> F[Persist Payment Event]
    E --> G[Update Payment State]
    G --> H[Enable Restaurant Acceptance]
```

---

## Live Tracking

### Location Ingestion

Rider coordinates are stored in Redis geospatial infrastructure.

Frequent location updates do not require repeatedly rewriting the main
order record.

Riders that remain silent beyond the configured freshness threshold become
ineligible for new assignments.

### Subscribe to Tracking

```http
GET /api/orders/<ORDER_UUID>/track
Authorization: Bearer <CUSTOMER_TOKEN>
Accept: text/event-stream
```

PowerShell-compatible example:

```powershell
curl.exe -N `
  -H "Authorization: Bearer <CUSTOMER_TOKEN>" `
  -H "Accept: text/event-stream" `
  "http://localhost:8080/api/orders/<ORDER_UUID>/track"
```

Tracking information includes available order status, latest rider
coordinates, assignment information, pickup progression and ETA data.

### Multi-Restaurant Fulfillment

A customer can purchase food from multiple restaurants within one
supported checkout workflow.

```mermaid
flowchart LR
    A[Assigned Rider] --> B[Restaurant 1]
    B --> C[Restaurant 2]
    C --> D[Restaurant 3]
    D --> E[Customer Destination]
    E --> F[Arrival Confirmation]
    F --> G[Completed Delivery]
```

The autonomous demonstration supports multiple pickup stops and arrival
confirmation.

For the simulated confirmation workflow, the rider remains at the customer
destination until successful OTP verification.

The customer's tracking experience ends when delivery completes.

ETA values are approximate estimates, not guaranteed commercial
road-routing predictions.

---

## AI Support

Tomato Live includes an application-aware conversational assistant.

```http
POST /api/support/ask
Authorization: Bearer <CUSTOMER_TOKEN>
Content-Type: application/json
```

```json
{
  "question": "Where is my order?",
  "order_id": "<ORDER_UUID>"
}
```

```mermaid
flowchart TD
    A[Customer Question] --> B[AI Support Service]
    B --> C[Grounded Support Tools]

    C --> D[Actual Order Data]
    C --> E[Dispatch State]
    C --> F[Rider Tracking]
    C --> G[Delay Classification]

    D --> H[Grounded Response]
    E --> H
    F --> H
    G --> H

    H --> I[Customer]
```

### Supported Questions

- Where is my order?
- Why is my order late?
- Has a rider been assigned?
- How many active orders do I have?
- What is my wallet balance?
- How do I use Tomato Live?
- Can you explain my submitted quiz question?

Core order support uses application data and deterministic fallback logic.

External AI integration is optional and requires valid provider
configuration.

Conversation history provides conversational continuity. This does not
imply that individual customer conversations retrain the underlying
AI model.

---

## Testing

<div align="center">

![Backend](https://img.shields.io/badge/JUnit-613_Passed-22C55E?style=for-the-badge&logo=junit5&logoColor=white)
![Frontend](https://img.shields.io/badge/Vitest-70_Passed-22C55E?style=for-the-badge&logo=vitest&logoColor=white)
![Contract](https://img.shields.io/badge/API_Contract-30_Passed-22C55E?style=for-the-badge)
![Resilience](https://img.shields.io/badge/Dispatch_Resilience-6_Passed-22C55E?style=for-the-badge)

</div>

### Test Results

| Test Area | Result |
|:---|:---|
| Backend test cases | 613 passed across runs |
| Backend failures | 0 |
| Backend errors | 0 |
| Application context | Passed separately |
| API contract tests | 30 passed |
| Dispatch resilience tests | 6 passed |
| Multi-restaurant regression tests | 14 passed |
| Frontend tests | 70 passed |
| Backend package build | Successful |
| Frontend production build | Successful |

The latest backend suite skipped one conditionally enabled application
context test, which passed separately.

Contract and resilience tests are included in the backend test count;
they are not added again to the total.

### Test Infrastructure

```powershell
docker compose -f docker-compose.test.yml up -d --wait
```

| Test Service | Port |
|:---|---:|
| PostgreSQL | 5434 |
| Redis | 6380 |
| Backend | 8081 |

Start the test backend in a separate terminal:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=test"
```

Verify application health:

```powershell
Invoke-RestMethod http://localhost:8081/actuator/health
```

<details>

<summary><strong>Run Backend Tests</strong></summary>

<br/>

```powershell
.\run-tests.ps1 -Mode All
```

Available modes:

```text
Compile
Unit
Context
Integration
Contract
All
```

Contract tests require the test backend on port 8081.

Test reports:

```text
target/surefire-reports/
```

</details>

<details>

<summary><strong>Run Dispatch Resilience Tests</strong></summary>

<br/>

```powershell
.\run-dispatch-resilience-tests.ps1 -Mode All
```

Coverage includes:

- Concurrent acceptance of the same offer.
- Rider capacity exhaustion.
- Expired offer handling.
- Late acceptance rejection.
- Offline rider detection.
- Rider eligibility restoration.
- Rider reassignment.

</details>

<details>

<summary><strong>Run Frontend Tests and Production Builds</strong></summary>

<br/>

Frontend tests:

```powershell
npm.cmd --prefix frontend test
```

Backend package:

```powershell
.\mvnw.cmd "-DskipTests" package
```

Frontend production build:

```powershell
npm.cmd --prefix frontend run build
```

Frontend output:

```text
frontend/dist/
```

</details>

---

## Stress Test

### Reproduce the Tested Workload

Start the isolated test backend before running:

```powershell
.\run-dispatch-stress.ps1 `
  -Orders 300 `
  -Riders 100 `
  -Customers 30 `
  -Restaurants 5 `
  -Workers 30 `
  -Timeout 180
```

The stress runner creates actors, sends rider heartbeats, creates orders,
processes signed payments, accepts offers, completes deliveries, and audits
the resulting database state.

### Verified Stress Report

```text
==========================================
     TOMATO AI DISPATCH STRESS REPORT
==========================================
Requested orders                 : 300
Created orders                   : 300
Successful payments              : 300
Restaurant acceptances           : 300
READY orders                     : 300
Accepted assignments             : 300
Picked up orders                 : 300
Delivered orders                 : 300
Uncompleted orders               : 0
Unique riders used               : 71
Peak observed assignments        : 64
Remaining active assignments     : 0
Duplicate assignments            : 0
Observed capacity violations     : 0
Successful heartbeats            : 449
Offer polls                      : 1995
Offer conflicts                  : 0
Failures                         : 0
Duration                         : 17.44 seconds
Delivery throughput              : 17.21 orders/sec
Delivery success rate            : 100.00%
==========================================
DISPATCH STRESS TEST PASSED
==========================================
```

<details>

<summary><strong>Detailed Latency Measurements</strong></summary>

<br/>

| Percentile | READY to Assignment | READY to Delivery |
|:---|---:|---:|
| Average | 5,715.40 ms | 7,777.27 ms |
| P50 | 5,872 ms | 7,916 ms |
| P95 | 8,998 ms | 11,036 ms |
| P99 | 9,274 ms | 11,317 ms |
| Maximum | 9,329 ms | 11,386 ms |

These synthetic completion measurements exclude real-world travel time.

</details>

<details>

<summary><strong>Database Consistency Audit — All Checks Passed</strong></summary>

<br/>

| Verified Invariant | Result |
|:---|---:|
| Unique order IDs | 300 |
| Successful payment events | 300 |
| Accepted rider offers | 300 |
| Delivered orders | 300 |
| Completed dispatch jobs | 300 |
| Duplicate accepted assignments | 0 |
| Orders without matching accepted offers | 0 |
| Offers accepted after expiration | 0 |
| Remaining pending rider offers | 0 |
| Unfinished dispatch jobs | 0 |
| Remaining occupied rider slots | 0 |
| Final rider capacity violations | 0 |
| Orders accepted before payment | 0 |
| Invalid order lifecycle timestamps | 0 |
| Overlapping historical rider assignments | 0 |
| Orders assigned outside the test rider pool | 0 |

```text
DISPATCH STRESS AND DATABASE AUDIT PASSED
```

</details>

---

## Security

| Security Mechanism | Purpose |
|:---|:---|
| JWT HS256 | Signed authentication tokens |
| BCrypt | Password protection |
| Role-based access control | Restricted actor operations |
| Ownership validation | Prevent unauthorized resource access |
| Input validation | Reject invalid requests |
| Idempotency keys | Prevent duplicate order creation |
| Webhook signatures | Verify payment event authenticity |
| Replay protection | Prevent repeated payment effects |
| Database transactions | Maintain business-state consistency |
| Rate limiting | Mitigate excessive API requests |
| Feature flags | Control test and demo functionality |

### Credential Management

Production credentials must be supplied through environment variables
or a secure hosting configuration.

Never commit:

- Production API keys.
- Production JWT signing secrets.
- Private keys.
- Environment files containing secrets.
- Production database credentials.
- Sensitive application logs.

The repository contains public development and automated test
configuration.

The evaluation actor provisioning endpoint must remain disabled in
ordinary non-evaluation environments.

---

## Project Structure

<details open>

<summary><strong>Repository Layout</strong></summary>

<br/>

```text
Tomato_live/
│
├── docs/
│   ├── animations/
│   │   ├── banner.svg
│   │   └── project-showcase.gif
│   └── screenshots/
│
├── frontend/
│   ├── src/
│   │   ├── api/
│   │   ├── components/
│   │   ├── pages/
│   │   └── test/
│   ├── package.json
│   └── vite.config.js
│
├── src/
│   ├── main/
│   │   ├── java/Tomato_live/
│   │   │   ├── account/
│   │   │   ├── admin/
│   │   │   ├── ai/
│   │   │   ├── auth/
│   │   │   ├── common/
│   │   │   ├── customer/
│   │   │   ├── demo/
│   │   │   ├── dispatch/
│   │   │   ├── eval/
│   │   │   ├── kitchen/
│   │   │   ├── notification/
│   │   │   ├── operations/
│   │   │   ├── order/
│   │   │   ├── payment/
│   │   │   ├── ratelimit/
│   │   │   ├── realtime/
│   │   │   ├── restaurant/
│   │   │   ├── rewards/
│   │   │   ├── rider/
│   │   │   ├── security/
│   │   │   ├── simulation/
│   │   │   ├── support/
│   │   │   ├── tracking/
│   │   │   ├── user/
│   │   │   └── wallet/
│   │   │
│   │   └── resources/
│   │       ├── db/migration/
│   │       ├── application.properties
│   │       ├── application-test.properties
│   │       └── application-multi-restaurant.properties
│   │
│   └── test/
│       └── java/Tomato_live/
│
├── docker-compose.yml
├── docker-compose.test.yml
├── run-tests.ps1
├── run-coverage.ps1
├── run-load-tests.ps1
├── run-dispatch-resilience-tests.ps1
├── run-dispatch-stress.ps1
├── pom.xml
├── mvnw
├── mvnw.cmd
├── README.md
└── ARCHITECTURE.md
```

</details>

---

## Engineering Decisions

<details>

<summary><strong>Why a Modular Monolith Instead of Microservices?</strong></summary>

<br/>

A modular monolith provides clear feature boundaries while reducing
deployment complexity, distributed transaction overhead, and infrastructure
requirements.

The design allows individual modules to evolve independently while retaining
a single deployable backend.

</details>

<details>

<summary><strong>Why PostgreSQL and Redis Together?</strong></summary>

<br/>

PostgreSQL stores durable and authoritative business state.

Redis supports frequently changing rider locations, geospatial discovery,
realtime events, and operational data.

This separates transactional consistency requirements from high-frequency
location and cache workloads.

</details>

<details>

<summary><strong>Why Asynchronous Dispatch?</strong></summary>

<br/>

Dispatching riders inside an HTTP request would increase response latency
and couple delivery scheduling to individual client requests.

Persistent dispatch jobs decouple order status updates from rider
selection, retries, offer expiration, and assignment processing.

</details>

<details>

<summary><strong>Why Server-Sent Events?</strong></summary>

<br/>

Customer delivery tracking primarily requires server-to-client updates.

SSE provides continuous HTTP-based event delivery without requiring a
bidirectional communication protocol for the tracking workflow.

</details>

<details>

<summary><strong>How Does the System Prevent Double Assignment?</strong></summary>

<br/>

The dispatch and acceptance workflow uses transactional database operations,
assignment-state validation, and rider capacity checks.

Concurrency tests and a post-stress database audit verify the relevant
assignment invariants under the tested workloads.

Detailed implementation mechanisms are documented in ARCHITECTURE.md.

</details>

---

## Limitations

- The demo payment provider is a mock implementation.
- Autonomous rider motion is simulated.
- ETA estimates are not backed by a complete commercial road-routing and
  live-traffic engine.
- Demo OTP verification is not an external production OTP delivery service.
- Local stress-test results do not guarantee identical cloud performance.
- External AI availability depends on provider credentials and configuration.
- Voice options depend on browser and operating-system support.
- The frontend build reports a large JavaScript bundle warning, although
  production compilation succeeds.
- Production availability and deployed API behavior require live verification.

---

## Future Improvements

- Real-world payment gateway integration.
- Road-network and live-traffic ETA estimation.
- Production OTP delivery infrastructure.
- Advanced multi-stop route optimization.
- Distributed workload and failure-recovery testing.
- Horizontal scaling.
- Distributed tracing and enhanced observability.
- Automated CI/CD.
- Frontend code splitting.
- More comprehensive AI response evaluation.

---

## Author

<div align="center">

### Nishu Gupta

**Computational Mathematics and Data Science**

National Institute of Technology, Rourkela

Java Backend Development · Full-Stack Engineering · System Design

<br/>

![Java](https://img.shields.io/badge/Java-Backend_Development-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring](https://img.shields.io/badge/Spring-Backend_Engineering-6DB33F?style=for-the-badge&logo=spring&logoColor=white)
![Database](https://img.shields.io/badge/Focus-Database_and_Concurrency-4169E1?style=for-the-badge)

</div>

---

<div align="center">

### Tomato Live

**Software Engineer (Backend)**

Tomato Live demonstrates asynchronous dispatch, transactional correctness,
live delivery tracking, secure payments, and data-grounded AI assistance
through a complete, independently testable backend system.

<br/>

![Verified Local Tests](https://img.shields.io/badge/Verified_Local_Tests-683-22C55E?style=for-the-badge)
![Stress Test](https://img.shields.io/badge/Stress_Test-300_Orders_Delivered-22C55E?style=for-the-badge)
![Assignment Safety](https://img.shields.io/badge/Observed_Duplicate_Assignments-Zero-22C55E?style=for-the-badge)

<br/>

<img src="./docs/animations/banner.svg" width="100%" alt="Tomato Live"/>

<br/>

[Back to Top](#)

</div>

## Delivery Confirmation Timeout

Tomato Live prevents simulated riders from remaining indefinitely
occupied when customers do not confirm an arrived delivery.

- A 10-minute OTP confirmation window begins when the rider arrives.
- The tracking page, order history and OTP dialog display a countdown.
- Successful OTP verification completes the delivery.
- Unconfirmed deliveries are automatically cancelled with the reason
  `CUSTOMER_UNAVAILABLE`.
- The simulated payment remains `SUCCEEDED`; no refund is issued.
- Rider capacity is released transactionally.
- Standard cancellation and evaluation workflows remain separate.

### Verification Results

| Verification | Result |
|---|---|
| Backend regression tests | 612 passed, 1 skipped |
| Frontend regression tests | 70 passed |
| Automatic delivery timeout | Passed |
| Timeout database audit | 8/8 passed |
| Normal OTP confirmation | Passed |
| Rider capacity release | Passed |
| No simulated payment refund | Passed |

The timeout feature was verified locally using a full
10-minute confirmation window.

## Test Account Access

### Live Application

- Live demo: https://tomato-live-yljp.onrender.com
- API documentation: https://tomato-live-yljp.onrender.com/docs

Customers can register a new account through the application
and test the complete simulated ordering and delivery workflow.

Role-specific API test actors can be provisioned through
POST /api/eval/actors when evaluation mode is enabled.
The endpoint returns actor-specific authentication tokens.

### Local Demo Accounts

| Role | Email |
|---|---|
| Admin | admin@tomato.invalid |
| Restaurant | demo-restaurant-pizza-planet@tomato.invalid |
| Rider | demo-rider-001@tomato.invalid |

Local account passwords are configured during local account
provisioning. Privileged production credentials are intentionally
not published in the public repository.

All payment transactions and autonomous rider movements are
simulated for demonstration and testing purposes.

## AI Usage Log

AI-assisted development was used transparently throughout
the project.

| AI Tool | Usage | Verification |
|---|---|---|
| ChatGPT | Architecture design assistance and technical discussions | Architecture and implementation review |
| ChatGPT | Backend implementation and concurrency debugging | Automated tests and database integrity checks |
| ChatGPT | React UI development and responsive layout refinement | Frontend tests and browser verification |
| ChatGPT | Test scenario design and troubleshooting | Local stress tests and live integration tests |
| ChatGPT | Docker deployment and configuration troubleshooting | Live deployment and application health checks |
| ChatGPT | README and architecture documentation assistance | Technical documentation review |
| Google Gemini API | Runtime customer support using grounded backend tools | Live tool-calling and order-data verification |

AI-generated suggestions and code were reviewed, integrated,
tested, and refined during development. Reported performance
metrics are based on executed tests rather than AI estimates.
