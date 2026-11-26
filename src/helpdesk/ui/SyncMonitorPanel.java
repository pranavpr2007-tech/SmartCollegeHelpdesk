package helpdesk.ui;

import helpdesk.core.HelpdeskController;
import helpdesk.core.UiEvent;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

import static helpdesk.ui.HelpdeskFrame.*;

/**
 * Screen B — Synchronization Monitor.
 *
 * <p>Displays live snapshots of the mutex state, semaphore permits, queue
 * occupancy, and plain-language explanations of each synchronization primitive.
 * Values are updated both on UiEvents and on the frame's periodic 80 ms timer
 * via {@link #periodicRefresh()}, giving near-real-time visibility.
 *
 * <p>All reads come from {@link HelpdeskController} accessors. Displayed values
 * are diagnostic snapshots — they may change immediately after reading.
 */
public final class SyncMonitorPanel extends JPanel {

    private final HelpdeskController controller;

    // ── Telemetry labels ──────────────────────────────────────────────────────
    private final JLabel lblMutexState    = statusChip("UNLOCKED", ACCENT_GREEN);
    private final JLabel lblSemPermits    = bigNumber("0");
    private final JLabel lblQueueOcc      = bigNumber("0 / 3");
    private final JLabel lblAssistState   = statusChip("SLEEPING", TEXT_MUTED);
    private final JProgressBar queueBar   = buildProgressBar();

    // ── Event counter labels ──────────────────────────────────────────────────
    private final JLabel lblAcquires  = mono("0");
    private final JLabel lblReleases  = mono("0");
    private int acquireCount = 0, releaseCount = 0;

    // ─────────────────────────────────────────────────────────────────────────

    public SyncMonitorPanel(HelpdeskController controller) {
        this.controller = controller;
        setLayout(new BorderLayout(14, 14));
        setBackground(BG_DARK);
        setBorder(new EmptyBorder(16, 16, 16, 16));

        add(buildTelemetryRow(),   BorderLayout.NORTH);
        add(buildExplainPanel(),   BorderLayout.CENTER);
        add(buildEventCountRow(),  BorderLayout.SOUTH);
    }

    // ── Layout ────────────────────────────────────────────────────────────────

    private JPanel buildTelemetryRow() {
        JPanel row = new JPanel(new GridLayout(1, 4, 12, 0));
        row.setBackground(BG_DARK);

        row.add(telCard("🔒  Mutex (ReentrantLock)",
                lblMutexState,
                "queueLock guards every read\nand write of the FIFO queue.\nHeld only during size-check\nand addLast / pollFirst."));

        row.add(telCard("🎫  Semaphore Permits",
                lblSemPermits,
                "Counts requests in the queue\nthat have not yet been picked\nup. 0 = assistant sleeping.\nReleased on accept, acquired\nbefore dequeue."));

        JPanel qCard = telCard("📦  Queue Occupancy",
                lblQueueOcc,
                "Waiting students / MAX (3).\nCapacity check and insert\nhappen in one locked section\nso the queue never overflows.");
        qCard.add(queueBar);
        row.add(qCard);

        row.add(telCard("🧑‍💼  Assistant State",
                lblAssistState,
                "SLEEPING: blocked on semaphore\nIDLE: ready to pick next\nSERVING: student at the desk"));

        return row;
    }

    private JPanel buildExplainPanel() {
        JPanel p = new JPanel(new GridLayout(1, 3, 12, 0));
        p.setBackground(BG_DARK);

        p.add(explainCard("🔐  ReentrantLock",
                ACCENT_BLUE,
                new String[]{
                    "What it does",
                    "Ensures only one thread reads or writes the waiting",
                    "queue at a time (mutual exclusion).",
                    "",
                    "Why it is needed",
                    "ArrayDeque is not thread-safe. Without a lock, two",
                    "students could both see 'size < 3' and both enqueue,",
                    "overflowing the capacity limit.",
                    "",
                    "How it works here",
                    "Every submitRequest(), takeNextRequest(), and",
                    "getQueueSnapshot() wraps the queue access in",
                    "lock() … try { … } finally { unlock() }.",
                    "",
                    "The semaphore and UI events are always published",
                    "after unlock() to keep the critical section short."
                }));

        p.add(explainCard("🎫  Semaphore",
                ACCENT_GREEN,
                new String[]{
                    "What it does",
                    "Lets the assistant thread sleep with zero CPU use",
                    "until a student places a request.",
                    "",
                    "Why it is needed",
                    "Without a semaphore the assistant would spin in a",
                    "busy loop checking the queue — wasting CPU cycles.",
                    "",
                    "How it works here",
                    "Initial permits = 0.  On each accepted enqueue, the",
                    "student calls waitingRequests.release() (+1 permit).",
                    "The assistant calls waitingRequests.acquire() and",
                    "blocks until a permit is available.",
                    "",
                    "On shutdown, one extra permit is released so the",
                    "assistant can unblock and exit cleanly."
                }));

        p.add(explainCard("⏱  CountDownLatch",
                ACCENT_PURPLE,
                new String[]{
                    "What it does",
                    "Provides per-request coordination between a specific",
                    "student thread and the assistant.",
                    "",
                    "Why it is needed",
                    "With many students waiting, a plain notify() would",
                    "wake a random student. Each request needs its own",
                    "signal so only the called student proceeds.",
                    "",
                    "How it works here",
                    "calledSignal (count=1): counted down when the",
                    "assistant dequeues THIS request. Only this student's",
                    "awaitCalled() unblocks.",
                    "",
                    "completedSignal (count=1): counted down by the",
                    "student after finishing. The assistant waits here",
                    "before picking the next request."
                }));

        return p;
    }

