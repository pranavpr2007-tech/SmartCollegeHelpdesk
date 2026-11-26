package helpdesk;

import helpdesk.core.HelpdeskController;
import helpdesk.ui.HelpdeskFrame;

import javax.swing.SwingUtilities;

/**
 * Application entry point.
 *
 * <p>Creates the shared {@link HelpdeskController} and passes it to the Swing
 * frame, which is constructed and shown on the Event Dispatch Thread.
 * All backend threads are started from the frame after it is visible.
 */
public final class Main {

    private Main() {}

    public static void main(String[] args) {
        HelpdeskController controller = new HelpdeskController();

        SwingUtilities.invokeLater(() -> {
            HelpdeskFrame frame = new HelpdeskFrame(controller);
            frame.setVisible(true);
        });
    }
}
