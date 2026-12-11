package taskbattle.common;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

/**
 * Java RMI interface of the Score Service. Other laptops call these methods
 * as if they were local: rmi://<score-host>:1099/Scoreboard
 */
public interface ScoreboardRemote extends Remote {

    String BINDING_NAME = "Scoreboard";
    int DEFAULT_REGISTRY_PORT = 1099;
    int DEFAULT_OBJECT_PORT = 1100;

    /** Full scoreboard, sorted by points (highest first). */
    List<PlayerScore> getScoreboard() throws RemoteException;

    /** Score of one player, or null if the player has no score yet. */
    PlayerScore getPlayerScore(String player) throws RemoteException;

    /** How many answers the Score Service has evaluated since it started. */
    int getEvaluatedAnswers() throws RemoteException;
}
