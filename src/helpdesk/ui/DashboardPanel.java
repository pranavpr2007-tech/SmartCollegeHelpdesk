package helpdesk.ui;

import helpdesk.core.HelpdeskController;
import helpdesk.core.UiEvent;
import helpdesk.model.Request;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.text.*;
import java.awt.*;
import java.util.List;

import static helpdesk.ui.HelpdeskFrame.*;

/**
 * Screen A — Helpdesk Dashboard.
 *
 * <p>Shows the assistant status card, the three chair slots, control buttons,
 * live counters, and a scrollable activity feed. All Swing mutations happen
 * exclusively on the EDT via {@link #onEvent(UiEvent)} or button listeners.
 *
 * <h2>Fix Summary (applied in this version)</h2>
 * <ol>
 *   <li>Activity Feed — JTextPane with styled text in JScrollPane; auto-scrolls.</li>
 *   <li>Assistant Card — coloured left-border accent changes with SLEEPING/SERVING/IDLE.</li>
 *   <li>Counter Colours — COMPLETED=green, WAITING=muted; semantically correct.</li>
 *   <li>Chair Cards — height 100px, no status dot, cleaner vertical layout.</li>
 *   <li>Feed Panel Separation — left border + darker BG_CARD2 background.</li>
 *   <li>Button Bar Grouping — primary group left, destructive group right.</li>
 *   <li>Speed Slider — wired to controller; burst delay independent.</li>
 *   <li>Navy Blue Palette — driven by constants in HelpdeskFrame.</li>
 * </ol>
 */
public final class DashboardPanel extends JPanel {

    private final HelpdeskController controller;
    private final HelpdeskFrame      frame;

    // ── Assistant card ────────────────────────────────────────────────────────
    private final JLabel assistantStatusLabel = boldLabel("SLEEPING", 22);
    private final JLabel assistantSubLabel    = plainLabel("No student being served", 12);
    private final JPanel assistantCard;

    // ── Chair slots ───────────────────────────────────────────────────────────
    private static final int CHAIRS = 3;
    private final ChairSlot[] chairs = new ChairSlot[CHAIRS];

    // ── Counters ──────────────────────────────────────────────────────────────
    private final JLabel lblArrivals  = counterValue("0");
    private final JLabel lblAccepted  = counterValue("0");
    private final JLabel lblRejected  = counterValue("0");
    private final JLabel lblCompleted = counterValue("0");
    private final JLabel lblWaiting   = counterValue("0");

    // ── Activity feed — Fix 1: JTextPane in JScrollPane ──────────────────────
    private final JTextPane feedPane    = new JTextPane();
    private final JScrollPane feedScroll;

    // ── Buttons & Speed Slider ────────────────────────────────────────────────
    private final JButton btnAdd    = primaryButton("+ Add Student",     ACCENT_BLUE);
    private final JButton btnBurst  = primaryButton("Generate 5 Students", ACCENT_PURPLE);
    private final JButton btnReset  = neutralButton("Reset");
    private final JButton btnStop   = destructiveButton("Stop");

    private final JSlider speedSlider = new JSlider(500, 5000, 2000);
    private final JLabel  speedLabel  = new JLabel("Service Speed: 2.0s per student");

    // ── Assistant card border panel (Fix 2) ───────────────────────────────────
    private final JPanel assistantBorderPanel;

    // ─────────────────────────────────────────────────────────────────────────

    public DashboardPanel(HelpdeskController controller, HelpdeskFrame frame) {
        this.controller = controller;
        this.frame      = frame;
        setLayout(new BorderLayout(10, 10));
        setBackground(BG_DARK);
        setBorder(new EmptyBorder(14, 14, 14, 14));

        assistantCard        = buildAssistantCard();
        assistantBorderPanel = wrapWithBorder(assistantCard, ACCENT_ORANGE);  // starts SLEEPING

        feedScroll = buildScrollFeed();

        add(buildTop(),    BorderLayout.NORTH);
        add(buildCenter(), BorderLayout.CENTER);
        add(buildFeed(),   BorderLayout.EAST);

        wireButtons();
    }

    // ── Layout builders ───────────────────────────────────────────────────────

