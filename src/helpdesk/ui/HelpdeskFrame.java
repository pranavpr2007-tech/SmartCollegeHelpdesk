package helpdesk.ui;

import helpdesk.core.AssistantWorker;
import helpdesk.core.HelpdeskController;
import helpdesk.core.StudentWorker;
import helpdesk.core.UiEvent;
import helpdesk.model.Request;
import helpdesk.model.RequestType;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Root Swing frame for the Smart College Helpdesk simulation.
 *
 * <p>Owns the assistant worker thread, the Swing Timer that drains
 * {@link UiEvent}s from the controller, and the tabbed-pane that hosts the
 * three screen panels.
 *
 * <h2>Thread safety</h2>
 * All Swing mutations happen on the EDT — either in Swing listeners or inside
 * the {@code javax.swing.Timer} callback. Worker threads never touch any Swing
 * component directly; they publish {@link UiEvent} objects to the controller's
 * {@code LinkedBlockingQueue}, and the timer drains that queue here.
 */
public final class HelpdeskFrame extends JFrame {

    // Colour palette  ─────────────────────────────────────────────────────────
    static final Color BG_DARK       = new Color(15,  17,  26);
    static final Color BG_CARD       = new Color(28,  32,  48);
    static final Color BG_CARD2      = new Color(36,  42,  60);
    static final Color ACCENT_BLUE   = new Color(99, 155, 255);
    static final Color ACCENT_GREEN  = new Color(80, 220, 140);
    static final Color ACCENT_ORANGE = new Color(255, 170,  60);
    static final Color ACCENT_RED    = new Color(255,  80,  80);
    static final Color ACCENT_PURPLE = new Color(180, 130, 255);
    static final Color TEXT_PRIMARY  = new Color(230, 235, 255);
    static final Color TEXT_MUTED    = new Color(140, 150, 180);
    static final Color BORDER_COLOR  = new Color(55,  65,  90);

    // ─────────────────────────────────────────────────────────────────────────

    private final HelpdeskController controller;
    private final DashboardPanel     dashboard;
    private final SyncMonitorPanel   syncMonitor;
    private final HistoryPanel       history;

    private Thread         assistantThread;
    private final Timer    uiTimer;

    /** Auto-incrementing student index for generated names. */
    private final AtomicInteger studentSeq = new AtomicInteger(1);

    // ─────────────────────────────────────────────────────────────────────────

    public HelpdeskFrame(HelpdeskController controller) {
        this.controller = controller;

        setTitle("Smart College Helpdesk — OS Simulation");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(1050, 740);
        setMinimumSize(new Dimension(900, 640));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG_DARK);

        // ---- Sub-panels -------------------------------------------------------
        dashboard   = new DashboardPanel(controller, this);
        syncMonitor = new SyncMonitorPanel(controller);
        history     = new HistoryPanel(controller);

        // ---- Tabbed pane ------------------------------------------------------
        JTabbedPane tabs = buildTabs();
        add(tabs, BorderLayout.CENTER);

        // ---- Header bar -------------------------------------------------------
        add(buildHeader(), BorderLayout.NORTH);

        // ---- EDT timer — drains UiEvent queue every 80 ms --------------------
        uiTimer = new Timer(80, e -> drainEvents());
        uiTimer.start();

        // ---- Start assistant thread -------------------------------------------
        startAssistant();

        // ---- Window close handler ---------------------------------------------
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                doShutdown();
            }
        });
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private JTabbedPane buildTabs() {
        JTabbedPane tabs = new JTabbedPane(JTabbedPane.TOP);
        tabs.setBackground(BG_DARK);
        tabs.setForeground(TEXT_PRIMARY);
        tabs.setFont(new Font("Segoe UI", Font.BOLD, 13));
        tabs.addTab("🏫  Dashboard",          dashboard);
        tabs.addTab("🔒  Sync Monitor",       syncMonitor);
        tabs.addTab("📋  History",            history);
        return tabs;
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(BG_CARD);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, BORDER_COLOR));
        header.setPreferredSize(new Dimension(0, 48));

        JLabel title = new JLabel("  Smart College Helpdesk  —  OS Synchronization Demo");
        title.setFont(new Font("Segoe UI", Font.BOLD, 16));
        title.setForeground(ACCENT_BLUE);
        header.add(title, BorderLayout.WEST);

        JLabel sub = new JLabel("ReentrantLock  |  Semaphore  |  CountDownLatch  |  FIFO Queue   ");
        sub.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        sub.setForeground(TEXT_MUTED);
        header.add(sub, BorderLayout.EAST);
        return header;
    }

    /** Drains all pending UiEvents and routes them to the visible panels. */
    private void drainEvents() {
        UiEvent event;
        while ((event = controller.pollUiEvent()) != null) {
            dashboard.onEvent(event);
            syncMonitor.onEvent(event);
            history.onEvent(event);
        }
        // Lightweight periodic refresh for counters / lock & semaphore widgets
        syncMonitor.periodicRefresh();
    }

    private void startAssistant() {
        assistantThread = new Thread(new AssistantWorker(controller), "AssistantWorker");
        assistantThread.setDaemon(false);
        assistantThread.start();
    }

    /** Called from Dashboard buttons and from window-close. */
    public void addStudent() {
        if (!controller.isRunning()) return;
        int n = studentSeq.getAndIncrement();
        String id   = String.format("S%03d", n);
        String name = "Student-" + n;
        Request req = new Request(id, name, RequestType.randomType());
        Thread  t   = new Thread(new StudentWorker(controller, req,
                800 + (int)(Math.random() * 1500)), "Worker-" + id);
        t.setDaemon(true);
        t.start();
    }

    /** Submits a burst of 5 students. */
    public void addBurst(int count) {
        for (int i = 0; i < count; i++) {
            addStudent();
            try { Thread.sleep(60); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        }
    }

    /** Shuts down backend, stops the timer, disposes the frame. */
    public void doShutdown() {
        uiTimer.stop();
        controller.shutdown();
        try { if (assistantThread != null) assistantThread.join(2000); }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        dispose();
        System.exit(0);
    }

    /** Resets the simulation: shuts down the old controller, creates a fresh one, restarts. */
    public void doReset() {
        uiTimer.stop();
        controller.shutdown();
        try { if (assistantThread != null) assistantThread.join(1500); }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); }

        // Publish RESET event on old controller so panels clear themselves
        controller.publishEvent(UiEvent.reset());
        drainEvents();

        // Restart with a fresh controller state — reuse existing HelpdeskController
        // instance is not possible (fields are final); restart the assistant thread.
        studentSeq.set(1);
        startAssistant();
        uiTimer.start();
        dashboard.onReset();
        syncMonitor.onReset();
        history.onReset();
    }
}
