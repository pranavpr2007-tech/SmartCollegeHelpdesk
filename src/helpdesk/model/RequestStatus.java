package helpdesk.model;

/**
 * Lifecycle states of a single {@link Request}.
 *
 * <ul>
 *   <li>{@code WAITING}   — accepted into the bounded queue, not yet called.</li>
 *   <li>{@code SERVING}   — dequeued by the assistant; service is in progress.</li>
 *   <li>{@code COMPLETED} — service finished successfully.</li>
 *   <li>{@code REJECTED}  — turned away because the waiting queue was full.</li>
 * </ul>
 */
public enum RequestStatus {

    WAITING("Waiting"),
    SERVING("Serving"),
    COMPLETED("Completed"),
    REJECTED("Rejected");

    // -------------------------------------------------------------------------

    private final String displayName;

    RequestStatus(String displayName) {
        this.displayName = displayName;
    }

    /**
     * Returns a human-readable label suitable for display in the UI or console.
     *
     * @return e.g. {@code "Waiting"}, {@code "Serving"}, …
     */
    public String getDisplayName() {
        return displayName;
    }
}