    private JPanel buildTop() {
        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.setBackground(BG_DARK);

        // assistant card with border panel
        top.add(assistantBorderPanel, BorderLayout.WEST);

        // Fix 3: counter colours — COMPLETED=green, WAITING=TEXT_MUTED
        JPanel counters = new JPanel(new GridLayout(1, 5, 8, 0));
        counters.setBackground(BG_DARK);
        counters.add(counterCard("ARRIVALS",  lblArrivals,  ACCENT_BLUE));
        counters.add(counterCard("ACCEPTED",  lblAccepted,  ACCENT_GREEN));
        counters.add(counterCard("REJECTED",  lblRejected,  ACCENT_RED));
        counters.add(counterCard("COMPLETED", lblCompleted, ACCENT_GREEN));   // was ACCENT_PURPLE
        counters.add(counterCard("WAITING",   lblWaiting,   TEXT_MUTED));     // was ACCENT_ORANGE

        // Initial foreground colours for labels (Fix 3)
        lblCompleted.setForeground(ACCENT_GREEN);
        lblWaiting.setForeground(TEXT_MUTED);

        top.add(counters, BorderLayout.CENTER);
        return top;
    }

    private JPanel buildCenter() {
        JPanel center = new JPanel(new BorderLayout(0, 10));
        center.setBackground(BG_DARK);

        // Fix 4: chair height 100px, no status dot — handled inside ChairSlot
        JPanel chairRow = new JPanel(new GridLayout(1, CHAIRS, 12, 0));
        chairRow.setBackground(BG_DARK);
        for (int i = 0; i < CHAIRS; i++) {
            chairs[i] = new ChairSlot(i + 1);
            chairRow.add(chairs[i]);
        }

        JLabel chairTitle = sectionLabel("Waiting Chairs  (max " + CHAIRS + ")");
        JPanel chairSection = titled(chairTitle, chairRow);
        center.add(chairSection, BorderLayout.CENTER);

        // Fix 6: button bar — primary group left, destructive group right
        JPanel controlsArea = new JPanel(new BorderLayout(0, 10));
        controlsArea.setBackground(BG_DARK);
        controlsArea.add(buildButtonBar(), BorderLayout.NORTH);
        controlsArea.add(buildSpeedPanel(), BorderLayout.SOUTH);
        center.add(controlsArea, BorderLayout.SOUTH);

        return center;
    }

