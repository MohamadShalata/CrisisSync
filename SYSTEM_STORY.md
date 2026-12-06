# CrisisSync — Emergency Response & Resource Management System

## 1. Background & Overview
A national rescue organization is replacing its legacy management systems with a unified distributed desktop system, **CrisisSync**, to coordinate emergency response operations requiring synchronization across professional personnel, engineering and medical equipment, budget/billing, and time.
The system manages **task dependency trees (DAGs)** and pushes real-time status updates across stations while multiple users operate concurrently without data collisions (**race conditions**).

## 2. User Roles & Permissions
The system supports five user roles, and every login requires a username and password:
- **System Administrator:** Manages user accounts and permissions, triggers the data-loading utility module, views event history, and generates/views administrative reports.
- **Logistics & Resources Officer:** Manages the equipment and personnel pool—updates equipment maintenance status (`Available` vs. `Broken`/under maintenance), transfers equipment between stations, and updates exceptional personnel availability (vacation, illness).
- **Dispatcher:** Opens and cancels events, builds task dependency trees, allocates resources (manually or automatically), monitors live events, and closes events against the external billing/settlement system.
- **Field Commander:** Views events and tasks for which they are designated as commander, and reports task completion.
- **Field Crew Member:** Reports shift start and readiness (`Available` / `Unavailable`), views assigned task details, and reports equipment faults from the field in real time.

## 3. Resource Pool
Every resource (personnel member or equipment item) is an atomic entity: at any given moment, it can be reserved for at most **one** task.
- **Personnel:** Each crew member has an ID, name, role, current location, and status (`Available`, `Reserved` for a task, `Unavailable`). Roles come from a closed list: Paramedic, Heavy Machinery Operator, Firefighter, HazMat Specialist, Rescuer, and Field Commander.
- **Equipment:** Equipment types come from a closed list: Ambulance, Fire Truck, Bulldozer, Decontamination Tent, and Generator. Each item has an ID, current location, and status (`Available`, `Reserved` for a task, `Broken`/under maintenance). A `Broken` item cannot be reserved. The Logistics Officer updates maintenance status and returns items to `Available`. If an item breaks mid-task, the crew member or Field Commander reports it, the item immediately becomes `Broken` (preserving `Broken` status on task release), and the Dispatcher must allocate a replacement item.
- **Dual Role of Field Commander:** A Field Commander is both an active system user and a personnel resource. While reserved for a task, they continue operating in the system normally, but the system blocks concurrent reservation of that Field Commander for another task, and restricts them to viewing and closing only tasks where they are the designated commander.

## 4. Events & Task Dependency Trees (DAG)
- **Opening an Event:** A Dispatcher opens an event and defines its name, closed-list type (`Building Collapse`, `Fire`, `Traffic Accident`, `HazMat Leak`, `Natural Disaster`), and location. The opening timestamp is recorded automatically.
- **Tasks:** For each task, the Dispatcher defines a name, estimated duration, predecessor tasks, and a required resource package. Every resource package must include **exactly one** designated Field Commander responsible for the task (rejecting packages with zero or multiple Field Commanders).
- **Dependencies (DAG):** Event tasks form a **Directed Acyclic Graph (DAG)**—a task may depend on multiple predecessor tasks. Every addition or modification of a dependency is checked for cycles; any action that creates a cycle is rejected with a clear notification. Dependencies can be added or modified only while a task is in `Blocked` state (if no open predecessors remain after modification, it transitions to `Ready`). Dependencies are locked in `Ready`, `Active`, and terminal states. A task cannot reserve resources until all its predecessors are `Completed`.

## 5. Task Lifecycle States
At any moment, a task is in one of five states:
- **Blocked:** Waiting for predecessor tasks to complete. A task created with an open predecessor starts in `Blocked`; a task with no open predecessors starts directly in `Ready`.
- **Ready:** All predecessor tasks are `Completed` (transitioned automatically by the server). Ready to allocate a resource package.
- **Active:** The Dispatcher allocated the complete resource package in a single atomic transaction. If any requested resource is unavailable, allocation fails and the task remains in `Ready`.
- **Completed (Terminal):** The designated Field Commander reported completion. Assigned operational resources are immediately released back to `Available` (while preserving `Broken` status on faulty equipment), and the server promotes dependent tasks to `Ready` once all their predecessors are `Completed`.
- **Cancelled (Terminal):** The Dispatcher cancelled the task from any non-terminal state and released its resources. Direct and transitive dependent tasks not yet in a terminal state are also cancelled and their resources released after the Dispatcher confirms a prompt showing how many tasks will be cancelled.

