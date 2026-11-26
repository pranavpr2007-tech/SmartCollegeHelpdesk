package helpdesk.ui;

import helpdesk.core.HelpdeskController;
import helpdesk.core.UiEvent;
import helpdesk.model.Request;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.List;

import static helpdesk.ui.HelpdeskFrame.*;

/**
 * Screen A — Helpdesk Dashboard.
 *
 * <p>Shows the assistant status card, the three chair slots, control buttons,
 * live counters, and a scrollable activity feed. All Swing mutations happen
 * exclusively on the EDT via {@link #onEvent(UiEvent)} or button listeners.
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

    // ── Activity feed ─────────────────────────────────────────────────────────
    private final DefaultListModel<String> feedModel = new DefaultListModel<>();
    private final JList<String>            feedList  = new JList<>(feedModel);

    // ── Buttons ───────────────────────────────────────────────────────────────
    private final JButton btnAdd    = actionButton("➕  Add Student",        ACCENT_BLUE);
    private final JButton btnBurst  = actionButton("🚀  Generate 5 Students", ACCENT_PURPLE);
    private final JButton btnReset  = actionButton("🔄  Reset",               ACCENT_ORANGE);
    private final JButton btnStop   = actionButton("⛔  Stop",                ACCENT_RED);

    // ─────────────────────────────────────────────────────────────────────────

    public DashboardPanel(HelpdeskController controller, HelpdeskFrame frame) {
        this.controller = controller;
        this.frame      = frame;
        setLayout(new BorderLayout(10, 10));
        setBackground(BG_DARK);
        setBorder(new EmptyBorder(14, 14, 14, 14));

        assistantCard = buildAssistantCard();
        add(buildTop(), BorderLayout.NORTH);
        add(buildCenter(), BorderLayout.CENTER);
        add(buildFeed(), BorderLayout.EAST);

        wireButtons();
    }

    // ── Layout builders ───────────────────────────────────────────────────────

    private JPanel buildTop() {
        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.setBackground(BG_DARK);

        // assistant card
        top.add(assistantCard, BorderLayout.WEST);

        // counter row
        JPanel counters = new JPanel(new GridLayout(1, 5, 8, 0));
        counters.setBackground(BG_DARK);
        counters.add(counterCard("ARRIVALS",  lblArrivals,  ACCENT_BLUE));
        counters.add(counterCard("ACCEPTED",  lblAccepted,  ACCENT_GREEN));
        counters.add(counterCard("REJECTED",  lblRejected,  ACCENT_RED));
        counters.add(counterCard("COMPLETED", lblCompleted, ACCENT_PURPLE));
        counters.add(counterCard("WAITING",   lblWaiting,   ACCENT_ORANGE));
        top.add(counters, BorderLayout.CENTER);

        return top;
    }

    private JPanel buildCenter() {
        JPanel center = new JPanel(new BorderLayout(0, 10));
        center.setBackground(BG_DARK);

        // Chair row
        JPanel chairRow = new JPanel(new GridLayout(1, CHAIRS, 12, 0));
        chairRow.setBackground(BG_DARK);
        for (int i = 0; i < CHAIRS; i++) {
            chairs[i] = new ChairSlot(i + 1);
            chairRow.add(chairs[i]);
        }

        JLabel chairTitle = sectionLabel("⏳  Waiting Chairs  (max " + CHAIRS + ")");
        JPanel chairSection = titled(chairTitle, chairRow);
        center.add(chairSection, BorderLayout.CENTER);

        // Button bar
        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        btnBar.setBackground(BG_DARK);
        btnBar.add(btnAdd);
        btnBar.add(btnBurst);
        btnBar.add(btnReset);
        btnBar.add(btnStop);
        center.add(btnBar, BorderLayout.SOUTH);

        return center;
    }

    private JPanel buildFeed() {
        feedList.setBackground(BG_CARD);
        feedList.setForeground(TEXT_PRIMARY);
        feedList.setFont(new Font("Monospaced", Font.PLAIN, 11));
        feedList.setSelectionBackground(BG_CARD2);
        feedList.setCellRenderer(new FeedRenderer());

        JScrollPane scroll = new JScrollPane(feedList);
        scroll.setPreferredSize(new Dimension(300, 0));
        scroll.setBackground(BG_CARD);
        scroll.getViewport().setBackground(BG_CARD);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER_COLOR));

        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBackground(BG_DARK);
        panel.add(sectionLabel("📜  Live Activity Feed"), BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildAssistantCard() {
        JPanel card = card();
        card.setPreferredSize(new Dimension(240, 110));
        card.setLayout(new GridBagLayout());

        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(2, 8, 2, 8);
        g.gridx  = 0; g.gridy = 0; g.anchor = GridBagConstraints.CENTER;

        JLabel icon = new JLabel("🧑‍💼");
        icon.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 32));
        card.add(icon, g);

        g.gridy = 1;
        assistantStatusLabel.setForeground(ACCENT_GREEN);
        card.add(assistantStatusLabel, g);

        g.gridy = 2;
        assistantSubLabel.setForeground(TEXT_MUTED);
        card.add(assistantSubLabel, g);

        return card;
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
        feedModel.clear();
        lblArrivals.setText("0"); lblAccepted.setText("0");
        lblRejected.setText("0"); lblCompleted.setText("0"); lblWaiting.setText("0");
    }

    // ── State updaters ────────────────────────────────────────────────────────

    private void setAssistantServing(UiEvent e) {
        assistantStatusLabel.setText("SERVING");
        assistantStatusLabel.setForeground(ACCENT_ORANGE);
        String desc = e.getStudentName() != null
                ? e.getStudentName() + " — " + (e.getRequestType() != null ? e.getRequestType().getDisplayName() : "")
                : "—";
        assistantSubLabel.setText(desc);
        assistantCard.setBackground(new Color(60, 40, 10));
    }

    private void setAssistantSleeping() {
        assistantStatusLabel.setText("SLEEPING");
        assistantStatusLabel.setForeground(TEXT_MUTED);
        assistantSubLabel.setText("No student being served");
        assistantCard.setBackground(BG_CARD);
        // Check if queue non-empty → idle
        if (!controller.getQueueSnapshot().isEmpty()) setAssistantIdle();
    }

    private void setAssistantIdle() {
        assistantStatusLabel.setText("IDLE");
        assistantStatusLabel.setForeground(ACCENT_BLUE);
        assistantSubLabel.setText("Waiting to pick up next…");
        assistantCard.setBackground(BG_CARD2);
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

    private void feed(UiEvent event) {
        String msg = formatFeed(event);
        feedModel.add(0, msg);
        if (feedModel.size() > 200) feedModel.removeElementAt(feedModel.size() - 1);
        feedList.ensureIndexIsVisible(0);
    }

    private String formatFeed(UiEvent event) {
        long ms = event.getTimestampMillis();
        long s  = (ms / 1000) % 60, m = (ms / 60_000) % 60, h = (ms / 3_600_000) % 24;
        return String.format("[%02d:%02d:%02d] %s", h, m, s, event.getMessage());
    }

    // ── Buttons ───────────────────────────────────────────────────────────────

    private void wireButtons() {
        btnAdd.addActionListener(e -> frame.addStudent());
        btnBurst.addActionListener(e -> new Thread(() -> frame.addBurst(5), "BurstThread").start());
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

    private static JButton actionButton(String text, Color accent) {
        JButton b = new JButton(text);
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setBackground(accent.darker().darker());
        b.setForeground(Color.WHITE);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(accent.darker(), 1, true),
                new EmptyBorder(6, 14, 6, 14)));
        b.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseEntered(java.awt.event.MouseEvent e) { b.setBackground(accent.darker()); }
            public void mouseExited (java.awt.event.MouseEvent e) { b.setBackground(accent.darker().darker()); }
        });
        return b;
    }

    // ── Inner classes ─────────────────────────────────────────────────────────

    /** One waiting-chair slot widget. */
    private static final class ChairSlot extends JPanel {
        private final JLabel indexLabel;
        private final JLabel nameLabel;
        private final JLabel typeLabel;
        private final JLabel statusDot;
        private boolean occupied = false;

        ChairSlot(int index) {
            setLayout(new GridBagLayout());
            setBackground(BG_CARD);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER_COLOR, 1, true),
                    new EmptyBorder(10, 10, 10, 10)));
            setPreferredSize(new Dimension(0, 120));

            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(3, 4, 3, 4);
            g.gridx = 0; g.anchor = GridBagConstraints.CENTER;

            indexLabel = new JLabel("Chair " + index);
            indexLabel.setFont(new Font("Segoe UI", Font.BOLD, 11));
            indexLabel.setForeground(TEXT_MUTED);
            g.gridy = 0; add(indexLabel, g);

            statusDot = new JLabel("●");
            statusDot.setFont(new Font("Segoe UI", Font.PLAIN, 28));
            statusDot.setForeground(BORDER_COLOR);
            g.gridy = 1; add(statusDot, g);

            nameLabel = new JLabel("Available");
            nameLabel.setFont(new Font("Segoe UI", Font.BOLD, 13));
            nameLabel.setForeground(TEXT_MUTED);
            g.gridy = 2; add(nameLabel, g);

            typeLabel = new JLabel("");
            typeLabel.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            typeLabel.setForeground(TEXT_MUTED);
            g.gridy = 3; add(typeLabel, g);
        }

        void setOccupied(Request r) {
            if (!occupied) { occupied = true; repaintCard(true); }
            nameLabel.setText(r.getStudentName());
            typeLabel.setText(r.getRequestType().getDisplayName());
            statusDot.setForeground(ACCENT_ORANGE);
        }

        void setEmpty() {
            if (occupied) { occupied = false; repaintCard(false); }
            nameLabel.setText("Available");
            typeLabel.setText("");
            statusDot.setForeground(BORDER_COLOR);
        }

        private void repaintCard(boolean fill) {
            setBackground(fill ? new Color(50, 40, 10) : BG_CARD);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(fill ? ACCENT_ORANGE : BORDER_COLOR, fill ? 2 : 1, true),
                    new EmptyBorder(10, 10, 10, 10)));
        }
    }

    /** Custom renderer that colour-codes feed entries by keyword. */
    private static final class FeedRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                int index, boolean sel, boolean foc) {
            JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, sel, foc);
            String s = (String) value;
            l.setBackground(sel ? BG_CARD2 : BG_CARD);
            l.setForeground(feedColor(s));
            l.setBorder(new EmptyBorder(2, 6, 2, 6));
            return l;
        }

        private static Color feedColor(String s) {
            if (s.contains("ACCEPTED") || s.contains("DONE"))     return ACCENT_GREEN;
            if (s.contains("REJECTED"))                            return ACCENT_RED;
            if (s.contains("SERVING") || s.contains("STARTED"))   return ACCENT_ORANGE;
            if (s.contains("SLEEPING") || s.contains("SHUTDOWN"))  return TEXT_MUTED;
            if (s.contains("CALLED") || s.contains("ARRIVED"))    return ACCENT_BLUE;
            return TEXT_PRIMARY;
        }
    }
}
