package helpdesk.ui;

import helpdesk.core.HelpdeskController;
import helpdesk.core.UiEvent;
import helpdesk.model.RequestStatus;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static helpdesk.ui.HelpdeskFrame.*;

/**
 * Screen C — History Panel.
 *
 * <p>Displays a sortable, filterable table of every request with:
 * student ID, name, type, arrival time, service-start time, completion time,
 * waiting duration, service duration, and outcome (COMPLETED / REJECTED).
 *
 * <p>All rows are added on the EDT via {@link #onEvent(UiEvent)}.
 */
public final class HistoryPanel extends JPanel {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final String[] COLUMNS = {
        "Request ID", "Student", "Type",
        "Arrived", "Called", "Done",
        "Wait (ms)", "Service (ms)", "Outcome"
    };

    private final DefaultTableModel tableModel;
    private final JTable            table;
    private final TableRowSorter<DefaultTableModel> sorter;

    // Filter state
    private static final int FILTER_ALL       = 0;
    private static final int FILTER_COMPLETED = 1;
    private static final int FILTER_REJECTED  = 2;

    private final JToggleButton btnAll       = filterBtn("All",        ACCENT_BLUE);
    private final JToggleButton btnCompleted = filterBtn("Completed ✓", ACCENT_GREEN);
    private final JToggleButton btnRejected  = filterBtn("Rejected ✗",  ACCENT_RED);
    private final ButtonGroup   filterGroup  = new ButtonGroup();

    // Summary labels
    private final JLabel lblTotal     = summaryVal("0");
    private final JLabel lblCompleted = summaryVal("0");
    private final JLabel lblRejected  = summaryVal("0");
    private final JLabel lblAvgWait   = summaryVal("—");
    private final JLabel lblAvgSvc    = summaryVal("—");

    // Accumulators for averages
    private long totalWaitMs  = 0;
    private long totalSvcMs   = 0;
    private int  completedCnt = 0;
    private int  rejectedCnt  = 0;

    // ─────────────────────────────────────────────────────────────────────────

    public HistoryPanel(HelpdeskController controller) {
        setLayout(new BorderLayout(10, 10));
        setBackground(BG_DARK);
        setBorder(new EmptyBorder(14, 14, 14, 14));

        tableModel = new DefaultTableModel(COLUMNS, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };

        table = new JTable(tableModel);
        styleTable();

        sorter = new TableRowSorter<>(tableModel);
        table.setRowSorter(sorter);

        add(buildToolbar(),   BorderLayout.NORTH);
        add(buildTablePanel(), BorderLayout.CENTER);
        add(buildSummaryBar(), BorderLayout.SOUTH);
    }

    // ── Layout ────────────────────────────────────────────────────────────────

