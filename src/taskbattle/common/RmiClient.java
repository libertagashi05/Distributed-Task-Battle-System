package taskbattle.common;

import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.List;

/** Client-side helper for the Scoreboard RMI service. */
public final class RmiClient {

    private RmiClient() {
    }

    public static ScoreboardRemote lookup(String host, int port) throws RemoteException, NotBoundException {
        Registry registry = LocateRegistry.getRegistry(host, port);
        return (ScoreboardRemote) registry.lookup(ScoreboardRemote.BINDING_NAME);
    }

    /** Fetches the scoreboard via RMI and prints it; never throws. */
    public static void printScoreboard(String host, int port, String highlightPlayer) {
        try {
            Log.info("RMI call -> rmi://" + host + ":" + port + "/" + ScoreboardRemote.BINDING_NAME + " getScoreboard()");
            ScoreboardRemote board = lookup(host, port);
            List<PlayerScore> rows = board.getScoreboard();
            Log.print("SCOREBOARD (via Java RMI, " + board.getEvaluatedAnswers() + " answers evaluated)");
            Log.print(PlayerScore.formatTable(rows));
            if (highlightPlayer != null) {
                PlayerScore me = board.getPlayerScore(highlightPlayer);
                Log.print(me == null ? "You (" + highlightPlayer + ") have no points yet."
                        : "You (" + highlightPlayer + ") have " + me.getPoints() + " points.");
            }
        } catch (Exception e) {
            Log.error("Score Service (RMI) not reachable at " + host + ":" + port + " -> " + e.getMessage());
        }
    }
}
