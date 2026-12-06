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
*(To be embedded upon Visual Paradigm export)*
- **Activity Diagram 1 — Resource Package Allocation & Task Completion:** `diagrams/activity_allocation.png`
- **Activity Diagram 2 — On-Demand SLA Report Generation:** `diagrams/activity_sla_report.png`
- **ECB Class Diagram (with Design Pattern):** `diagrams/class_diagram_ecb.png`
- **ECB Sequence Diagrams:** `diagrams/sequence_allocation_ecb.png`, `diagrams/sequence_sla_ecb.png`

---

## 4. ECB Component Responsibility & Design Pattern
*(To be completed once the ECB Class Diagram and non-Singleton Design Pattern are finalized)*

---

## 5. Edge-Case Architectural Critique (AI Audit & Improvements)
*(To be completed after running the edge-case audit on double-booking race conditions and report timeouts)*