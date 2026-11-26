package helpdesk.core;

import helpdesk.model.Request;

/**
 * Simulates a single student arriving at the helpdesk and waiting for service.
 *
 * <h2>Thread coordination protocol</h2>
 * <ol>
 *   <li>Publishes a {@link UiEvent#studentArrived} event and calls
 *       {@link HelpdeskController#submitRequest(Request)}.</li>
 *   <li>If <b>rejected</b>: marks the request rejected and exits. The queue was
 *       already full; no further coordination is needed.</li>
 *   <li>If <b>accepted</b>: blocks on {@link Request#awaitCalled()} until the
 *       assistant thread dequeues <em>this exact request</em> and counts down
 *       its {@code calledSignal} via {@link Request#markCalled()}. Using a
 *       per-request {@link java.util.concurrent.CountDownLatch} ensures that
 *       only the student who owns that request is unblocked — not every waiting
 *       student at once.</li>
 *   <li>Publishes {@link UiEvent#serviceStarted} and simulates work via
 *       {@code Thread.sleep(simulatedServiceDurationMillis)}.</li>
 *   <li>Calls {@link HelpdeskController#completeCurrentRequest()} (guarded by
 *       an identity check on {@link HelpdeskController#getCurrentRequest()}) to
 *       clear the controller's serving slot.</li>
 *   <li>Calls {@link Request#markCompleted()}, which counts down
 *       {@code completedSignal} and unblocks the AssistantWorker so it can
 *       proceed to the next request.</li>
 *   <li>Publishes {@link UiEvent#serviceCompleted}.</li>
 * </ol>
 *
 * <p><b>Important:</b> This class never touches {@code waitingQueue},
 * {@code queueLock}, or {@code waitingRequests} directly. All synchronization
 * is delegated to {@link HelpdeskController} or the per-request latches.
 */
public final class StudentWorker implements Runnable {

    private final HelpdeskController controller;
    private final Request             request;
    private final int                 simulatedServiceDurationMillis;

    /**
     * @param controller                   the shared helpdesk controller
     * @param request                      the pre-built request this student will submit
     * @param simulatedServiceDurationMillis milliseconds the student "works" at the desk
     *                                     (passed to {@code Thread.sleep})
     */
    public StudentWorker(HelpdeskController controller,
                         Request            request,
                         int                simulatedServiceDurationMillis) {
        this.controller                    = controller;
        this.request                       = request;
        this.simulatedServiceDurationMillis = simulatedServiceDurationMillis;
    }

    // -------------------------------------------------------------------------

    @Override
    public void run() {

        // 1. Announce arrival ------------------------------------------------
        controller.publishEvent(UiEvent.studentArrived(
                request.getStudentId(),
                request.getStudentName(),
                request.getRequestType()));

        // 2. Submit request to the controller --------------------------------
        boolean accepted = controller.submitRequest(request);

        if (!accepted) {
            // Queue was full; mark the request and exit.
            // HelpdeskController already published REQUEST_REJECTED.
            request.markRejected();
            return;
        }

        // 3. Wait until the assistant calls THIS request via calledSignal ----
        //    awaitCalled() restores the interrupt flag and returns false
        //    if interrupted; we treat that as a graceful shutdown signal.
        boolean called = request.awaitCalled();
        if (!called || !controller.isRunning()) {
            // Interrupted or helpdesk shut down before we were called.
            return;
        }

        // 4. We have been called — service is now in progress ----------------
        controller.publishEvent(UiEvent.serviceStarted(
                request.getStudentId(),
                request.getStudentName(),
                request.getRequestType()));

        // 5. Simulate the actual work at the desk ----------------------------
        try {
            Thread.sleep(simulatedServiceDurationMillis);
        } catch (InterruptedException e) {
            // Restore the interrupt flag and exit without completing the request.
            // The request remains in SERVING state; the assistant will be stuck
            // on awaitCompleted() — in production, add a timeout or cleanup path.
            Thread.currentThread().interrupt();
            return;
        }

        // 6. Complete the controller's serving slot --------------------------
        //    Guard with an identity check: in a well-behaved simulation only
        //    this student's request will be current, but the guard prevents
        //    spurious double-completion in edge cases (e.g. late interrupts).
        if (controller.getCurrentRequest() == request) {
            controller.completeCurrentRequest();
        }

        // 7. Count down completedSignal → unblocks the AssistantWorker -------
        //    Must be called AFTER completeCurrentRequest() so the assistant's
        //    next takeNextRequest() cannot start until the slot is cleared.
        request.markCompleted();

        // 8. Notify the UI ---------------------------------------------------
        controller.publishEvent(UiEvent.serviceCompleted(
                request.getStudentId(),
                request.getStudentName(),
                request.getRequestType()));
    }
}
