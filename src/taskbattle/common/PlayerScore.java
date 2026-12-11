package taskbattle.common;

import java.io.Serializable;
import java.util.List;

/** One row of the scoreboard. Serializable because it is returned through Java RMI. */
public class PlayerScore implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String player;
    private int points;
    private int correct;
    private int wrong;
    private int late;

    public PlayerScore(String player) {
        this.player = player;
    }

    public PlayerScore(String player, int points, int correct, int wrong, int late) {
        this.player = player;
        this.points = points;
        this.correct = correct;
        this.wrong = wrong;
        this.late = late;
    }

    public PlayerScore copy() {
        return new PlayerScore(player, points, correct, wrong, late);
    }

    public void addCorrect(int pts) {
        points += pts;
        correct++;
    }

    public void addWrong() {
        wrong++;
    }

    public void addLate() {
        late++;
    }

    public String getPlayer() {
        return player;
    }

    public int getPoints() {
        return points;
    }

    public int getCorrect() {
        return correct;
    }

    public int getWrong() {
        return wrong;
    }

    public int getLate() {
        return late;
    }

    /** Pretty console table of the scoreboard. */
    public static String formatTable(List<PlayerScore> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("+------+----------------------+--------+---------+-------+------+\n");
        sb.append("| Rank | Player               | Points | Correct | Wrong | Late |\n");
        sb.append("+------+----------------------+--------+---------+-------+------+\n");
        if (rows.isEmpty()) {
            sb.append("|                  (no scores yet)                               |\n");
        }
        int rank = 1;
        for (PlayerScore p : rows) {
            sb.append(String.format("| %4d | %-20s | %6d | %7d | %5d | %4d |%n",
                    rank++, p.player, p.points, p.correct, p.wrong, p.late));
        }
        sb.append("+------+----------------------+--------+---------+-------+------+");
        return sb.toString();
    }
}
