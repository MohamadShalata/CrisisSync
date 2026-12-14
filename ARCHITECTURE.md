# CrisisSync — System Architecture & Design Documentation (Group G2)

## 1. Engineering Team, Scrum Roles & Repository
- **Group:** G2
- **GitHub Repository:** `https://github.com/MohamadShalata/CrisisSync.git`

| Student Name | ID | Braude Email | Scrum Role | Primary Architectural & Prototype Responsibility |
| :--- | :---: | :--- | :--- | :--- |
| **Amir Sanallah** | 212716773 | `Amir.Sanallah@e.braude.ac.il` | Product Owner | Layered Package Diagram, ECB Architecture & Class Diagram, OCSF `CrisisSyncServer` & System Integration |
| **Kamal Hamdony** | 324833516 | `Kamal.Hamdony@e.braude.ac.il` | Scrum Master | Sprint Backlog Management, ECB Class & Sequence Diagrams, Strategy/Adapter Design Patterns & Concurrency QA |
| **Mohamad Shalata** | 326564846 | `Mohamad.Shalata@e.braude.ac.il` | Developer (Team) | UML Activity Diagrams, MySQL `crisissync_proto` Schema, JDBC DAO Layer (`JdbcResourceDAO`) & Atomic Locking |
| **Bar Nahman** | 207851213 | `Bar.Nahman@e.braude.ac.il` | Developer (Team) | UML Activity & Sequence Diagrams, JavaFX Client/Server Monitor Views & Real-Time OCSF Server Push Sync |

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

![Activity Diagram 1 — Resource Package Allocation & Task Completion](diagrams/activity_allocation.png)

- **Activity Diagram 2 — SLA Report Generation and Viewing:**

![Activity Diagram 2 — On-Demand SLA Report Generation](diagrams/activity_SLA_report.png)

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

### 4.3 Distributed Prototype Race Condition Prevention & Real-Time OCSF Sync
To demonstrate 100% double-booking prevention across **4 networked workstations (`1 Server + 3 Clients`)** on BellSoft Liberica Full JDK 25 LTS (`G2_Prototype_Server.jar` and `G2_Prototype_Client.jar`), the prototype enforces a strict database-centric concurrency protocol:

1. **Exclusive Server-Side Persistence:** Only `crisissync-server` holds MySQL credentials (`DBConnectionManager`) and executes SQL via `JdbcResourceDAO` behind `LogisticsController` and `CrisisSyncServer`. Clients (`crisissync-client`) contain zero JDBC drivers or SQL logic and communicate strictly over TCP/IP using `braude-ocsf-plus` `MessageEnvelope` requests.
2. **Atomic Optimistic Locking with State Guards (`version` Column):**
   - Every `Equipment` row carries a monotonically increasing `version` integer (`DEFAULT 1`). When a client workstation stages an edit, it submits its observed `expectedVersion` inside `UpdateEquipmentRequest`.
   - **Reservation Guard (`TO 'Reserved'`):** `JdbcResourceDAO.updateEquipmentWithLock(...)` executes a single atomic SQL statement in MySQL:
     ```sql
     UPDATE Equipment
     SET status = 'Reserved', current_station_id = ?, last_status_update = NOW(), version = version + 1
     WHERE equipment_id = ? AND status = 'Available' AND version = ?
     ```
     Because InnoDB acquires an exclusive row-level write lock during `UPDATE` predicate evaluation, when three workstations simultaneously attempt to reserve Equipment `#101` (`Available`, `version = 1`) for Stations `2`, `3`, and `4`, **at most one** statement matches `version = 1 AND status = 'Available'` (`executeUpdate() == 1`) and advances `version` to `2`. The remaining concurrent requests—as well as any attempt to reserve an `OutOfService` or already-`Reserved` item—match `0` rows (`executeUpdate() == 0`) with zero partial or lost updates.
   - **Operational & Maintenance Transitions (`TO 'Available'` or `'OutOfService'`):** Valid release, station transfer, failure, and maintenance-restoration updates enforce `WHERE equipment_id = ? AND version = ?` while incrementing `version = version + 1` and setting `last_status_update = NOW()`, allowing all valid lifecycle transitions while still preventing lost concurrent updates.
3. **Zero-Polling OCSF Server Push & Deterministic Conflict Resynchronization:**
   - Immediately upon a winning `UPDATE` (`1` row affected), `CrisisSyncServer` reads the committed row and broadcasts `MessageEnvelope.push(CrisisAction.EQUIPMENT_UPDATED, updatedDto)` across all active sessions (`ClientSessionManager.broadcast`), updating all connected JavaFX `TableView` screens automatically in `< 1.0 s`.
   - When a concurrent client loses the lock (`0` rows affected), `CrisisSyncServer` logs `[CONFLICT BLOCKED]` on the live `ServerMonitorController` audit console, pushes the authoritative `EquipmentDTO` directly to the blocked client, and replies with `ResponseStatus.CONFLICT`, triggering a clear `Conflict Alert` modal while ensuring all 3 client screens converge to the exact MySQL state.
