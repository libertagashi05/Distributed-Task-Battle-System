package taskbattle.score;

import java.rmi.RemoteException;
import java.rmi.server.RemoteServer;
import java.rmi.server.ServerNotActiveException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import taskbattle.common.Log;
import taskbattle.common.PlayerScore;
import taskbattle.common.ScoreboardRemote;

/** Server side of the RMI interface. RMI runs every remote call on its own thread. */
public class ScoreboardRemoteImpl implements ScoreboardRemote {

    private final Scoreboard board;
    private final AtomicInteger evaluated;

    public ScoreboardRemoteImpl(Scoreboard board, AtomicInteger evaluated) {
        this.board = board;
        this.evaluated = evaluated;
    }

    @Override
    public List<PlayerScore> getScoreboard() throws RemoteException {
        Log.info("RMI call getScoreboard() from " + caller());
        return board.snapshot();
    }

    @Override
    public PlayerScore getPlayerScore(String player) throws RemoteException {
        Log.info("RMI call getPlayerScore(" + player + ") from " + caller());
        return board.get(player);
    }

    @Override
    public int getEvaluatedAnswers() throws RemoteException {
        return evaluated.get();
    }

    private static String caller() {
        try {
            return RemoteServer.getClientHost();
        } catch (ServerNotActiveException e) {
            return "local";
        }
    }
}
