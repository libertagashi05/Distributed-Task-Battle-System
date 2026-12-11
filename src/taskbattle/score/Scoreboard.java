package taskbattle.score;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import taskbattle.common.Json;
import taskbattle.common.Log;
import taskbattle.common.PlayerScore;

/**
 * Thread-safe scoreboard. All methods are synchronized because answers are evaluated by
 * several worker threads and read by RMI threads at the same time.
 * Persisted as JSON in data/scoreboard.json so the scores survive a restart.
 */
public class Scoreboard {

    private final Map<String, PlayerScore> players = new LinkedHashMap<>();
    private final Path file;

    public Scoreboard(Path file) {
        this.file = file;
        load();
    }

    public synchronized int recordCorrect(String player, int points) {
        PlayerScore p = players.computeIfAbsent(player, PlayerScore::new);
        p.addCorrect(points);
        save();
        return p.getPoints();
    }

    public synchronized int recordWrong(String player) {
        PlayerScore p = players.computeIfAbsent(player, PlayerScore::new);
        p.addWrong();
        save();
        return p.getPoints();
    }

    public synchronized int recordLate(String player) {
        PlayerScore p = players.computeIfAbsent(player, PlayerScore::new);
        p.addLate();
        save();
        return p.getPoints();
    }

    public synchronized int pointsOf(String player) {
        PlayerScore p = players.get(player);
        return p == null ? 0 : p.getPoints();
    }

    public synchronized PlayerScore get(String player) {
        PlayerScore p = players.get(player);
        return p == null ? null : p.copy();
    }

    /** Copy of all rows, sorted: points desc, correct desc, name. */
    public synchronized List<PlayerScore> snapshot() {
        List<PlayerScore> list = new ArrayList<>();
        for (PlayerScore p : players.values()) {
            list.add(p.copy());
        }
        list.sort(Comparator.comparingInt(PlayerScore::getPoints).reversed()
                .thenComparing(Comparator.comparingInt(PlayerScore::getCorrect).reversed())
                .thenComparing(PlayerScore::getPlayer));
        return list;
    }

    public synchronized void reset() {
        players.clear();
        save();
    }

    // ---------------------------------------------------------- persistence

    private void save() {
        List<Object> rows = new ArrayList<>();
        for (PlayerScore p : players.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("player", p.getPlayer());
            m.put("points", p.getPoints());
            m.put("correct", p.getCorrect());
            m.put("wrong", p.getWrong());
            m.put("late", p.getLate());
            rows.add(m);
        }
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, Json.stringify(rows), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Log.error("Could not save scoreboard to " + file + ": " + e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private void load() {
        if (!Files.exists(file)) {
            Log.info("No saved scoreboard found, starting empty (" + file + ")");
            return;
        }
        try {
            Object data = Json.parse(Files.readString(file, StandardCharsets.UTF_8));
            for (Object o : (List<Object>) data) {
                Map<String, Object> m = (Map<String, Object>) o;
                String name = String.valueOf(m.get("player"));
                players.put(name, new PlayerScore(name, num(m.get("points")), num(m.get("correct")),
                        num(m.get("wrong")), num(m.get("late"))));
            }
            Log.info("Loaded scoreboard from " + file + " (" + players.size() + " players)");
        } catch (IOException | RuntimeException e) {
            Log.error("Could not read " + file + " (" + e.getMessage() + ") - starting with an empty scoreboard");
        }
    }

    private static int num(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }
}