4. **Bridging to Full-System Multi-Resource Packages (Assignment 3):** While single-row atomic `UPDATE ... WHERE version = ?` eliminates race conditions for individual equipment items without holding multi-statement locks, reserving a heterogeneous `ResourcePackage` (1 `FieldCommander` + `Personnel` + `Equipment`) across multiple tables in Phase 1 / Assignment 3 wraps the check-and-reserve sequence in an explicit JDBC transaction (`conn.setAutoCommit(false)`) using `SELECT ... FOR UPDATE` (`lockAndReservePackage`) with all-or-nothing `commit()` / `rollback()`.

---

## 5. Edge-Case Architectural Critique (AI Audit & Improvements)

An architectural edge-case audit of the distributed concurrency, network messaging, and reporting flows identified five critical failure modes and established concrete mitigations across the codebase and design model:

1. **Race Between `CONFLICT` Response and OCSF Broadcast Arrival:**
   - *Risk:* Under multi-threaded OCSF request handling, a losing client thread (`executeUpdate() == 0`) can return its `CONFLICT` reply milliseconds *before* the winning thread completes its `SELECT` + `broadcast(EQUIPMENT_UPDATED)` cycle. If the losing client refreshed its edit form solely from its local table at conflict receipt time, it would temporarily re-read stale `version = 1` values.
   - *Mitigation:* Upon `updatedRows == 0`, `CrisisSyncServer` queries the authoritative `Equipment` row from MySQL and pushes `EQUIPMENT_UPDATED` directly onto the blocked client's FIFO `ObjectOutputStream` *before* returning `MessageEnvelope.conflict(...)`, guaranteeing the client table and form synchronize to the winning DB version before the `Conflict Alert` is dismissed.
2. **Background Server Push Overwriting In-Progress User Edits vs. Stale Observer Snapshots:**
   - *Risk:* If a background push always resets the edit form, a user typing a new station ID has their input wiped mid-action; conversely, if a push never refreshes the selected snapshot on an idle screen, a user who selected a row earlier without editing it would later submit an outdated `expectedVersion`.
   - *Mitigation:* `EquipmentController` distinguishes clean vs. dirty edit forms (`isFormDirty()`). Idle observer screens automatically advance both their `TableView` row and selected snapshot on push, whereas actively modified forms update the live `TableView` immediately while preserving the user's staged snapshot so concurrent edits undergo explicit optimistic-lock verification rather than silent overwrites.
3. **Multi-Resource Lock-Ordering Deadlocks & Partial Reservations (`REQ-02`, `REQ-03`, `REQ-08`):**
   - *Risk:* If Dispatcher A requests resources `[105, 101]` while Dispatcher B concurrently requests `[101, 105]` using row-level `SELECT ... FOR UPDATE`, acquiring locks in request order can cause a circular MySQL InnoDB deadlock, and naive sequential updates without explicit transaction control risk leaving `101` stuck in `Reserved` when `105` fails.
   - *Mitigation:* `JdbcResourceDAO.lockAndReservePackage(...)` runs inside `DBConnectionManager.beginTransaction(conn)` (`autoCommit = false`), sorts all candidate `resourceId` values in strictly ascending order before locking, and executes `DBConnectionManager.rollback(conn)` if any single resource is not `Available` (or if `ResourcePackage.hasExactlyOneCommander()` fails). For automatic allocation, `ResourceAllocationController` adds contended IDs to `excludedIds` and retries `AllocationStrategy.selectCandidatePackage(...)` for at most **2 fallback attempts** within the `1.5 s` SLA (`REQ-05`).
4. **Preserving Mid-Task `OutOfService` Status Upon Task Completion (`REQ-04`):**
   - *Risk:* A bulk `UPDATE Equipment SET status = 'Available' WHERE task_id = ?` executed when a Field Commander completes a task would accidentally mark broken equipment (reported faulty mid-task by Field Crew) back as `Available` for dispatch.
   - *Mitigation:* Resource release (`releaseOperationalResources`) transitions only resources currently in `status = 'Reserved'` back to `'Available'`, strictly preserving `OutOfService` items until a Logistics Officer explicitly restores them after maintenance.
5. **SLA Report Query Timeouts (`REQ-14`, `REQ-15`) & Abrupt Socket Drops:**
   - *Risk:* Large historical aggregations or locked tables during an on-demand monthly SLA report query could exceed the `5.0 s` threshold and freeze the JavaFX UI thread, while abrupt client crashes/Wi-Fi drops close the underlying TCP socket before `clientDisconnected` runs (causing `client.getInetAddress()` to return `null`).
   - *Mitigation:* Report generation executes asynchronously off the JavaFX Application Thread with `PreparedStatement.setQueryTimeout(5)` on the server and a `5.0 s` client timer (`AdminReportClientController`), rendering a non-blocking timeout or empty-period state within `< 500 ms` with immediate retry capability. On the network layer, `CrisisSyncServer` caches client IP/hostname metadata at `onClientConnected` time and `ClientSessionManager` neutralizes broken sockets on `IOException`, ensuring `ServerMonitorController` transitions dropped workstations cleanly to `DISCONNECTED` and back to `CONNECTED` upon reconnection.