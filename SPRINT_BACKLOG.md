# CrisisSync — Sprint Backlog & Scrum Plan (Group G2)

## 1. Team Details & Scrum Roles
- **Group Number:** G2
- **Repository:** `CrisisSync` ([GitHub](https://github.com/MohamadShalata/CrisisSync.git))
- **Submission Deadline:** Thursday, December 17, 2026 (08:30)

| Student Name | ID | Braude Email | Scrum Role | Primary Responsibility |
| :--- | :---: | :--- | :--- | :--- |
| **Amir Sanallah** | 212716773 | Amir.Sanallah@e.braude.ac.il | Product Owner | Layered Package Diagram, ECB Architecture & Class Diagram, OCSF `CrisisSyncServer` & System Integration |
| **Kamal Hamdony** | 324833516 | Kamal.Hamdony@e.braude.ac.il | Scrum Master | Sprint Backlog Management, ECB Class & Sequence Diagrams, Strategy/Adapter Design Patterns & Concurrency QA |
| **Mohamad Shalata** | 326564846 | Mohamad.Shalata@e.braude.ac.il | Developer (Team) | UML Activity Diagrams, MySQL `crisissync_proto` Schema, JDBC DAO (`JdbcResourceDAO`) & Transactional Row Locking (`SELECT ... FOR UPDATE` + `version`) |
| **Bar Nahman** | 207851213 | Bar.Nahman@e.braude.ac.il | Developer (Team) | UML Activity & Sequence Diagrams, JavaFX Client/Server Monitor Views & Real-Time OCSF Server Push Sync |

---

## 2. Product Backlog (Derived from `REQUIREMENTS.md`)

| Backlog ID | Feature / Deliverable | Mapped Reqs | Priority | Est. Effort |
| :--- | :--- | :---: | :---: | :---: |
| **PB-01** | Layered Package Diagram (`client`, `common`, `server`, `javafx`, `braude-ocsf-plus`, `jdbc`) | Arch Constraints | High | 3h |
| **PB-02** | Activity Diagrams (Resource Package Allocation & Task Completion; SLA Report) | REQ-01..06, REQ-11..15 | High | 7h |
| **PB-03** | ECB Architecture & Full Class Diagram + Non-Singleton Design Patterns (Strategy & Adapter) | REQ-01..16 | High | 10h |
| **PB-04** | ECB Sequence Diagrams (`<<create>>`, `alt`, `loop`) & Cross-Diagram Refinement | REQ-02..09, REQ-12..16 | High | 6h |
| **PB-05** | MySQL Schema Setup (`Equipment` Table), JDBC Persistence & Transactional Pessimistic Locking (`SELECT ... FOR UPDATE` + `version` check) | REQ-01, REQ-02, REQ-05, REQ-08 | High | 8h |
| **PB-06** | OCSF Server (`CrisisSyncServer` & `LogisticsController`) with Atomic Reservation & Conflict Resynchronization | REQ-02, REQ-03, REQ-05, REQ-08 | High | 6h |
| **PB-07** | JavaFX Desktop UI (Client & Server Monitor) & OCSF Client (`CrisisClientService`) | REQ-07, REQ-10, REQ-14, REQ-15 | High | 8h |
| **PB-08** | Real-Time OCSF Server Push Broadcast Across Connected Clients | REQ-06, REQ-07, REQ-15 | High | 4h |
| **PB-09** | Multi-Workstation Testing (4 PCs), `ARCHITECTURE.md`, `G2_Assignment2.vpp` & Final ZIP | Prototype & Submission Spec | High | 6h |
| **PB-10** | User Authentication, Role-Based Access Control & Initial Data Loader Utility *(Phase 1 / Assignment 3)* | UC: Log In, Manage Users, Load Initial Data | Medium | 6h |
| **PB-11** | Emergency Event Management, Task Dependency Tree (DAG) Cycle Validation & Multi-Resource Package Allocation with Fallback *(Assignment 3)* | REQ-02, REQ-03; UC: Create/Cancel Event, Create Task, Validate DAG | High | 8h |
| **PB-12** | Task Completion, Resource Release, Dependent Promotion & Cascade Cancellation *(Assignment 3)* | REQ-04, REQ-09 | High | 8h |
| **PB-13** | Field Crew Readiness, Real-Time Equipment Failure & Replacement Allocation *(Assignment 3)* | UC: Shift Start, Report Failure, Replace Equipment | Medium | 5h |
| **PB-14** | Event Closure & External National Billing Settlement Adapter (Mock/Stub) *(Assignment 3)* | UC: Close Event, Settle Event Costs | Medium | 6h |
| **PB-15** | Monthly Scheduled & On-Demand Reports (SLA Time Adherence & Resource Utilization) *(Assignment 3)* | REQ-11..16 | High | 8h |
| **PB-16** | Read-Only Event History & Full System Audit Log Viewer *(Assignment 3)* | REQ-04; UC: View Event History | Medium | 5h |

---

## 3. Assignment 2 Weekly Sprints Plan

### Sprint 1 (04.12 – 07.12): Activity & Package Diagrams, ECB Architecture Definition
- **Sprint Goal:** Establish unified naming conventions, finalize the Layered Package Diagram, define the ECB architecture boundaries, and draft both UML 2.5 Activity Diagrams.

| Task ID | Backlog Ref | Task Description | Owner | Est. Hours | Status |
| :--- | :---: | :--- | :--- | :---: | :---: |
| S1-T1 | PB-01 | Align team naming conventions (`SYSTEM_STORY.md`) & configure `.gitignore` | Amir | 2h | `Done` |
| S1-T2 | PB-01 | Model Layered Package Diagram (`diagrams/package_diagram.puml`) with unidirectional `<<import>>` | Amir | 3h | `Done` |
| S1-T3 | PB-03 | Define ECB architecture skeleton (`<<boundary>>`, `<<control>>`, `<<entity>>`) | Amir & Kamal | 3h | `Done` |
| S1-T4 | PB-02 | Model Activity Diagram 1: Resource Package Allocation & Task Completion | Mohamad & Bar | 4h | `Done` |
| S1-T5 | PB-02 | Model Activity Diagram 2: On-Demand SLA Report Generation & Viewing | Mohamad & Bar | 3h | `Done` |

---

### Sprint 2 (08.12 – 10.12): Complete ECB Class Diagram, Design Patterns & Sequence Diagrams
- **Sprint Goal:** Complete the full ECB Class Diagram with non-Singleton Design Patterns (Strategy & Adapter), and model ECB Sequence Diagrams verifying runtime method signatures and exception flows.

| Task ID | Backlog Ref | Task Description | Owner | Est. Hours | Status |
| :--- | :---: | :--- | :--- | :---: | :---: |
| S2-T1 | PB-03 | Complete ECB Class Diagram (attributes, operations, single-arrow inheritance rule) | Kamal | 5h | `Done` |
| S2-T2 | PB-03 | Integrate non-Singleton Design Patterns (Strategy & Adapter) with UML Note | Kamal | 3h | `Done` |
| S2-T3 | PB-04 | Model ECB Sequence Diagrams (`<<create>>`, `alt`, `loop`) & refine Class methods | Mohamad & Bar | 5h | `Carried over` |
| S2-T4 | PB-09 | Initialize `SPRINT_BACKLOG.md` and `ARCHITECTURE.md` documentation skeleton | Amir | 2h | `Done` |

---

### Sprint 3 (11.12 – 13.12): MySQL Setup, OCSF Server & Race Condition Prevention
- **Sprint Goal:** Close all carried-over UML modeling tasks, set up MySQL and the JDBC DAO layer, and implement the OCSF Server with transactional pessimistic locking to prevent race conditions.

| Task ID | Backlog Ref | Task Description | Owner | Est. Hours | Status |
| :--- | :---: | :--- | :--- | :---: | :---: |
| S3-T1 | PB-02, PB-03, PB-04 | Finalize carried-over Activity, ECB Class, Design Pattern & Sequence diagrams in `G2_Assignment2.vpp` | All Team | 6h | `Done` |
| S3-T2 | PB-05 | Create MySQL database (`crisissync_proto` + `Equipment` table) & JDBC DAO layer (`JdbcResourceDAO`) | Mohamad | 4h | `Done` |
| S3-T3 | PB-06 | Implement `CrisisSyncServer` & `LogisticsController` on top of `braude-ocsf-plus` | Amir | 4h | `Done` |
| S3-T4 | PB-05, PB-06 | Implement transactional pessimistic locking (`SELECT ... FOR UPDATE`), version check & rollback on conflict | Mohamad & Amir | 5h | `Done` |

---

### Sprint 4 (14.12 – 16.12): JavaFX UI, OCSF Broadcast, 4-Workstation Testing & Submission *(Current)*
- **Sprint Goal:** Deliver the working JavaFX Client and Server Monitor GUIs with real-time OCSF Broadcast updates, verify concurrent execution across 4 workstations, build standalone JARs, and submit Assignment 2.

| Task ID | Backlog Ref | Task Description | Owner | Est. Hours | Status |
| :--- | :---: | :--- | :--- | :---: | :---: |
| S4-T1 | PB-07 | Build JavaFX Client & Server Monitor GUIs (`ConnectionController`, `EquipmentController`, `ServerMonitorController`) & `CrisisClientService` | Bar | 6h | `Done` |
| S4-T2 | PB-08 | Implement OCSF Server Push Broadcast (`EQUIPMENT_UPDATED`) & conflict auto-sync across connected clients | Amir & Bar | 4h | `Done` |
| S4-T3 | PB-09 | Package standalone `G2_Prototype_Server.jar` & `G2_Prototype_Client.jar` and verify 4-workstation concurrency scenarios | All Team | 4h | `Done` |
| S4-T4 | PB-09 | Complete AI edge-case critique, finalize `ARCHITECTURE.md` & `SPRINT_BACKLOG.md`, and assemble Moodle ZIP | All Team | 3h | `Done` |