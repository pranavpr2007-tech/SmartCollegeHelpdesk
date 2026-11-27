package helpdesk.core;

import helpdesk.model.Request;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Central synchronization hub for the Smart College Helpdesk simulation.
 *
 * <p>Mediates every interaction between the many student-worker threads that
 * submit requests and the single assistant-worker thread that serves them.
 *
 * <h2>ReentrantLock — {@code queueLock}</h2>
 * <p>Guards every read and write of {@code waitingQueue}. Because
 * {@link ArrayDeque} is not thread-safe, all capacity checks and queue mutations
 * must occur inside a critical section bounded by {@code lock/unlock}.
 * {@code try/finally} guarantees the lock is always released even if an exception
 * is thrown. The capacity check and the insertion are performed together in the
 * same critical section so no two student threads can simultaneously observe an
 * apparently non-full queue and both enqueue a request past {@link #MAX_WAITING}.
 *
 * <h2>Semaphore — {@code waitingRequests}</h2>
 * <p>Counts only the requests that are accepted into {@code waitingQueue} and
 * still there — not the request currently being served. A student thread releases
 * one permit after a successful enqueue; the assistant thread acquires one permit
 * before each poll. This makes the assistant block cheaply (no busy-wait) when the
 * queue is empty. Semaphore acquire/release always happen <em>outside</em>
 * {@code queueLock} to prevent lock-order inversion.
 *
 * <h2>Bounded FIFO queue — {@code waitingQueue}</h2>
 * <p>An {@link ArrayDeque} whose length is capped at {@link #MAX_WAITING} = 3.
 * {@code addLast} / {@code pollFirst} maintain strict FIFO order.
 *
 * <h2>UI event queue — {@code uiEventQueue}</h2>
 * <p>A {@link LinkedBlockingQueue} used as a one-directional pipe from worker
 * threads to the Swing EDT. Workers call {@link #publishEvent(UiEvent)};
 * the EDT drains it via {@link #pollUiEvent()} on a {@code javax.swing.Timer}.
 * This keeps all Swing mutations on the EDT and all business logic off it.
 */
public final class HelpdeskController {

    // -------------------------------------------------------------------------
    // Constants
    // -------------------------------------------------------------------------

    /** Maximum number of requests that may wait in the queue simultaneously. */
    public static final int MAX_WAITING = 3;

    // -------------------------------------------------------------------------
    // Synchronization primitives
    // -------------------------------------------------------------------------

    /**
     * Mutex protecting {@code waitingQueue}. Every thread must hold this lock
     * before reading the size, adding, or polling. Acquired with {@code try/finally}.
     */
    private final ReentrantLock queueLock = new ReentrantLock();

    /**
     * Counts accepted requests sitting in {@code waitingQueue}.
     * Starts at 0. Released by student threads after a successful enqueue;
     * acquired by the assistant thread before each poll. Always operated
     * <em>outside</em> {@code queueLock}.
     */
    private final Semaphore waitingRequests = new Semaphore(0);

    // -------------------------------------------------------------------------
    // Queue and state
    // -------------------------------------------------------------------------

    /**
     * Bounded FIFO queue. All access guarded by {@code queueLock}.
     * Never exceeds {@link #MAX_WAITING} entries.
     */
    private final ArrayDeque<Request> waitingQueue = new ArrayDeque<>();

    /**
     * Thread-safe channel from worker threads to the Swing EDT.
     * Workers {@code offer}; the EDT {@code poll}s without blocking.
     */
    private final LinkedBlockingQueue<UiEvent> uiEventQueue = new LinkedBlockingQueue<>();

    /** Signals all workers to stop. {@code volatile} for cross-thread visibility. */
    private volatile boolean running = true;

    /**
     * The request currently being served. Written only inside the
     * {@code queueLock} critical section or by {@link #completeCurrentRequest()};
     * declared {@code volatile} so reads from other threads (e.g. the EDT for
     * display, or {@link StudentWorker} for the identity guard) are always fresh.
     */
    private volatile Request currentRequest;

    /** Human-readable assistant state: {@code "SLEEPING"}, {@code "IDLE"}, or {@code "SERVING"}. */
    private volatile String assistantStatus = "SLEEPING";

    /** Configurable base service duration in milliseconds (500–5000 ms). */
    private volatile int serviceDurationMillis = 2000;

    // -------------------------------------------------------------------------
    // Counters
    // -------------------------------------------------------------------------

    private final AtomicInteger totalArrivals  = new AtomicInteger(0);
    private final AtomicInteger acceptedCount  = new AtomicInteger(0);
    private final AtomicInteger rejectedCount  = new AtomicInteger(0);
    private final AtomicInteger completedCount = new AtomicInteger(0);

    // -------------------------------------------------------------------------
    // Activity history
    // -------------------------------------------------------------------------

    /**
     * Append-only log of event messages. Wrapped in
     * {@code Collections.synchronizedList}; iteration must use an explicit
     * {@code synchronized (activityHistory)} block.
     */
    private final List<String> activityHistory =
            Collections.synchronizedList(new ArrayList<>());

    // =========================================================================
    // Public API
    // =========================================================================

    /**
     * Attempts to enqueue a student help request.
     *
     * <p>The capacity check and insertion are performed in a single
     * {@code queueLock} critical section. The semaphore release and UI-event
     * publication happen <em>after</em> the lock is released.
     *
     * @param request the request to submit; must not be {@code null}
     * @return {@code true} if accepted; {@code false} if rejected (queue full)
     */
    public boolean submitRequest(Request request) {
        totalArrivals.incrementAndGet();

        boolean accepted;
        queueLock.lock();
        try {
            if (waitingQueue.size() < MAX_WAITING) {
                waitingQueue.addLast(request);
                acceptedCount.incrementAndGet();
                accepted = true;
            } else {
                rejectedCount.incrementAndGet();
                accepted = false;
            }
        } finally {
            queueLock.unlock();
        }

        // Outside the critical section: semaphore release + UI event.
        if (accepted) {
            waitingRequests.release();
            publishEvent(UiEvent.requestAccepted(
                    request.getStudentId(), request.getStudentName(), request.getRequestType()));
        } else {
            publishEvent(UiEvent.requestRejected(
                    request.getStudentId(), request.getStudentName(), request.getRequestType()));
        }
        return accepted;
    }

    /**
     * Blocks the assistant thread until a request is available, then dequeues it
     * and signals the student via {@link Request#markCalled()}.
     *
     * <p>Sequence:
     * <ol>
     *   <li>Acquire semaphore permit (blocks cheaply if queue is empty).</li>
     *   <li>Return {@code null} immediately if {@link #isRunning()} is false
     *       (shutdown permit).</li>
     *   <li>Acquire {@code queueLock} → {@code pollFirst()} → release lock.</li>
     *   <li>Call {@link Request#markCalled()} outside the lock → counts down
     *       the student's {@code calledSignal}, unblocking their thread.</li>
     *   <li>Publish {@link UiEvent#studentCalled} outside the lock.</li>
     * </ol>
     *
     * @return the dequeued request, or {@code null} on shutdown
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public Request takeNextRequest() throws InterruptedException {
        waitingRequests.acquire();

        if (!running) {
            return null; // woken by shutdown(); time to exit
        }

        Request next;
        queueLock.lock();
        try {
            next = waitingQueue.pollFirst();
            if (next != null) {
                currentRequest  = next;
                assistantStatus = "SERVING";
            }
        } finally {
            queueLock.unlock();
        }

        // markCalled() and UI event are outside the critical section.
        if (next != null) {
            next.markCalled();   // counts down calledSignal → unblocks StudentWorker
            publishEvent(UiEvent.studentCalled(
                    next.getStudentId(), next.getStudentName(), next.getRequestType()));
        }
        return next;
    }

    /**
     * Called by {@link StudentWorker} after it finishes simulating service.
     *
     * <p>Clears {@code currentRequest}, increments {@code completedCount}, and
     * updates {@code assistantStatus}. Does <em>not</em> call
     * {@link Request#markCompleted()} — that is the student's responsibility so
     * that the per-request {@code completedSignal} latch is counted down in the
     * correct order (after this method clears the slot).
     *
     * <p>The queue-empty check for the status update uses a brief re-lock so the
     * read is consistent, and the resulting UI event is published after unlock.
     */
    public void completeCurrentRequest() {
        if (currentRequest != null) {
            completedCount.incrementAndGet();
            currentRequest = null;
            // request.markCompleted() is called by StudentWorker immediately after
            // this method returns, counting down completedSignal.
        }

        // Determine and publish assistant status outside any lock.
        boolean sleeping;
        queueLock.lock();
        try {
            sleeping = waitingQueue.isEmpty();
            assistantStatus = sleeping ? "SLEEPING" : "IDLE";
        } finally {
            queueLock.unlock();
        }

        publishEvent(sleeping ? UiEvent.assistantSleeping() : UiEvent.assistantIdle());
    }

    /**
     * Returns an unmodifiable snapshot of the waiting queue taken inside
     * {@code queueLock} so the caller sees a consistent view.
     *
     * @return an unmodifiable {@link List} of queued requests in FIFO order
     */
    public List<Request> getQueueSnapshot() {
        queueLock.lock();
        try {
            return Collections.unmodifiableList(new ArrayList<>(waitingQueue));
        } finally {
            queueLock.unlock();
        }
    }

    /**
     * Non-blockingly retrieves and removes one {@link UiEvent}.
     * Called by the Swing EDT on a periodic timer.
     *
     * @return the next event, or {@code null} if none is available
     */
    public UiEvent pollUiEvent() {
        return uiEventQueue.poll();
    }

    /**
     * Routes a pre-built {@link UiEvent} from a worker thread to the UI event
     * queue and appends its message to the activity history.
     *
     * <p>Must be called <em>outside</em> any {@code queueLock} critical section.
     *
     * @param event the event to publish; must not be {@code null}
     */
    public void publishEvent(UiEvent event) {
        uiEventQueue.offer(event);
        activityHistory.add(event.getMessage());
    }

    /** @return available semaphore permits = accepted requests still waiting */
    public int getSemaphorePermits() {
        return waitingRequests.availablePermits();
    }

    /** @return {@code true} if any thread currently holds {@code queueLock} */
    public boolean isLockHeld() {
        return queueLock.isLocked();
    }

    /** @return the request currently being served, or {@code null} */
    public Request getCurrentRequest() {
        return currentRequest;
    }

    /** @return {@code "SLEEPING"}, {@code "IDLE"}, or {@code "SERVING"} */
    public String getAssistantStatus() {
        return assistantStatus;
    }

    /**
     * Point-in-time snapshot of all simulation counters.
     *
     * <p>Keys: {@code "totalArrivals"}, {@code "accepted"}, {@code "rejected"},
     * {@code "completed"}, {@code "queueSize"}.
     *
     * @return an unmodifiable {@link Map}
     */
    public Map<String, Integer> getCounters() {
        int queueSize;
        queueLock.lock();
        try {
            queueSize = waitingQueue.size();
        } finally {
            queueLock.unlock();
        }
        return Map.of(
                "totalArrivals", totalArrivals.get(),
                "accepted",      acceptedCount.get(),
                "rejected",      rejectedCount.get(),
                "completed",     completedCount.get(),
                "queueSize",     queueSize
        );
    }

    /**
     * @return a defensive copy of the activity history in insertion order
     */
    public List<String> getActivityHistory() {
        synchronized (activityHistory) {
            return new ArrayList<>(activityHistory);
        }
    }

    /**
     * Initiates a graceful shutdown.
     *
     * <p>Sets {@code running} to {@code false}, publishes a {@link UiEvent#shutdown()}
     * event, then releases one extra semaphore permit. That permit unblocks the
     * assistant thread if it is blocked inside {@link #takeNextRequest()}; the
     * assistant detects {@code !running} and exits its loop. No threads are
     * forcibly interrupted or stopped.
     */
    public void shutdown() {
        running = false;
        publishEvent(UiEvent.shutdown());
        waitingRequests.release(); // unblock assistant from semaphore.acquire()
    }

    /**
     * @return {@code true} while the helpdesk is running;
     *         {@code false} after {@link #shutdown()} has been called
     */
    public boolean isRunning() {
        return running;
    }

    /**
     * Returns the currently configured base service duration in milliseconds.
     *
     * @return service duration in milliseconds (between 500 and 5000)
     */
    public int getServiceDurationMillis() {
        return serviceDurationMillis;
    }

    /**
     * Updates the base service duration in milliseconds. Takes effect for the
     * next student served, without interrupting any service currently in progress.
     *
     * @param serviceDurationMillis desired duration in milliseconds (clamped to 500..5000)
     */
    public void setServiceDurationMillis(int serviceDurationMillis) {
        this.serviceDurationMillis = Math.max(500, Math.min(5000, serviceDurationMillis));
    }

    /**
     * Spawns a burst of {@code count} student arrivals on a background daemon
     * thread, waiting a random 400–800 ms between consecutive spawns so the Swing
     * EDT is never blocked and arrivals feel like a natural rush.
     *
     * @param count       number of students to spawn
     * @param spawnAction action that creates and starts one student thread
     */
    public void generateBurst(int count, Runnable spawnAction) {
        Thread burstThread = new Thread(() -> {
            for (int i = 0; i < count; i++) {
                if (!running) {
                    break;
                }
                spawnAction.run();
                if (i < count - 1) {
                    int delayMs = 400 + ThreadLocalRandom.current().nextInt(401);
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }, "BurstArrivalThread");
        burstThread.setDaemon(true);
        burstThread.start();
    }
}