## 6. Concurrency Control & Automatic Allocation
- **Preventing Double-Booking:** If two Dispatchers concurrently attempt to reserve the same resource (e.g., the same bulldozer for two different events), only one succeeds. The relational SQL database is the single source of truth. Reservation executes inside an atomic SQL transaction using **pessimistic locking** (e.g., `SELECT ... FOR UPDATE`), verifying all requested resources are `Available` and updating their statuses. All-or-nothing rollback applies on failure, leaving the task in `Ready` with zero partial reservations, and notifying the failed Dispatcher while refreshing their view.
- **Automatic Allocation:** In addition to manual allocation, a Dispatcher can request automatic allocation according to a selected criterion (such as geographic proximity to the event location), designed so new criteria can be added in the future. If a concurrent allocation claims the chosen resource first, the system automatically falls back to the next-best available alternative for up to **2 alternative attempts** without requiring Dispatcher re-submission or blocking other users, rolling back if no valid alternative is found.

## 7. Real-Time Event Status Screen
Each open event has a live status screen. Every task or resource state change is pushed immediately from the server to all relevant connected, authorized client screens via **Server Push** (no client polling). It displays:
- Event details: name, type, location, and elapsed time since opening.
- Progress indicator: completed tasks out of total tasks.
- Task tree and dependencies.
- For each task: state (with clear visual distinction), Field Commander, reserved resources, and elapsed execution time vs. estimated duration (visually highlighting overdue `Active` tasks).
  Dispatchers see live status screens for all open events and initiate actions from them; Field Commanders see live screens for events where they command at least one task and report completion of their tasks.

## 8. Event Closure, Billing Settlement & Audit Log
- **Event Cancellation:** A Dispatcher can cancel an open event at any stage (e.g., false alarm); non-terminal tasks move to `Cancelled`, their resources are released, and the event is marked cancelled with an automatic timestamp.
- **Event Closure & Settlement:** Only a Dispatcher can close an event, and only after all its tasks are in a terminal state (`Completed` or `Cancelled`):
    1. Calculate total operational costs (personnel active hours, engineering/medical equipment engine/operating hours, and consumables).
    2. Send a billing/reimbursement request to the external *National Billing & Settlement System* via an **Adapter** (mock/stub for testing both approval with a transaction token and rejection).
    3. On approval with a transaction token, record the approval in the database, close the event permanently, and record the closure timestamp automatically.
    4. On rejection, keep the event open and alert the Dispatcher.
- **Audit Log:** Records every task state transition, resource update, and event open/close/settle/cancel action with exact timestamp and acting user. The System Administrator can view, filter (by date range, event type, and state), and inspect events read-only (tasks, allocated resources, settlement approvals, and full timeline).

## 9. Reports
At the end of each calendar month (and on demand for a selected past calendar month by an authenticated System Administrator), the system generates administrative reports:
- **Resource Utilization Report:** Equipment and personnel utilization percentages (proportion of the month reserved), with graphical display and breakdown by equipment type and role.
- **SLA (Time Adherence) Report:** Average elapsed time from event opening to completion of the final task, grouped by emergency event type.
  Designed for extensibility so adding new reports in the future requires minimal development effort.

## 10. Architecture & Technical Constraints
- Desktop application (not Web) built in **Java** with **IntelliJ IDEA**, using a full layered architecture:
    - **Presentation:** **JavaFX** desktop GUI separated from business logic (separate views/screens for the five user roles plus server monitoring).
    - **Client-Server Communication:** Local area network (**LAN**) over **TCP/IP** using **OCSF** (`braude-ocsf-plus`), enabling concurrent operation across multiple workstations.
    - **Server Business Logic:** Task trees/DAGs, state machines, concurrency control, and allocation/reporting/billing logic.
    - **Persistence:** Relational **SQL** database with **JDBC/ORM** and transaction/locking support.
- Built around strong object-oriented design principles (SRP, loose coupling, high cohesion, extensibility, reuse) and appropriate design patterns, with clear documentation, testability, and full team comprehension for live defense/testing.