    /** Fix 6: two logical groups separated by a strut. */
    private JPanel buildButtonBar() {
        JPanel bar = new JPanel(new BorderLayout(0, 0));
        bar.setBackground(BG_DARK);

        // Primary group: Add + Burst
        JPanel primaryGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        primaryGroup.setBackground(BG_DARK);
        primaryGroup.add(btnAdd);
        primaryGroup.add(btnBurst);

        // Destructive group: Reset + Stop
        JPanel destructiveGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        destructiveGroup.setBackground(BG_DARK);
        destructiveGroup.add(btnReset);
        destructiveGroup.add(btnStop);

        bar.add(primaryGroup,    BorderLayout.WEST);
        bar.add(destructiveGroup, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildSpeedPanel() {
        JPanel panel = card();
        panel.setLayout(new BorderLayout(12, 4));

        speedLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        speedLabel.setForeground(ACCENT_BLUE);
        panel.add(speedLabel, BorderLayout.NORTH);

        speedSlider.setInverted(true);
        speedSlider.setBackground(BG_CARD);
        speedSlider.setForeground(TEXT_MUTED);
        speedSlider.setMajorTickSpacing(1500);
        speedSlider.setMinorTickSpacing(500);
        speedSlider.setPaintTicks(true);

        JPanel sliderRow = new JPanel(new BorderLayout(8, 0));
        sliderRow.setBackground(BG_CARD);

        JLabel slowLbl = new JLabel("Slow (5.0s)");
        slowLbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        slowLbl.setForeground(TEXT_MUTED);

        JLabel fastLbl = new JLabel("Fast (0.5s)");
        fastLbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        fastLbl.setForeground(TEXT_MUTED);

        sliderRow.add(slowLbl, BorderLayout.WEST);
        sliderRow.add(speedSlider, BorderLayout.CENTER);
        sliderRow.add(fastLbl, BorderLayout.EAST);

        panel.add(sliderRow, BorderLayout.CENTER);
        return panel;
    }

    /** Fix 1 + Fix 5: JScrollPane with JTextPane; left-border separator. */
    private JPanel buildFeed() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        // Fix 5: distinct background + left matte border to separate from chair area
        panel.setBackground(BG_CARD2);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, BORDER_COLOR),
                new EmptyBorder(12, 12, 12, 12)));

        JLabel header = new JLabel("Live Activity Feed");
        header.setFont(new Font("Segoe UI", Font.BOLD, 13));
        header.setForeground(TEXT_PRIMARY);
        panel.add(header, BorderLayout.NORTH);

        panel.add(feedScroll, BorderLayout.CENTER);
        return panel;
    }

    /** Builds the styled JTextPane feed inside a JScrollPane. */
    private JScrollPane buildScrollFeed() {
        feedPane.setEditable(false);
        feedPane.setBackground(BG_CARD);
        feedPane.setForeground(TEXT_PRIMARY);
        feedPane.setFont(new Font("Monospaced", Font.PLAIN, 11));
        feedPane.setCaretColor(TEXT_PRIMARY);

        JScrollPane scroll = new JScrollPane(feedPane);
        scroll.setPreferredSize(new Dimension(300, 0));
        scroll.setBackground(BG_CARD);
        scroll.getViewport().setBackground(BG_CARD);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER_COLOR, 1));
        return scroll;
    }

    private JPanel buildAssistantCard() {
        JPanel card = card();
        card.setPreferredSize(new Dimension(230, 110));
        card.setLayout(new GridBagLayout());

        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(2, 8, 2, 8);
        g.gridx  = 0; g.gridy = 0; g.anchor = GridBagConstraints.CENTER;

        JLabel icon = new JLabel("Assistant");
        icon.setFont(new Font("Segoe UI", Font.BOLD, 13));
        icon.setForeground(TEXT_MUTED);
        card.add(icon, g);

        g.gridy = 1;
        assistantStatusLabel.setForeground(ACCENT_ORANGE);
        card.add(assistantStatusLabel, g);

        g.gridy = 2;
        assistantSubLabel.setForeground(TEXT_MUTED);
        card.add(assistantSubLabel, g);

        return card;
    }

    /**
     * Fix 2: Wraps a card inside a panel that shows a 4-pixel left matte border.
     * The border colour is updated via {@link #updateCardAccent(Color, Color)}.
     */
    private JPanel wrapWithBorder(JPanel inner, Color borderColor) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(BG_DARK);
        wrapper.setBorder(BorderFactory.createMatteBorder(0, 4, 0, 0, borderColor));
        wrapper.add(inner, BorderLayout.CENTER);
        return wrapper;
    }

    // ── Event handler (called on EDT by HelpdeskFrame.drainEvents) ────────────

    public void onEvent(UiEvent event) {
        switch (event.getType()) {
            case REQUEST_ACCEPTED -> {
                refreshQueue();
                updateCounters();
                feed(event);
            }
            case REQUEST_REJECTED -> {
                updateCounters();
                feed(event);
            }
            case STUDENT_CALLED -> {
                refreshQueue();
                feed(event);
            }
            case SERVICE_STARTED -> {
                setAssistantServing(event);
                feed(event);
            }
            case SERVICE_COMPLETED -> {
                setAssistantSleeping();
                refreshQueue();
                updateCounters();
                feed(event);
            }
            case ASSISTANT_SLEEPING -> {
                setAssistantSleeping();
                feed(event);
            }
            case ASSISTANT_IDLE -> {
                setAssistantIdle();
                feed(event);
            }
            case STUDENT_ARRIVED -> feed(event);
            case SHUTDOWN, RESET, INFO -> feed(event);
        }
    }

    public void onReset() {
        setAssistantSleeping();
        for (ChairSlot c : chairs) c.setEmpty();
        // Clear feed
        feedPane.setText("");
        lblArrivals.setText("0"); lblAccepted.setText("0");
        lblRejected.setText("0"); lblCompleted.setText("0"); lblWaiting.setText("0");
    }

    // ── State updaters ────────────────────────────────────────────────────────

    /** Fix 2: SERVING = green left border + dark green tint. */
    private void setAssistantServing(UiEvent e) {
        assistantStatusLabel.setText("SERVING");
        assistantStatusLabel.setForeground(ACCENT_GREEN);
        String desc = e.getStudentName() != null
                ? e.getStudentName() + " — " + (e.getRequestType() != null ? e.getRequestType().getDisplayName() : "")
                : "—";
        assistantSubLabel.setText(desc);
        assistantCard.setBackground(new Color(10, 38, 24));
        updateCardAccent(ACCENT_GREEN, new Color(10, 38, 24));
    }

    /** Fix 2: SLEEPING = amber/orange left border + default card bg. */
    private void setAssistantSleeping() {
        assistantStatusLabel.setText("SLEEPING");
        assistantStatusLabel.setForeground(ACCENT_ORANGE);
        assistantSubLabel.setText("No student being served");
        assistantCard.setBackground(BG_CARD);
        updateCardAccent(ACCENT_ORANGE, BG_CARD);
        // Check if queue non-empty → idle
        if (!controller.getQueueSnapshot().isEmpty()) setAssistantIdle();
    }

    /** Fix 2: IDLE = grey left border + BG_CARD2 tint. */
    private void setAssistantIdle() {
        assistantStatusLabel.setText("IDLE");
        assistantStatusLabel.setForeground(ACCENT_BLUE);
        assistantSubLabel.setText("Waiting to pick up next…");
        assistantCard.setBackground(BG_CARD2);
        updateCardAccent(TEXT_MUTED, BG_CARD2);
    }

    /** Updates the left-border colour of the assistant card wrapper panel. */
    private void updateCardAccent(Color borderColor, Color bgTint) {
        assistantBorderPanel.setBorder(BorderFactory.createMatteBorder(0, 4, 0, 0, borderColor));
        assistantCard.setBackground(bgTint);
        assistantBorderPanel.revalidate();
        assistantBorderPanel.repaint();
    }

    private void refreshQueue() {
        List<Request> snap = controller.getQueueSnapshot();
        for (int i = 0; i < CHAIRS; i++) {
            if (i < snap.size()) chairs[i].setOccupied(snap.get(i));
            else                 chairs[i].setEmpty();
        }
        lblWaiting.setText(String.valueOf(snap.size()));
    }

    private void updateCounters() {
        var c = controller.getCounters();
        lblArrivals .setText(String.valueOf(c.get("totalArrivals")));
        lblAccepted .setText(String.valueOf(c.get("accepted")));
        lblRejected .setText(String.valueOf(c.get("rejected")));
        lblCompleted.setText(String.valueOf(c.get("completed")));
        lblWaiting  .setText(String.valueOf(c.get("queueSize")));
    }

    /**
     * Fix 1: Appends a colour-coded line to the JTextPane feed, then
     * scrolls to the bottom so the latest entry is always visible.
     */
    private void feed(UiEvent event) {
        String msg  = formatFeed(event);
        Color  color = feedColor(msg);
        StyledDocument doc = feedPane.getStyledDocument();
        SimpleAttributeSet attrs = new SimpleAttributeSet();
        StyleConstants.setForeground(attrs, color);
        StyleConstants.setFontFamily(attrs, "Monospaced");
        StyleConstants.setFontSize(attrs, 11);
        try {
            doc.insertString(doc.getLength(), msg + "\n", attrs);
            // Trim to 300 lines
            int lines = doc.getText(0, doc.getLength()).split("\n", -1).length;
            if (lines > 300) {
                // Remove first line
                String text = doc.getText(0, doc.getLength());
                int firstNewline = text.indexOf('\n');
                if (firstNewline >= 0) doc.remove(0, firstNewline + 1);
            }
        } catch (BadLocationException ignored) {}
        // Auto-scroll to bottom
        SwingUtilities.invokeLater(() -> {
            feedPane.setCaretPosition(feedPane.getDocument().getLength());
        });
    }

    private String formatFeed(UiEvent event) {
        long ms = event.getTimestampMillis();
        long s  = (ms / 1000) % 60, m = (ms / 60_000) % 60, h = (ms / 3_600_000) % 24;
        return String.format("[%02d:%02d:%02d] %s", h, m, s, event.getMessage());
    }

    private static Color feedColor(String s) {
        if (s.contains("ACCEPTED") || s.contains("DONE") || s.contains("completed"))
            return ACCENT_GREEN;
        if (s.contains("REJECTED") || s.contains("full"))
            return ACCENT_RED;
        if (s.contains("SERVING") || s.contains("serving") || s.contains("STARTED") || s.contains("est."))
            return ACCENT_ORANGE;
        if (s.contains("SLEEPING") || s.contains("SHUTDOWN"))
            return TEXT_MUTED;
        if (s.contains("CALLED") || s.contains("arrived") || s.contains("ARRIVED"))
            return ACCENT_BLUE;
        return TEXT_PRIMARY;
    }

    /** Called on each EDT timer tick to keep occupied chair wait timers live. */
    public void tickChairTimers() {
        for (ChairSlot c : chairs) c.updateWaitingTime();
    }

    // ── Buttons ───────────────────────────────────────────────────────────────

    private void wireButtons() {
        btnAdd.addActionListener(e -> frame.addStudent());
        btnBurst.addActionListener(e -> frame.addBurst(5));
        speedSlider.addChangeListener(e -> {
            int val = speedSlider.getValue();
            speedLabel.setText(String.format("Service Speed: %.1fs per student", val / 1000.0));
            controller.setServiceDurationMillis(val);
        });
        btnReset.addActionListener(e -> {
            int r = JOptionPane.showConfirmDialog(frame,
                    "Reset the simulation? All threads will be stopped.",
                    "Reset", JOptionPane.YES_NO_OPTION);
            if (r == JOptionPane.YES_OPTION) frame.doReset();
        });
        btnStop.addActionListener(e -> {
            int r = JOptionPane.showConfirmDialog(frame,
                    "Stop and exit the simulation?",
                    "Stop", JOptionPane.YES_NO_OPTION);
            if (r == JOptionPane.YES_OPTION) frame.doShutdown();
        });
    }

    // ── Static factory helpers ────────────────────────────────────────────────

    private static JPanel card() {
        JPanel p = new JPanel();
        p.setBackground(BG_CARD);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR, 1, true),
                new EmptyBorder(8, 8, 8, 8)));
        return p;
    }

    private static JPanel titled(JLabel title, JComponent body) {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(BG_DARK);
        p.add(title, BorderLayout.NORTH);
        p.add(body,  BorderLayout.CENTER);
        return p;
    }

    private static JPanel counterCard(String label, JLabel valueLabel, Color accent) {
        JPanel p = card();
        p.setLayout(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(2, 4, 2, 4);
        g.gridx = 0; g.gridy = 0; g.anchor = GridBagConstraints.CENTER;
        valueLabel.setForeground(accent);
        p.add(valueLabel, g);
        g.gridy = 1;
        JLabel lbl = new JLabel(label);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 10));
        lbl.setForeground(TEXT_MUTED);
        p.add(lbl, g);
        return p;
    }

    private static JLabel boldLabel(String text, int size) {
        JLabel l = new JLabel(text, SwingConstants.CENTER);
        l.setFont(new Font("Segoe UI", Font.BOLD, size));
        return l;
    }

    private static JLabel plainLabel(String text, int size) {
        JLabel l = new JLabel(text, SwingConstants.CENTER);
        l.setFont(new Font("Segoe UI", Font.PLAIN, size));
        return l;
    }

    private static JLabel counterValue(String v) {
        JLabel l = new JLabel(v, SwingConstants.CENTER);
        l.setFont(new Font("Segoe UI", Font.BOLD, 28));
        return l;
    }

    private static JLabel sectionLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 13));
        l.setForeground(TEXT_PRIMARY);
        l.setBorder(new EmptyBorder(4, 0, 4, 0));
        return l;
    }

    /** Fix 6: Primary button — accent-coloured darker background. */
    private static JButton primaryButton(String text, Color accent) {
        JButton b = new JButton(text);
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setBackground(accent.darker().darker());
        b.setForeground(Color.WHITE);
        b.setFocusPainted(false);
        b.setOpaque(true);
        b.setBorderPainted(true);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(accent.darker(), 1, true),
                new EmptyBorder(7, 16, 7, 16)));
        b.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseEntered(java.awt.event.MouseEvent e) { b.setBackground(accent.darker()); }
            public void mouseExited (java.awt.event.MouseEvent e) { b.setBackground(accent.darker().darker()); }
        });
        return b;
    }

    /** Fix 6: Neutral (grey) button for Reset. */
    private static JButton neutralButton(String text) {
        Color base = new Color(60, 70, 100);
        JButton b = new JButton(text);
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setBackground(base);
        b.setForeground(new Color(200, 210, 240));
        b.setFocusPainted(false);
        b.setOpaque(true);
        b.setBorderPainted(true);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(80, 95, 135), 1, true),
                new EmptyBorder(7, 16, 7, 16)));
        b.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseEntered(java.awt.event.MouseEvent e) { b.setBackground(base.brighter()); }
            public void mouseExited (java.awt.event.MouseEvent e) { b.setBackground(base); }
        });
        return b;
    }

    /** Fix 6: Destructive (solid red) button for Stop. */
    private static JButton destructiveButton(String text) {
        Color base = new Color(180, 30, 30);
        JButton b = new JButton(text);
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setBackground(base);
        b.setForeground(Color.WHITE);
        b.setFocusPainted(false);
        b.setOpaque(true);
        b.setBorderPainted(true);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(220, 50, 50), 1, true),
                new EmptyBorder(7, 16, 7, 16)));
        b.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseEntered(java.awt.event.MouseEvent e) { b.setBackground(new Color(210, 50, 50)); }
            public void mouseExited (java.awt.event.MouseEvent e) { b.setBackground(base); }
        });
        return b;
    }

    // ── Inner class: ChairSlot (Fix 4) ────────────────────────────────────────

    /**
     * Fix 4: Compact waiting-chair widget — 100px height, no status dot.
     * Shows Chair label + "Available" when empty; name + type + wait timer when occupied.
     */
    private static final class ChairSlot extends JPanel {
        private final JLabel indexLabel;
        private final JLabel nameLabel;
        private final JLabel typeLabel;
        private final JLabel waitingLabel;
        private boolean occupied = false;
        private Request currentRequest = null;
        private long    occupiedAtMillis = 0L;

        ChairSlot(int index) {
            setLayout(new GridBagLayout());
            setBackground(BG_CARD);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER_COLOR, 1, true),
                    new EmptyBorder(8, 10, 8, 10)));
            setPreferredSize(new Dimension(0, 100));  // Fix 4: 100px, was 140px

            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(2, 4, 2, 4);
            g.gridx = 0; g.anchor = GridBagConstraints.CENTER;

            indexLabel = new JLabel("Chair " + index);
            indexLabel.setFont(new Font("Segoe UI", Font.BOLD, 11));
            indexLabel.setForeground(TEXT_MUTED);
            g.gridy = 0; add(indexLabel, g);

            // Fix 4: no statusDot — directly show name/available text
            nameLabel = new JLabel("Available");
            nameLabel.setFont(new Font("Segoe UI", Font.BOLD, 13));
            nameLabel.setForeground(TEXT_MUTED);
            g.gridy = 1; add(nameLabel, g);

            typeLabel = new JLabel("");
            typeLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            typeLabel.setForeground(TEXT_MUTED);
            g.gridy = 2; add(typeLabel, g);

            waitingLabel = new JLabel("");
            waitingLabel.setFont(new Font("Segoe UI", Font.BOLD, 11));
            waitingLabel.setForeground(ACCENT_BLUE);
            waitingLabel.setVisible(false);
            g.gridy = 3; add(waitingLabel, g);
        }

        void setOccupied(Request r) {
            if (!occupied) { occupied = true; repaintCard(true); }
            if (this.currentRequest != r) {
                this.currentRequest  = r;
                this.occupiedAtMillis = r.getArrivalTimeMillis();
            }
            nameLabel.setText(r.getStudentName());
            nameLabel.setForeground(TEXT_PRIMARY);
            typeLabel.setText(r.getRequestType().getDisplayName());
            waitingLabel.setVisible(true);
            updateWaitingTime();
        }

        void setEmpty() {
            if (occupied) { occupied = false; repaintCard(false); }
            this.currentRequest  = null;
            this.occupiedAtMillis = 0L;
            nameLabel.setText("Available");
            nameLabel.setForeground(TEXT_MUTED);
            typeLabel.setText("");
            waitingLabel.setText("");
            waitingLabel.setVisible(false);
        }

        void updateWaitingTime() {
            if (occupied && occupiedAtMillis > 0L) {
                long elapsedSec = Math.max(0L, (System.currentTimeMillis() - occupiedAtMillis) / 1000L);
                waitingLabel.setText("Waiting: " + elapsedSec + "s");
            }
        }

        private void repaintCard(boolean fill) {
            setBackground(fill ? new Color(16, 30, 60) : BG_CARD);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(fill ? ACCENT_BLUE : BORDER_COLOR, fill ? 2 : 1, true),
                    new EmptyBorder(8, 10, 8, 10)));
        }
    }
}
