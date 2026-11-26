# Smart College Helpdesk — Project Plan

**OS Mini-Project | Java 17 | Java Swing | 3-member team**

---

## Overview

A desktop simulation of a college helpdesk with one assistant and three waiting chairs. Students submit requests (Marks Correction, Exam Registration, Attendance, Fees, Certificate). The assistant serves one student at a time; up to three others may wait. Additional arrivals are rejected if all waiting chairs are full.

---

## Synchronization Algorithm

### Shared objects
- `ArrayDeque<Request> waitingQueue` — FIFO waiting queue
- `MAX_WAITING = 3` — maximum waiting students
- `ReentrantLock queueLock` — mutex protecting the queue
- `Semaphore waitingRequests = new Semaphore(0)` — signals the assistant

### Student arrival flow
1. Create a Request (ID, name, type, arrival time, two CountDownLatches).
2. Acquire `queueLock`.
3. If `queue.size() < 3`: add to queue; else reject.
4. Release `queueLock`.
5. If accepted: `waitingRequests.release()`.
6. `request.awaitCalled()` — block until the assistant signals this student.
7. Simulate service: `Thread.sleep(duration)`.
8. `controller.completeCurrentRequest()` + `request.markCompleted()`.
9. If rejected: `request.markRejected()` and exit.

### Assistant flow
1. `waitingRequests.acquire()` — blocks if no permits (zero CPU spin).
2. Acquire `queueLock` → `waitingQueue.pollFirst()` → release lock.
3. Set `currentRequest`, `assistantStatus = "SERVING"`.
4. `request.markCalled()` → counts down `calledSignal` → student unblocks.
5. `request.awaitCompleted()` → blocks until student finishes service.
6. Loop back to step 1.

### Correctness rules
- Capacity check and insertion in one critical section.
- Semaphore and UI events always published outside the lock.
- Per-request latches ensure only the correct student is unblocked.
- `try/finally` on every lock acquisition.
- Graceful shutdown: `running = false` + one extra semaphore permit.

---

## Task Allocation

| Member | Responsibility |
|--------|---------------|
| Member 1 | Request model (Request, RequestType, RequestStatus), StudentWorker, per-request latches |
| Member 2 | HelpdeskController (lock + semaphore), AssistantWorker, shutdown, HelpdeskSyncTest |
| Member 3 | Swing UI (HelpdeskFrame, DashboardPanel, SyncMonitorPanel, HistoryPanel), EDT event bridge |

---

## Implementation Phases

1. Agree on queue rules and thread lifecycle.
2. Create model classes and compile.
3. Implement bounded queue and lock.
4. Add semaphore and AssistantWorker.
5. Add StudentWorker and per-request latches.
6. Test backend from HelpdeskSyncTest (console).
7. Add UiEvent bridge.
8. Build Swing dashboard.
9. Add SyncMonitor and History panels.
10. Test concurrency, full queue, FIFO, reset, shutdown.

---

## Test Cases

| # | Scenario | Expected |
|---|----------|----------|
| 1 | No students | Assistant SLEEPING, semaphore=0 |
| 2 | One student | Assistant wakes, serves, returns to SLEEPING |
| 3 | Busy + 3 arrivals | All 3 chairs occupied |
| 4 | 4th arrival while full | REJECTED; queue unchanged |
| 5 | Simultaneous burst | Never > 3 in queue |
| 6 | FIFO order | Served in submission order |
| 7 | Service completion | Next waiting student served |
| 8 | Queue empties | Assistant blocks again |
| 9 | Reset/Shutdown | All threads exit cleanly |
| 10 | GUI responsiveness | UI remains interactive during bursts |

---

## Demonstration Sequence

1. Launch — show assistant waiting (SLEEPING).
2. Add one student — show wake-up and service.
3. While serving — add three students (chairs fill).
4. Add another — show rejection.
5. Service ends — next student served (FIFO).
6. Queue empties — assistant sleeps again.
7. Open Sync Monitor — explain lock, semaphore, latches live.
