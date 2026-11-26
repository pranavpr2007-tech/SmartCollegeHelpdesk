package helpdesk.model;

import java.util.Random;

/**
 * Enumerates the categories of help request a student may submit.
 * {@link #randomType()} is provided so simulation drivers can generate
 * realistic request streams without hard-coding a category.
 */
public enum RequestType {

    MARKS_CORRECTION("Marks Correction"),
    EXAM_REGISTRATION("Exam Registration"),
    ATTENDANCE("Attendance"),
    FEES("Fees"),
    CERTIFICATE("Certificate");

    // -------------------------------------------------------------------------

    private final String displayName;

    /** Shared, thread-safe random source for {@link #randomType()}. */
    private static final Random RANDOM = new Random();

    RequestType(String displayName) {
        this.displayName = displayName;
    }

    /**
     * Returns a human-readable label suitable for display in the UI or console.
     *
     * @return e.g. {@code "Marks Correction"}, {@code "Exam Registration"}, …
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * Returns a uniformly random {@link RequestType}. Useful for simulation
     * drivers that want to vary the category of each arriving student request.
     *
     * @return one of the enum constants chosen at random
     */
    public static RequestType randomType() {
        RequestType[] values = values();
        return values[RANDOM.nextInt(values.length)];
    }
}
