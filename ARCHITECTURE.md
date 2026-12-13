# CrisisSync — System Architecture & Design Documentation (Group G2)

## 1. Engineering Team & Repository
- **Group:** G2
- **Members:**
    - Amir Sanallah (ID: 212716773) — `Amir.Sanallah@e.braude.ac.il`
    - Kamal Hamdony (ID: 324833516) — `Kamal.Hamdony@e.braude.ac.il`
    - Mohamad Shalata (ID: 326564846) — `Mohamad.Shalata@e.braude.ac.il`
    - Bar Nahman (ID: 207851213) — `Bar.Nahman@e.braude.ac.il`
- **GitHub Repository:** `https://github.com/MohamadShalata/CrisisSync.git`

---

## 2. Layered Package Architecture
CrisisSync follows a strict 3-Tier / Layered Client-Server architecture over LAN (TCP/IP) using `braude-ocsf-plus`, `JavaFX`, and `JDBC`:
- **Client Layer (`client.boundary`, `client.control`):** JavaFX desktop views communicate exclusively with client controllers extending `AbstractClient`. Zero direct access to server packages or the SQL database.
- **Shared Layer (`common.protocol`, `common.entity`):** Serialized request/response envelopes, Server Push broadcast events, domain entities, and enumerations.
- **Server & Persistence Layer (`server.boundary`, `server.control`, `server.dao`):** Server monitoring GUI, business controllers extending `AbstractServer`, and JDBC/ORM DAOs enforcing transactional pessimistic locking (`SELECT ... FOR UPDATE`).

![Package Diagram](diagrams/package_diagram.png)

### Architectural Design Decision Record (ADR)
- **Context:** A Dispatcher adds a predecessor dependency to a task in a live event, where cycles in the task dependency graph (DAG) must be prevented and concurrent resource reservations must avoid double-booking.
- **Decision:** Enforce DAG cycle detection and SQL pessimistic locking exclusively in `server.control` and `server.dao` rather than in `client.boundary`.
- **Consequences:** All workstations receive identical validation against the single SQL source of truth, race conditions are prevented atomically, and future Phase 2 Web/Mobile clients can reuse the exact same server logic without duplication.

---
## 3. UML 2.5 Behavioral & Structural Diagrams

- **Activity Diagram 1 — Resource Package Allocation & Task Completion:**

![Activity Diagram 1 — Resource Package Allocation & Task Completion](diagrams/activity_allocation.jpg)

- **Activity Diagram 2 — SLA Report Generation and Viewing:**

![Activity Diagram 2 — On-Demand SLA Report Generation](diagrams/activity_SLA_report.jpg)

- **ECB Class Diagram (with Design Pattern):**

![CrisisSync Full ECB Class Diagram](diagrams/class_diagram_ecb.png)

- **ECB Sequence Diagram 1 — Resource Allocation, Race Condition & Task Lifecycle:**

![ECB Sequence Diagram 1 — Resource Allocation & Race Condition](diagrams/sequence_allocation_ecb.png)

- **ECB Sequence Diagram 2 — SLA Report Generation & Viewing:**


![ECB Sequence Diagram 2 — SLA Report Generation & Viewing](diagrams/sequence_sla_ecb.png)






## 4. ECB Component Responsibility & Design Pattern

### 4.1 Entity-Control-Boundary (ECB) Separation of Concerns
CrisisSync enforces a strict Entity-Control-Boundary (ECB) architecture across both client and server tiers, avoiding a monolithic controller and ensuring zero `System` entities:

- **`<<boundary>>` (`client.boundary`, `server.boundary`):** JavaFX desktop views (`CrisisSyncClientApp`, `LoginScreen`, `DispatcherScreen`, `FieldCommanderScreen`, `FieldCrewScreen`, `LogisticsScreen`, `AdminReportScreen`, `CrisisSyncServerApp`, and `ServerMonitorScreen`). Boundaries interact **exclusively** with `<<control>>` classes and have zero direct dependencies on `common.entity`, `server.dao`, or `jdbc`.
- **`<<control>>` (`client.control`, `server.control`, `server.dao`):**
  - *Client Controllers:* `CrisisSyncClient` (extending OCSF `AbstractClient`) coordinates network messaging and Server Push routing alongside role-focused controllers (`AuthClientController`, `TaskAllocationClientController`, `FieldCommanderClientController`, `FieldCrewClientController`, `LogisticsClientController`, and `AdminReportClientController`).
  - *Server Controllers:* `CrisisSyncServer` (extending OCSF `AbstractServer`) routes client requests and broadcasts live updates (`sendToAllClients`) across focused domain controllers: `AuthController`, `TaskController` (DAG validation and task lifecycle), `ResourceAllocationController` (atomic locking and fallback allocation), `LogisticsController`, `BillingController`, and `ReportController` (scheduled and on-demand SLA/utilization reports).
  - *Persistence Layer (`server.dao`):* `DBConnectionManager` and four cohesive DAOs (`JdbcResourceDAO`, `TaskEventDAO`, `ReportAuditDAO`, `UserBillingDAO`) provide exclusive JDBC access to MySQL and manage explicit SQL transactions.
- **`<<entity>>` (`common.entity`, `common.protocol`):** Domain models (`User`, `Resource`, `Personnel`, `Equipment`, `EmergencyEvent`, `Task`, `ResourcePackage`, `AuditLogEntry`, `BillingRecord`, `Report`, `SLAReport`, `ResourceUtilizationReport`), closed enumerations (where `EquipmentStatus.OUT_OF_SERVICE` maps to `Broken`/under-maintenance items in SQL), and serializable `CrisisMessage` envelopes. The dual role of a Field Commander (active system user and allocatable personnel resource) is modeled via a `0..1 -- 0..1` association between `User` and `Personnel`.

### 4.2 Design Pattern: Strategy Pattern (Non-Singleton)
- **Location:** `server.control` — `ResourceAllocationController` holds an aggregation reference to the abstract `AllocationStrategy`, extended by concrete strategies (`ProximityAllocationStrategy` and `BalancedWorkloadAllocationStrategy`).
- **Requirement Served:** The CrisisSync specification requires automatic resource package allocation according to selectable criteria (such as geographic proximity) while enabling future criteria to be added with minimal code changes. Passing `excludedIds` into `selectCandidatePackage(...)` also cleanly supports up to **2 automatic fallback attempts** upon concurrent booking conflicts (`REQ-03`) without modifying core controller logic.
- **Additional Integration Pattern:** `BillingGatewayAdapter` under `BillingController` applies the **Adapter** pattern to isolate communication with the external *National Billing & Settlement System*, allowing deterministic mock approval (with a transaction token) and rejection testing.

## 5. Edge-Case Architectural Critique (AI Audit & Improvements)
*(To be completed after running the edge-case audit on double-booking race conditions and report timeouts)*