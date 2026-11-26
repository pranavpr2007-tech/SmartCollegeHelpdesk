package helpdesk.core;

import helpdesk.model.RequestStatus;
import helpdesk.model.RequestType;

/**
 * Immutable event object published by worker threads and consumed by the Swing EDT.
 *
 * <h2>Design rationale</h2>
 * <p>Worker threads (StudentWorker, AssistantWorker, HelpdeskController) must never
 * touch Swing components directly. Instead they construct a {@code UiEvent} and
 * offer it to {@link HelpdeskController}'s {@code LinkedBlockingQueue<UiEvent>}.
 * A {@code javax.swing.Timer} on the EDT drains the queue by calling
 * {@link HelpdeskController#pollUiEvent()} and applies each event to the UI.
 * This keeps all Swing mutations on the EDT and all business logic off it.
 *
 * <h2>Null-safe fields</h2>
 * <p>{@code studentId}, {@code studentName}, {@code requestType}, and
 * {@code requestStatus} are {@code null} for lifecycle events that are not
 * associated with a particular student (e.g. {@link UiEventType#ASSISTANT_SLEEPING},
 * {@link UiEventType#SHUTDOWN}).
 */
public final class UiEvent {

    // =========================================================================
    // Event-type catalogue
    // =========================================================================

    /**
     * All event types the synchronization layer can emit.
     * UI components switch on this enum to decide which widget to update.
     */
    public enum UiEventType {
        /** A new student thread has started and is about to call submitRequest(). */
        STUDENT_ARRIVED,

        /** submitRequest() accepted the request and added it to the bounded queue. */
        REQUEST_ACCEPTED,

        /** submitRequest() rejected the request because the queue was at MAX_WAITING. */
        REQUEST_REJECTED,

        /** takeNextRequest() dequeued the request and signalled the student via calledSignal. */
        STUDENT_CALLED,

        /** StudentWorker unblocked from awaitCalled() and began simulating service. */
        SERVICE_STARTED,

        /** StudentWorker finished Thread.sleep() and called markCompleted(). */
        SERVICE_COMPLETED,

        /** The queue is empty and the assistant is blocking on the semaphore. */
        ASSISTANT_SLEEPING,

        /** The queue is non-empty but the assistant is momentarily between requests. */
        ASSISTANT_IDLE,

        /** Simulation has been reset to its initial state. */
        RESET,

        /** Helpdesk is shutting down; all worker threads should exit. */
        SHUTDOWN,

        /** Generic informational message with no associated student. */
        INFO
    }

    // =========================================================================
    // Fields
    // =========================================================================

    private final UiEventType   type;
    private final String        message;
    private final String        studentId;
    private final String        studentName;
    private final RequestType   requestType;
    private final RequestStatus requestStatus;
    private final long          timestampMillis;

    // =========================================================================
    // Constructor
    // =========================================================================

    /**
     * Full constructor. Use the static factory methods for the common cases so
     * callers do not have to supply nulls for fields that do not apply.
     *
     * @param type          event category; never {@code null}
     * @param message       human-readable description; never {@code null}
     * @param studentId     student identifier, or {@code null} for non-student events
     * @param studentName   student display name, or {@code null}
     * @param requestType   request category, or {@code null}
     * @param requestStatus request lifecycle status, or {@code null}
     */
    public UiEvent(UiEventType   type,
                   String        message,
                   String        studentId,
                   String        studentName,
                   RequestType   requestType,
                   RequestStatus requestStatus) {
        this.type           = type;
        this.message        = message;
        this.studentId      = studentId;
        this.studentName    = studentName;
        this.requestType    = requestType;
        this.requestStatus  = requestStatus;
        this.timestampMillis = System.currentTimeMillis();
    }

    // =========================================================================
    // Getters
    // =========================================================================

    public UiEventType   getType()          { return type;           }
    public String        getMessage()        { return message;        }
    public String        getStudentId()      { return studentId;      }
    public String        getStudentName()    { return studentName;    }
    public RequestType   getRequestType()    { return requestType;    }
    public RequestStatus getRequestStatus()  { return requestStatus;  }
    public long          getTimestampMillis(){ return timestampMillis;}

    // =========================================================================
    // Static factory methods
    // =========================================================================

    // ---- Student-centric events ---------------------------------------------

    /**
     * Published by {@link StudentWorker} the moment its thread starts, before
     * calling submitRequest().
     */
    public static UiEvent studentArrived(String studentId, String studentName,
                                         RequestType type) {
        String msg = "ARRIVED  → " + studentName + " [" + studentId + "]"
                + "  (" + type.getDisplayName() + ")";
        return new UiEvent(UiEventType.STUDENT_ARRIVED, msg,
                studentId, studentName, type, RequestStatus.WAITING);
    }

