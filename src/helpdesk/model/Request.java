package helpdesk.model;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Immutable-style domain object representing one student's help request.
 *
 * <h2>Thread coordination via {@link CountDownLatch}</h2>
 * <p>Each request carries two single-use latches:
 * <ul>
 *   <li><b>{@code calledSignal} (count = 1)</b> — counted down by
 *       {@link helpdesk.core.HelpdeskController#takeNextRequest()} (via
 *       {@link #markCalled()}) the moment the assistant dequeues this request.
 *       The {@link helpdesk.core.StudentWorker} blocks on
 *       {@link #awaitCalled()} until it is released, then begins simulating
 *       service. This guarantees the student does not start "working" before
 *       the assistant has formally called it.</li>
 *   <li><b>{@code completedSignal} (count = 1)</b> — counted down by
 *       {@link #markCompleted()} after the student finishes simulating service.
 *       The {@code AssistantWorker} blocks on {@link #awaitCompleted()} so it
 *       cannot take the next request until the current service slot is free.</li>
 * </ul>
 *
 * <h2>Volatile fields</h2>
 * <p>{@code status}, {@code serviceStartTimeMillis}, and {@code completionTimeMillis}
 * are {@code volatile} so that reads from any thread (e.g. the Swing EDT for display)
 * always see the latest written value without additional synchronization.
 */
public final class Request {

    // -------------------------------------------------------------------------
    // Auto-incrementing ID
    // -------------------------------------------------------------------------

    private static final AtomicLong ID_COUNTER = new AtomicLong(1);

    // -------------------------------------------------------------------------
    // Immutable identity fields
    // -------------------------------------------------------------------------

    private final String      requestId;
    private final String      studentId;
    private final String      studentName;
    private final RequestType requestType;
    private final long        arrivalTimeMillis;

    // -------------------------------------------------------------------------
    // Mutable lifecycle fields (volatile for cross-thread visibility)
    // -------------------------------------------------------------------------

    private volatile RequestStatus status;
    private volatile long          serviceStartTimeMillis;
    private volatile long          completionTimeMillis;

    // -------------------------------------------------------------------------
    // Per-request coordination latches
    // -------------------------------------------------------------------------

    /**
     * Counted down exactly once when the assistant dequeues this request.
     * StudentWorker blocks here until the assistant is ready to serve it.
     */
    private final CountDownLatch calledSignal    = new CountDownLatch(1);

    /**
     * Counted down exactly once when StudentWorker finishes simulating service.
     * AssistantWorker blocks here so it cannot pick up the next request prematurely.
     */
    private final CountDownLatch completedSignal = new CountDownLatch(1);

    // -------------------------------------------------------------------------
    // Constructor
    // -------------------------------------------------------------------------

    /**
     * Creates a new request with a unique auto-generated ID.
     * Arrival time is captured at construction; initial status is {@code WAITING}.
     *
     * @param studentId   unique identifier of the submitting student
     * @param studentName display name of the student
     * @param requestType category of help requested
     */
    public Request(String studentId, String studentName, RequestType requestType) {
        this.requestId         = "REQ-" + ID_COUNTER.getAndIncrement();
        this.studentId         = studentId;
        this.studentName       = studentName;
        this.requestType       = requestType;
        this.arrivalTimeMillis = System.currentTimeMillis();
        this.status            = RequestStatus.WAITING;
    }

    // -------------------------------------------------------------------------
    // Getters
    // -------------------------------------------------------------------------

    /** @return auto-generated unique request identifier (e.g. {@code "REQ-7"}) */
    public String getRequestId() { return requestId; }

    /** @return the student's unique ID string */
    public String getStudentId() { return studentId; }

    /** @return the student's display name */
    public String getStudentName() { return studentName; }

    /** @return the category of this request */
    public RequestType getRequestType() { return requestType; }

    /** @return wall-clock milliseconds at the moment this request was created */
    public long getArrivalTimeMillis() { return arrivalTimeMillis; }

    /** @return current lifecycle status (volatile read) */
    public RequestStatus getStatus() { return status; }

    /**
     * @return wall-clock milliseconds when service started,
     *         or {@code 0} if service has not yet begun
     */
    public long getServiceStartTimeMillis() { return serviceStartTimeMillis; }

    /**
     * @return wall-clock milliseconds when this request was completed or rejected,
     *         or {@code 0} if neither has occurred yet
     */
    public long getCompletionTimeMillis() { return completionTimeMillis; }

    // -------------------------------------------------------------------------
    // Lifecycle mutators
    // -------------------------------------------------------------------------

    /**
     * Directly sets the status. Prefer the semantic methods
     * ({@link #markCalled()}, {@link #markCompleted()}, {@link #markRejected()})
     * for lifecycle transitions; this overload is provided for exceptional cases.
     *
     * @param newStatus the new status to apply
     */
    public void setStatus(RequestStatus newStatus) {
        this.status = newStatus;
    }

    /**
     * Records that the assistant has dequeued this request and service is about
     * to begin. Transitions status to {@link RequestStatus#SERVING}, captures
     * the service-start timestamp, and counts down {@code calledSignal} once so
     * the waiting {@link helpdesk.core.StudentWorker} is unblocked.
     *
     * <p>Must be called at most once per request.
     */
    public void markCalled() {
        this.serviceStartTimeMillis = System.currentTimeMillis();
        this.status = RequestStatus.SERVING;
        calledSignal.countDown();          // releases StudentWorker.awaitCalled()
    }

    /**
     * Records successful completion of service. Transitions status to
     * {@link RequestStatus#COMPLETED}, captures the completion timestamp, and
     * counts down {@code completedSignal} once to unblock the AssistantWorker.
     *
     * <p>Must be called at most once per request.
     */
    public void markCompleted() {
        this.completionTimeMillis = System.currentTimeMillis();
        this.status = RequestStatus.COMPLETED;
        completedSignal.countDown();       // releases AssistantWorker.awaitCompleted()
    }

    /**
     * Records that this request was rejected (queue full at time of submission).
     * Transitions status to {@link RequestStatus#REJECTED} and captures a
     * rejection timestamp. Neither latch is touched because no assistant or
     * service slot is involved.
     *
     * <p>Must be called at most once per request.
     */
    public void markRejected() {
        this.completionTimeMillis = System.currentTimeMillis();
        this.status = RequestStatus.REJECTED;
    }

    // -------------------------------------------------------------------------
    // Latch wait helpers
    // -------------------------------------------------------------------------

    /**
     * Blocks the calling thread (a {@link helpdesk.core.StudentWorker}) until
     * the assistant counts down {@code calledSignal} via {@link #markCalled()}.
     *
     * @return {@code true} if the latch reached zero normally;
     *         {@code false} if the thread was interrupted (interrupt flag restored)
     */
    public boolean awaitCalled() {
        try {
            calledSignal.await();
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Blocks the calling thread (an AssistantWorker) until the
     * {@link helpdesk.core.StudentWorker} counts down {@code completedSignal}
     * via {@link #markCompleted()}.
     *
     * @return {@code true} if the latch reached zero normally;
     *         {@code false} if the thread was interrupted (interrupt flag restored)
     */
    public boolean awaitCompleted() {
        try {
            completedSignal.await();
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    // -------------------------------------------------------------------------
    // Duration helpers
    // -------------------------------------------------------------------------

    /**
     * Returns the time this request spent (or is spending) waiting in the queue.
     * <ul>
     *   <li>If service has started: {@code serviceStartTimeMillis − arrivalTimeMillis}</li>
     *   <li>Otherwise: {@code now − arrivalTimeMillis}</li>
     * </ul>
     *
     * @return waiting duration in milliseconds (&ge; 0)
     */
    public long getWaitingDurationMillis() {
        long start = serviceStartTimeMillis;
        return (start > 0)
                ? start - arrivalTimeMillis
                : System.currentTimeMillis() - arrivalTimeMillis;
    }

    /**
     * Returns the total time the assistant spent serving this request.
     *
     * @return service duration in milliseconds, or {@code 0} if not yet completed
     */
    public long getServiceDurationMillis() {
        long comp = completionTimeMillis;
        long svc  = serviceStartTimeMillis;
        return (status == RequestStatus.COMPLETED && comp > 0 && svc > 0)
                ? comp - svc
                : 0L;
    }

    // -------------------------------------------------------------------------
    // Object overrides
    // -------------------------------------------------------------------------

    @Override
    public String toString() {
        return String.format("Request{id='%s', student='%s' [%s], type=%s, status=%s}",
                requestId, studentName, studentId,
                requestType.getDisplayName(), status.getDisplayName());
    }
}
