package taskbattle.gui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import taskbattle.common.Args;
import taskbattle.common.Log;
import taskbattle.common.NamedThreadFactory;
import taskbattle.common.PlayerScore;
import taskbattle.common.RmiClient;
import taskbattle.common.ScoreboardRemote;

/**
 * Live scoreboard window (Swing). Every 2 seconds a background thread calls the
 * Score Service through Java RMI; the table is updated on the Swing event thread.
 */
public class ScoreboardGui {

    private final String host;
    private final int port;
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[] {"Rank", "Player", "Points", "Correct", "Wrong", "Late"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JLabel status = new JLabel("Connecting...");
    private ScoreboardRemote remote;

    public ScoreboardGui(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public static void main(String[] argv) {
        Args args = new Args(argv);
        Log.init("SCOREBOARD-GUI");
        String host = args.get("rmi-host", args.get("host", "localhost"));
        ScoreboardGui gui = new ScoreboardGui(host, args.getInt("rmi-port", ScoreboardRemote.DEFAULT_REGISTRY_PORT));
        SwingUtilities.invokeLater(gui::show);
        ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor(new NamedThreadFactory("rmi-poller", true));
        poller.scheduleWithFixedDelay(gui::refresh, 0, 2, TimeUnit.SECONDS);
    }

    private void show() {
        JFrame frame = new JFrame("Distributed Task Battle - Scoreboard (RMI " + host + ":" + port + ")");
        JLabel title = new JLabel("Distributed Task Battle - Scoreboard", JLabel.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        title.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JTable table = new JTable(model);
        table.setRowHeight(26);
        table.setFont(table.getFont().deriveFont(15f));
        table.getTableHeader().setFont(table.getFont().deriveFont(Font.BOLD, 15f));
        status.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        frame.add(title, BorderLayout.NORTH);
        frame.add(new JScrollPane(table), BorderLayout.CENTER);
        frame.add(status, BorderLayout.SOUTH);
        frame.setSize(640, 420);
        frame.setLocationRelativeTo(null);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setVisible(true);
    }

    /** Runs on the "rmi-poller" thread - never on the Swing thread, so the window never freezes. */
    private void refresh() {
        try {
            if (remote == null) {
                remote = RmiClient.lookup(host, port);
                Log.info("Connected to RMI Scoreboard at " + host + ":" + port);
            }
            List<PlayerScore> rows = remote.getScoreboard();
            int evaluated = remote.getEvaluatedAnswers();
            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
            SwingUtilities.invokeLater(() -> {
                model.setRowCount(0);
                int rank = 1;
                for (PlayerScore p : rows) {
                    model.addRow(new Object[] {rank++, p.getPlayer(), p.getPoints(), p.getCorrect(), p.getWrong(), p.getLate()});
                }
                status.setForeground(new Color(0, 120, 0));
                status.setText("Live via Java RMI - " + evaluated + " answers evaluated - updated " + time);
            });
        } catch (Exception e) {
            remote = null;
            Log.warn("Scoreboard not reachable: " + e.getMessage());
            SwingUtilities.invokeLater(() -> {
                status.setForeground(Color.RED);
                status.setText("Score Service not reachable at " + host + ":" + port + " - retrying...");
            });
        }
    }
}