    /**
     * Published by {@link HelpdeskController#submitRequest} when the request
     * is successfully enqueued.
     */
    public static UiEvent requestAccepted(String studentId, String studentName,
                                          RequestType type) {
        String msg = "ACCEPTED → " + studentName + " [" + studentId + "]"
                + " joined the queue  (" + type.getDisplayName() + ")";
        return new UiEvent(UiEventType.REQUEST_ACCEPTED, msg,
                studentId, studentName, type, RequestStatus.WAITING);
    }

    /**
     * Published by {@link HelpdeskController#submitRequest} when the queue is
     * already at {@link HelpdeskController#MAX_WAITING}.
     */
    public static UiEvent requestRejected(String studentId, String studentName,
                                          RequestType type) {
        String msg = "REJECTED → " + studentName + " [" + studentId + "]"
                + " — queue full  (" + type.getDisplayName() + ")";
        return new UiEvent(UiEventType.REQUEST_REJECTED, msg,
                studentId, studentName, type, RequestStatus.REJECTED);
    }

    /**
     * Published by {@link HelpdeskController#takeNextRequest} after it dequeues
     * the request and counts down the student's {@code calledSignal}.
     */
    public static UiEvent studentCalled(String studentId, String studentName,
                                        RequestType type) {
        String msg = "CALLED   → " + studentName + " [" + studentId + "]"
                + " called to the desk  (" + type.getDisplayName() + ")";
        return new UiEvent(UiEventType.STUDENT_CALLED, msg,
                studentId, studentName, type, RequestStatus.SERVING);
    }

    /**
     * Published by {@link StudentWorker} immediately after it unblocks from
     * {@code awaitCalled()} and before it begins {@code Thread.sleep()}.
     */
    public static UiEvent serviceStarted(String studentId, String studentName,
                                         RequestType type) {
        String msg = "STARTED  → serving " + studentName + " [" + studentId + "]"
                + "  (" + type.getDisplayName() + ")";
        return new UiEvent(UiEventType.SERVICE_STARTED, msg,
                studentId, studentName, type, RequestStatus.SERVING);
    }

    /**
     * Published by {@link StudentWorker} after it calls {@code markCompleted()}.
     */
    public static UiEvent serviceCompleted(String studentId, String studentName,
                                           RequestType type) {
        String msg = "DONE     → " + studentName + " [" + studentId + "]"
                + " service complete  (" + type.getDisplayName() + ")";
        return new UiEvent(UiEventType.SERVICE_COMPLETED, msg,
                studentId, studentName, type, RequestStatus.COMPLETED);
    }

    // ---- Assistant-state events ---------------------------------------------

    /**
     * Published by {@link HelpdeskController#completeCurrentRequest} when the
     * waiting queue is empty after a request is finished.
     */
    public static UiEvent assistantSleeping() {
        return new UiEvent(UiEventType.ASSISTANT_SLEEPING,
                "SLEEPING → no requests waiting; assistant blocking on semaphore",
                null, null, null, null);
    }

    /**
     * Published by {@link HelpdeskController#completeCurrentRequest} when
     * more requests are still queued after one is finished.
     */
    public static UiEvent assistantIdle() {
        return new UiEvent(UiEventType.ASSISTANT_IDLE,
                "IDLE     → more requests waiting; assistant ready for next pick-up",
                null, null, null, null);
    }

    // ---- Lifecycle events ---------------------------------------------------

    /** Published by {@link HelpdeskController#shutdown()}. */
    public static UiEvent shutdown() {
        return new UiEvent(UiEventType.SHUTDOWN,
                "SHUTDOWN → helpdesk is closing; workers should exit their loops",
                null, null, null, null);
    }

    /** Published when a simulation reset is requested. */
    public static UiEvent reset() {
        return new UiEvent(UiEventType.RESET,
                "RESET    → simulation returning to initial state",
                null, null, null, null);
    }

    /**
     * Generic informational event with no student context.
     *
     * @param message arbitrary human-readable message
     */
    public static UiEvent info(String message) {
        return new UiEvent(UiEventType.INFO, message, null, null, null, null);
    }

    // =========================================================================
    // Object overrides
    // =========================================================================

    @Override
    public String toString() {
        // Format: [HH:mm:ss.SSS] EVENT_TYPE | message
        long ms = timestampMillis;
        long sec = (ms / 1000) % 60;
        long min = (ms / 60_000) % 60;
        long hr  = (ms / 3_600_000) % 24;
        long msec = ms % 1000;
        return String.format("[%02d:%02d:%02d.%03d] %-20s | %s",
                hr, min, sec, msec, type.name(), message);
    }
}
