package helpdesk.core;

import helpdesk.model.Request;

import java.util.concurrent.ThreadLocalRandom;

/**
 * The single assistant worker thread for the Smart College Helpdesk simulation.
 *
 * <h2>Lifecycle</h2>
 * <ol>
 *   <li>Calls {@link HelpdeskController#takeNextRequest()}, which blocks on
 *       {@code Semaphore.acquire()} until a student places a request in the queue.</li>
 *   <li>When a request is dequeued, {@code takeNextRequest()} calls
 *       {@link Request#markCalled()}, counting down the student's
 *       {@code calledSignal} and unblocking the {@link StudentWorker}.</li>
 *   <li>Waits on {@link Request#awaitCompleted()} while the StudentWorker
 *       simulates service work via {@code Thread.sleep()}. This keeps the
 *       service slot occupied until the student is truly finished.</li>
 *   <li>Loops back to step 1 — the assistant never busy-waits.</li>
 * </ol>
 *
 * <h2>Shutdown</h2>
 * <p>When {@link HelpdeskController#shutdown()} is called it sets
 * {@code running = false} and releases one extra semaphore permit. The assistant
 * unblocks from {@code acquire()}, detects {@code !isRunning()}, and exits
 * cleanly. No threads are forcibly interrupted.
 */
public final class AssistantWorker implements Runnable {

    private final HelpdeskController controller;

    /**
     * @param controller the shared controller that owns the queue and semaphore
     */
    public AssistantWorker(HelpdeskController controller) {
        this.controller = controller;
    }

    @Override
    public void run() {
        controller.publishEvent(UiEvent.info("Assistant worker started — waiting for requests."));

        while (controller.isRunning()) {
            try {
                // Blocks cheaply on Semaphore.acquire() when queue is empty.
                Request req = controller.takeNextRequest();

                if (req == null || !controller.isRunning()) {
                    break; // null == shutdown permit was consumed
                }

                // Read the current service duration from the controller each time
                // a new student is served, with ±25% natural variation.
                int baseMs = controller.getServiceDurationMillis();
                double factor = 0.75 + (ThreadLocalRandom.current().nextDouble() * 0.50);
                long actualDurationMs = Math.max(100L, Math.round(baseMs * factor));

                controller.publishEvent(UiEvent.info(String.format(
                        "WORKING  → serving %s [%s] (est. %.1fs)",
                        req.getStudentName(), req.getStudentId(), actualDurationMs / 1000.0)));

                Thread.sleep(actualDurationMs);

                if (controller.getCurrentRequest() == req) {
                    controller.completeCurrentRequest();
                }
                req.markCompleted();

                // Ensure StudentWorker finishes cleanly if it also has work to do.
                req.awaitCompleted();

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        controller.publishEvent(UiEvent.info("Assistant worker stopped."));
    }
}
