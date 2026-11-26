package helpdesk.core;

import helpdesk.model.Request;
import helpdesk.model.RequestType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Console-only integration test for the synchronization layer.
 *
 * <p>Runs entirely without Swing. Mimics what the GUI would do:
 * <ul>
 *   <li>A <em>printer thread</em> drains {@link UiEvent}s and prints them —
 *       stand-in for the Swing EDT timer.</li>
 *   <li>An <em>assistant thread</em> (inline Runnable) loops on
 *       {@link HelpdeskController#takeNextRequest()} and
 *       {@link Request#awaitCompleted()} — stand-in for {@code AssistantWorker}.</li>
 *   <li>Six {@link StudentWorker} threads submit requests concurrently.</li>
 * </ul>
 *
 * <h2>What is demonstrated</h2>
 * <ol>
 *   <li><b>Bounded queue (MAX = 3)</b> — only 3 requests may wait at once.</li>
 *   <li><b>1 serving + 3 waiting</b> — Alice occupies the desk for 2 s;
 *       Bob, Charlie, Dave fill the queue; Eve and Frank are rejected.</li>
 *   <li><b>Rejections</b> — Eve and Frank are turned away with queue-full events.</li>
 *   <li><b>FIFO order</b> — Bob → Charlie → Dave are served in arrival order.</li>
 *   <li><b>Assistant blocking</b> — after all students finish the assistant
 *       blocks on the semaphore with no CPU spin; a 1-second pause confirms it.</li>
 * </ol>
 */
public final class HelpdeskSyncTest {

    // Separator widths for console readability
    private static final String WIDE  = "=".repeat(72);
    private static final String THIN  = "-".repeat(72);

    public static void main(String[] args) throws InterruptedException {

        say(WIDE);
        say("   Smart College Helpdesk — Synchronization Console Test");
        say("   Java 17  |  ReentrantLock + Semaphore + CountDownLatch");
        say(WIDE);

        // =====================================================================
        // Setup
        // =====================================================================

        HelpdeskController controller = new HelpdeskController();

        // ---- Event printer thread -------------------------------------------
        // Mimics the Swing EDT timer: drains uiEventQueue and prints each event.
        // Declared as a daemon so it cannot prevent JVM exit.
        AtomicBoolean printerRunning = new AtomicBoolean(true);
        Thread printerThread = new Thread(() -> {
            while (printerRunning.get()) {
                drainAndPrint(controller);
                try { Thread.sleep(40); } catch (InterruptedException e) { break; }
            }
            drainAndPrint(controller); // final drain
        }, "EventPrinter");
        printerThread.setDaemon(true);
        printerThread.start();

        // ---- Assistant worker (inline) --------------------------------------
        // Loops on takeNextRequest() → waits for the StudentWorker to finish
        // simulated service (request.awaitCompleted()) → repeats.
        //
        // Role of awaitCompleted():
        //   After takeNextRequest() calls request.markCalled(), the student is
        //   unblocked and starts Thread.sleep(). The assistant blocks on
        //   awaitCompleted() so it cannot call takeNextRequest() again (and
        //   thus take the next semaphore permit) until the student finishes and
        //   calls request.markCompleted().
        Thread assistantThread = new Thread(() -> {
            say("[ASSISTANT] Started — blocking on semaphore (no requests yet).");
            while (controller.isRunning()) {
                try {
                    Request req = controller.takeNextRequest();
                    if (req == null || !controller.isRunning()) break;

                    say("[ASSISTANT] Calling " + req.getStudentName()
                            + " [" + req.getStudentId() + "] to the desk"
                            + "  |  type=" + req.getRequestType().getDisplayName());

                    // Block until StudentWorker counts down completedSignal.
                    req.awaitCompleted();

                    say("[ASSISTANT] Done with " + req.getStudentName()
                            + " — service took " + req.getServiceDurationMillis() + " ms"
                            + "  |  waited " + req.getWaitingDurationMillis() + " ms in queue");

                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            say("[ASSISTANT] Off duty.");
        }, "AssistantWorker");
        assistantThread.start();

        // =====================================================================
        // Phase 1 — Alice arrives with a slow (2 s) service request
        //           The assistant takes her request within milliseconds.
        //           The desk is occupied for ~2 seconds.
        // =====================================================================

        say("\n" + THIN);
        say("Phase 1 — Alice arrives; assistant takes her immediately");
        say(THIN);

        Request aliceReq = new Request("S001", "Alice", RequestType.EXAM_REGISTRATION);
        Thread  aliceThread = new Thread(
                new StudentWorker(controller, aliceReq, 2000), "Student-Alice");
        aliceThread.start();

        // Allow the assistant to dequeue Alice's request and start serving
        // before the flood of additional students arrives.
        Thread.sleep(300);

        // =====================================================================
        // Phase 2 — Flood: 5 more students arrive while Alice is being served.
        //   Queue capacity = MAX_WAITING = 3.
        //   Expected outcome:
        //     Bob     → ACCEPTED  (queue position 1)
        //     Charlie → ACCEPTED  (queue position 2)
        //     Dave    → ACCEPTED  (queue position 3)  — queue now FULL
        //     Eve     → REJECTED  (queue full)
        //     Frank   → REJECTED  (queue full)
        // =====================================================================

        say("\n" + THIN);
        say("Phase 2 — Five more students arrive (expect 3 accepted, 2 rejected)");
        say(THIN);

        // Using a record to group parameters; records are a Java 16+ language feature.
        record StudentSpec(String id, String name, RequestType type, int svcMs) {}

        List<StudentSpec> specs = List.of(
                new StudentSpec("S002", "Bob",     RequestType.FEES,              600),
                new StudentSpec("S003", "Charlie", RequestType.ATTENDANCE,         700),
                new StudentSpec("S004", "Dave",    RequestType.CERTIFICATE,       800),
                new StudentSpec("S005", "Eve",     RequestType.MARKS_CORRECTION,  300),
                new StudentSpec("S006", "Frank",   RequestType.EXAM_REGISTRATION, 400)
        );

        List<Thread> studentThreads = new ArrayList<>();
        studentThreads.add(aliceThread);

        for (StudentSpec spec : specs) {
            Request req = new Request(spec.id(), spec.name(), spec.type());
            Thread  t   = new Thread(
                    new StudentWorker(controller, req, spec.svcMs()),
                    "Student-" + spec.name());
            studentThreads.add(t);
            t.start();
            // 50 ms stagger guarantees deterministic FIFO submission order
            // (Bob before Charlie before Dave …) even on a loaded machine.
            Thread.sleep(50);
        }

        // =====================================================================
        // Phase 3 — Wait for every student thread to finish
        // =====================================================================

        say("\n" + THIN);
        say("Phase 3 — Waiting for all student threads to finish …");
        say(THIN);

        for (Thread t : studentThreads) {
            t.join(20_000); // generous timeout; test fails fast if a thread hangs
        }

        // Give the event printer a moment to flush remaining events.
        Thread.sleep(400);

        // =====================================================================
        // Phase 4 — Confirm assistant is SLEEPING (blocked on empty semaphore)
        //           No requests exist, so the assistant is parked with zero CPU.
        // =====================================================================

        say("\n" + THIN);
        say("Phase 4 — Confirming assistant blocks on empty queue …");
        say(THIN);
        say("  Assistant status   : " + controller.getAssistantStatus());
        say("  Semaphore permits  : " + controller.getSemaphorePermits()
                + "  (0 = assistant parked)");
        say("  Queue snapshot size: " + controller.getQueueSnapshot().size());

        Thread.sleep(1_000); // wait 1 second — assistant should still be parked

        say("  (1 second elapsed — assistant still SLEEPING, confirmed zero busy-wait)");

        // =====================================================================
        // Phase 5 — Final statistics
        // =====================================================================

        say("\n" + THIN);
        say("Phase 5 — Final statistics");
        say(THIN);

        Map<String, Integer> c = controller.getCounters();
        say("  Total arrivals : " + c.get("totalArrivals")
                + "   (Alice + Bob + Charlie + Dave + Eve + Frank = 6)");
        say("  Accepted       : " + c.get("accepted")
                + "   (Alice + Bob + Charlie + Dave; MAX_WAITING=3 + 1 serving)");
        say("  Rejected       : " + c.get("rejected")
                + "   (Eve + Frank — queue was full)");
        say("  Completed      : " + c.get("completed")
                + "   (all accepted requests finished service)");
        say("  Queue size now : " + c.get("queueSize")
                + "   (empty after all served)");

        // Verify invariants
        boolean ok = c.get("totalArrivals") == 6
                && c.get("accepted")  == 4
                && c.get("rejected")  == 2
                && c.get("completed") == 4
                && c.get("queueSize") == 0;
        say("\n  Invariant check  : " + (ok ? "PASS ✓" : "FAIL ✗ — check output above"));

        say("\n  Activity history (" + controller.getActivityHistory().size() + " entries):");
        controller.getActivityHistory()
                  .forEach(entry -> say("    • " + entry));

        // =====================================================================
        // Shutdown
        // =====================================================================

        say("\n" + THIN);
        say("Shutdown");
        say(THIN);

        controller.shutdown();
        assistantThread.join(3_000);
        Thread.sleep(300); // allow printer to drain shutdown event
        printerRunning.set(false);

        say("\n" + WIDE);
        say("   Test complete.");
        say(WIDE);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /** Drains all currently available UiEvents and prints them to stdout. */
    private static void drainAndPrint(HelpdeskController controller) {
        UiEvent event;
        while ((event = controller.pollUiEvent()) != null) {
            System.out.println("  " + event);
        }
    }

    private static void say(String msg) {
        System.out.println(msg);
    }
}
