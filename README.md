# Smart College Helpdesk — Queue Management System

A Java Swing desktop simulation demonstrating **multithreading**, **mutual exclusion**, **semaphore signalling**, **per-request coordination**, and a **bounded FIFO waiting queue** — implemented as an Operating Systems mini-project.

---

## Quick Start

```bat
# From the SmartCollegeHelpdesk\ directory:
run.bat
```

Or compile and run manually:
```bat
javac --release 17 -encoding UTF-8 -d out -sourcepath src src\helpdesk\Main.java src\helpdesk\model\*.java src\helpdesk\core\*.java src\helpdesk\ui\*.java
java -cp out helpdesk.Main
```

---

## Project Structure

```
SmartCollegeHelpdesk/
├── src/helpdesk/
│   ├── Main.java                      <- entry point
│   ├── model/
│   │   ├── Request.java               <- domain object + CountDownLatches
│   │   ├── RequestType.java           <- 5 request categories
│   │   └── RequestStatus.java         <- WAITING / SERVING / COMPLETED / REJECTED
│   ├── core/
│   │   ├── HelpdeskController.java    <- synchronization hub (lock + semaphore)
│   │   ├── AssistantWorker.java       <- single assistant thread
│   │   ├── StudentWorker.java         <- per-student thread
│   │   ├── UiEvent.java               <- immutable events + factory methods
│   │   └── HelpdeskSyncTest.java      <- console-only integration test
│   └── ui/
│       ├── HelpdeskFrame.java         <- root frame + EDT timer
│       ├── DashboardPanel.java        <- Screen A: chairs, counters, feed
│       ├── SyncMonitorPanel.java      <- Screen B: live lock/semaphore view
│       └── HistoryPanel.java          <- Screen C: sortable request table
├── docs/
│   └── PROJECT_PLAN.md
├── run.bat                            <- one-click build and launch
└── README.md
```

---

## Synchronization Summary

| Primitive | Role |
|-----------|------|
| `ReentrantLock queueLock` | Mutex protecting the ArrayDeque — capacity check and insertion are one atomic section |
| `Semaphore waitingRequests` | Counts accepted-but-not-yet-served requests; assistant blocks on acquire() with zero CPU spin |
| `CountDownLatch calledSignal` | Per-request; unblocks the specific student whose request was dequeued |
| `CountDownLatch completedSignal` | Per-request; prevents the assistant from taking the next request before the student finishes |

---

## Console Test (no GUI)

```bat
java -cp out helpdesk.core.HelpdeskSyncTest
```

Demonstrates all five invariants: bounded queue, 1-serving + 3-waiting, rejections, FIFO order, and assistant blocking.

---

## Technology

- Java 17 (OpenJDK)
- Java Swing (dark theme, no external libraries)
- java.util.concurrent: ReentrantLock, Semaphore, CountDownLatch, LinkedBlockingQueue, AtomicInteger