    private JPanel buildToolbar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        bar.setBackground(BG_CARD);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                new EmptyBorder(4, 8, 4, 8)));

        JLabel lbl = new JLabel("Filter: ");
        lbl.setForeground(TEXT_MUTED);
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
        bar.add(lbl);

        filterGroup.add(btnAll);
        filterGroup.add(btnCompleted);
        filterGroup.add(btnRejected);
        btnAll.setSelected(true);

        bar.add(btnAll);
        bar.add(btnCompleted);
        bar.add(btnRejected);

        JButton btnClear = new JButton("🗑  Clear");
        btnClear.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        btnClear.setBackground(BG_CARD2);
        btnClear.setForeground(TEXT_MUTED);
        btnClear.setFocusPainted(false);
        btnClear.setBorder(new EmptyBorder(5, 12, 5, 12));
        btnClear.addActionListener(e -> onReset());

        bar.add(Box.createHorizontalStrut(20));
        bar.add(btnClear);

        btnAll.addActionListener(e -> applyFilter(FILTER_ALL));
        btnCompleted.addActionListener(e -> applyFilter(FILTER_COMPLETED));
        btnRejected.addActionListener(e -> applyFilter(FILTER_REJECTED));

        return bar;
    }

    private JScrollPane buildTablePanel() {
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBackground(BG_CARD);
        scroll.getViewport().setBackground(BG_CARD);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER_COLOR));
        return scroll;
    }

    private JPanel buildSummaryBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 24, 6));
        bar.setBackground(BG_CARD);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR),
                new EmptyBorder(4, 10, 4, 10)));

        bar.add(summaryItem("Total", lblTotal, ACCENT_BLUE));
        bar.add(sep());
        bar.add(summaryItem("Completed", lblCompleted, ACCENT_GREEN));
        bar.add(sep());
        bar.add(summaryItem("Rejected", lblRejected, ACCENT_RED));
        bar.add(sep());
        bar.add(summaryItem("Avg Wait", lblAvgWait, ACCENT_ORANGE));
        bar.add(sep());
        bar.add(summaryItem("Avg Service", lblAvgSvc, ACCENT_PURPLE));
        return bar;
    }

    // ── Event handler ─────────────────────────────────────────────────────────

    public void onEvent(UiEvent event) {
        switch (event.getType()) {
            case REQUEST_REJECTED -> addRow(event, RequestStatus.REJECTED);
            case SERVICE_COMPLETED -> updateCompletedRow(event);
            case REQUEST_ACCEPTED -> addPendingRow(event);
            default -> {}
        }
    }

    public void onReset() {
        tableModel.setRowCount(0);
        totalWaitMs = 0; totalSvcMs = 0; completedCnt = 0; rejectedCnt = 0;
        lblTotal.setText("0"); lblCompleted.setText("0"); lblRejected.setText("0");
        lblAvgWait.setText("—"); lblAvgSvc.setText("—");
    }

    // ── Row management ────────────────────────────────────────────────────────

    /** Adds a pending row when a request is accepted. */
    private void addPendingRow(UiEvent e) {
        tableModel.insertRow(0, new Object[]{
            "REQ-?",
            e.getStudentName() != null ? e.getStudentName() + " [" + e.getStudentId() + "]" : "—",
            e.getRequestType() != null ? e.getRequestType().getDisplayName() : "—",
            formatTime(e.getTimestampMillis()),
            "—", "—", "—", "—",
            "WAITING"
        });
        updateSummary();
    }

    /** Adds a rejected row (no prior pending row needed). */
    private void addRow(UiEvent e, RequestStatus status) {
        rejectedCnt++;
        tableModel.insertRow(0, new Object[]{
            "REJ",
            e.getStudentName() != null ? e.getStudentName() + " [" + e.getStudentId() + "]" : "—",
            e.getRequestType() != null ? e.getRequestType().getDisplayName() : "—",
            formatTime(e.getTimestampMillis()),
            "—", formatTime(e.getTimestampMillis()),
            "—", "—",
            status.getDisplayName().toUpperCase()
        });
        lblRejected.setText(String.valueOf(rejectedCnt));
        updateSummary();
    }

    /** Finds the first WAITING row for this student and fills in completion data. */
    private void updateCompletedRow(UiEvent e) {
        completedCnt++;
        String studentKey = e.getStudentName() != null
                ? e.getStudentName() + " [" + e.getStudentId() + "]"
                : null;
        for (int row = 0; row < tableModel.getRowCount(); row++) {
            if ("WAITING".equals(tableModel.getValueAt(row, 8))
                    && studentKey != null
                    && studentKey.equals(tableModel.getValueAt(row, 1))) {
                tableModel.setValueAt(formatTime(e.getTimestampMillis()), row, 5);
                tableModel.setValueAt("COMPLETED", row, 8);
                break;
            }
        }
        lblCompleted.setText(String.valueOf(completedCnt));
        updateSummary();
    }

    private void updateSummary() {
        int total = tableModel.getRowCount();
        lblTotal.setText(String.valueOf(total));
    }

    // ── Filtering ─────────────────────────────────────────────────────────────

    private void applyFilter(int mode) {
        if (mode == FILTER_ALL) {
            sorter.setRowFilter(null);
        } else {
            String keyword = (mode == FILTER_COMPLETED) ? "COMPLETED" : "REJECTED";
            sorter.setRowFilter(RowFilter.regexFilter("(?i)" + keyword, 8));
        }
    }

    // ── Styling ───────────────────────────────────────────────────────────────

    private void styleTable() {
        table.setBackground(BG_CARD);
        table.setForeground(TEXT_PRIMARY);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setRowHeight(26);
        table.setGridColor(BORDER_COLOR);
        table.setSelectionBackground(BG_CARD2);
        table.setSelectionForeground(TEXT_PRIMARY);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.getTableHeader().setBackground(BG_CARD2);
        table.getTableHeader().setForeground(TEXT_MUTED);
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 11));
        table.getTableHeader().setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_COLOR));
        table.setDefaultRenderer(Object.class, new HistoryRenderer());

        // Column widths
        int[] widths = {70, 160, 120, 80, 80, 80, 80, 90, 90};
        for (int i = 0; i < widths.length; i++)
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static String formatTime(long epochMs) {
        return LocalTime.ofInstant(Instant.ofEpochMilli(epochMs),
                ZoneId.systemDefault()).format(TIME_FMT);
    }

    private static JToggleButton filterBtn(String text, Color accent) {
        JToggleButton b = new JToggleButton(text);
        b.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        b.setBackground(BG_CARD2);
        b.setForeground(accent);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(accent.darker(), 1, true),
                new EmptyBorder(4, 12, 4, 12)));
        return b;
    }

    private static JLabel summaryVal(String v) {
        JLabel l = new JLabel(v);
        l.setFont(new Font("Segoe UI", Font.BOLD, 14));
        l.setForeground(TEXT_PRIMARY);
        return l;
    }

    private static JPanel summaryItem(String label, JLabel value, Color accent) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        p.setBackground(BG_CARD);
        JLabel lbl = new JLabel(label + ": ");
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lbl.setForeground(TEXT_MUTED);
        value.setForeground(accent);
        p.add(lbl);
        p.add(value);
        return p;
    }

    private static JSeparator sep() {
        JSeparator s = new JSeparator(JSeparator.VERTICAL);
        s.setPreferredSize(new Dimension(1, 20));
        s.setForeground(BORDER_COLOR);
        return s;
    }

    // ── Custom renderer ───────────────────────────────────────────────────────

    private static final class HistoryRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean sel, boolean foc, int row, int col) {
            JLabel l = (JLabel) super.getTableCellRendererComponent(table, value, sel, foc, row, col);
            l.setBorder(new EmptyBorder(0, 8, 0, 8));

            String outcome = (String) table.getModel()
                    .getValueAt(table.convertRowIndexToModel(row), 8);

            if (sel) {
                l.setBackground(BG_CARD2);
                l.setForeground(TEXT_PRIMARY);
                return l;
            }

            l.setBackground(row % 2 == 0 ? BG_CARD : BG_CARD2);

            if (col == 8) { // Outcome column
                switch (String.valueOf(value)) {
                    case "COMPLETED" -> { l.setForeground(ACCENT_GREEN); l.setFont(l.getFont().deriveFont(Font.BOLD)); }
                    case "REJECTED"  -> { l.setForeground(ACCENT_RED);   l.setFont(l.getFont().deriveFont(Font.BOLD)); }
                    case "WAITING"   -> { l.setForeground(ACCENT_ORANGE);}
                    default          -> l.setForeground(TEXT_MUTED);
                }
            } else {
                l.setForeground("REJECTED".equals(outcome) ? TEXT_MUTED : TEXT_PRIMARY);
            }
            return l;
        }
    }
}