    private JPanel buildEventCountRow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 24, 6));
        row.setBackground(BG_CARD);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                new EmptyBorder(6, 10, 6, 10)));

        row.add(label("Semaphore acquires (assistant picked up):"));
        row.add(lblAcquires);
        row.add(Box.createHorizontalStrut(32));
        row.add(label("Semaphore releases (student enqueued):"));
        row.add(lblReleases);
        return row;
    }

    // ── Event / refresh handlers ──────────────────────────────────────────────

    public void onEvent(UiEvent event) {
        switch (event.getType()) {
            case REQUEST_ACCEPTED -> {
                releaseCount++;
                lblReleases.setText(String.valueOf(releaseCount));
                refreshTelemetry();
            }
            case STUDENT_CALLED -> {
                acquireCount++;
                lblAcquires.setText(String.valueOf(acquireCount));
                refreshTelemetry();
            }
            case SERVICE_STARTED -> {
                setAssistantChip("SERVING", ACCENT_ORANGE);
                refreshTelemetry();
            }
            case ASSISTANT_SLEEPING -> {
                setAssistantChip("SLEEPING", TEXT_MUTED);
                refreshTelemetry();
            }
            case ASSISTANT_IDLE -> {
                setAssistantChip("IDLE", ACCENT_BLUE);
                refreshTelemetry();
            }
            case SERVICE_COMPLETED, REQUEST_REJECTED -> refreshTelemetry();
            case RESET -> onReset();
            default -> {}
        }
    }

    /** Called by the frame timer every ~80 ms for live mutex/semaphore display. */
    public void periodicRefresh() {
        refreshTelemetry();
    }

    public void onReset() {
        acquireCount = 0; releaseCount = 0;
        lblAcquires.setText("0"); lblReleases.setText("0");
        setAssistantChip("SLEEPING", TEXT_MUTED);
        refreshTelemetry();
    }

    private void refreshTelemetry() {
        boolean locked = controller.isLockHeld();
        lblMutexState.setText(locked ? " LOCKED " : "UNLOCKED");
        lblMutexState.setBackground(locked ? ACCENT_RED.darker().darker() : ACCENT_GREEN.darker().darker());
        lblMutexState.setForeground(locked ? ACCENT_RED : ACCENT_GREEN);

        int permits = controller.getSemaphorePermits();
        lblSemPermits.setText(String.valueOf(permits));

        int qSize = controller.getQueueSnapshot().size();
        lblQueueOcc.setText(qSize + " / 3");
        queueBar.setValue(qSize);
        queueBar.setForeground(qSize == 3 ? ACCENT_RED : qSize > 0 ? ACCENT_ORANGE : ACCENT_GREEN);
    }

    private void setAssistantChip(String text, Color color) {
        lblAssistState.setText(" " + text + " ");
        lblAssistState.setForeground(color);
        lblAssistState.setBackground(color.darker().darker());
    }

    // ── Widget factories ──────────────────────────────────────────────────────

    private static JPanel telCard(String title, JLabel mainWidget, String tooltip) {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(BG_CARD);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR, 1, true),
                new EmptyBorder(10, 12, 10, 12)));
        card.setToolTipText("<html><pre>" + tooltip + "</pre></html>");

        JLabel lbl = new JLabel(title);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        lbl.setForeground(TEXT_MUTED);
        lbl.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.add(lbl);
        card.add(Box.createVerticalStrut(8));
        mainWidget.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.add(mainWidget);
        return card;
    }

    private static JPanel explainCard(String title, Color accent, String[] lines) {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(BG_CARD2);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 3, 0, 0, accent),
                new EmptyBorder(12, 14, 12, 12)));

        JLabel h = new JLabel(title);
        h.setFont(new Font("Segoe UI", Font.BOLD, 14));
        h.setForeground(accent);
        card.add(h);
        card.add(Box.createVerticalStrut(10));

        JTextArea area = new JTextArea(String.join("\n", lines));
        area.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        area.setForeground(TEXT_PRIMARY);
        area.setBackground(BG_CARD2);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        card.add(area);
        return card;
    }

    private static JLabel statusChip(String text, Color color) {
        JLabel l = new JLabel(" " + text + " ", SwingConstants.CENTER);
        l.setFont(new Font("Segoe UI", Font.BOLD, 13));
        l.setForeground(color);
        l.setBackground(color.darker().darker());
        l.setOpaque(true);
        l.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(color.darker(), 1, true),
                new EmptyBorder(4, 8, 4, 8)));
        return l;
    }

    private static JLabel bigNumber(String v) {
        JLabel l = new JLabel(v, SwingConstants.CENTER);
        l.setFont(new Font("Segoe UI", Font.BOLD, 32));
        l.setForeground(TEXT_PRIMARY);
        return l;
    }

    private static JLabel mono(String v) {
        JLabel l = new JLabel(v);
        l.setFont(new Font("Monospaced", Font.BOLD, 13));
        l.setForeground(ACCENT_PURPLE);
        return l;
    }

    private static JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        l.setForeground(TEXT_MUTED);
        return l;
    }

    private static JProgressBar buildProgressBar() {
        JProgressBar b = new JProgressBar(0, 3);
        b.setValue(0);
        b.setStringPainted(false);
        b.setBackground(BG_CARD2);
        b.setForeground(ACCENT_GREEN);
        b.setPreferredSize(new Dimension(120, 10));
        b.setBorder(BorderFactory.createLineBorder(BORDER_COLOR));
        return b;
    }
}
