package taskbattle.common;

import java.util.LinkedHashMap;
import java.util.Map;

/** A challenge: ID, type, content, points and time limit. The correct answer is NOT sent with it. */
public class Task {

    private final String id;
    private final TaskType type;
    private final String content;
    private final int points;
    private final int timeLimitSec;
    private final long createdAt;

    public Task(String id, TaskType type, String content, int points, int timeLimitSec, long createdAt) {
        this.id = id;
        this.type = type;
        this.content = content;
        this.points = points;
        this.timeLimitSec = timeLimitSec;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public TaskType getType() {
        return type;
    }

    public String getContent() {
        return content;
    }

    public int getPoints() {
        return points;
    }

    public int getTimeLimitSec() {
        return timeLimitSec;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("taskType", type.name());
        m.put("content", content);
        m.put("points", points);
        m.put("timeLimitSec", timeLimitSec);
        m.put("createdAt", createdAt);
        return m;
    }

    /** Builds a task from a JSON map, throwing IllegalArgumentException when a field is missing/invalid. */
    public static Task fromMap(Map<String, Object> m) {
        if (m == null) {
            throw new IllegalArgumentException("task object missing");
        }
        Object id = m.get("id");
        TaskType type = TaskType.parse(String.valueOf(m.get("taskType")));
        Object content = m.get("content");
        if (id == null || String.valueOf(id).isBlank()) {
            throw new IllegalArgumentException("task id missing");
        }
        if (type == null) {
            throw new IllegalArgumentException("unknown task type '" + m.get("taskType") + "'");
        }
        if (content == null) {
            throw new IllegalArgumentException("task content missing");
        }
        int points = number(m.get("points"), "points");
        int limit = number(m.get("timeLimitSec"), "timeLimitSec");
        if (points <= 0 || limit <= 0) {
            throw new IllegalArgumentException("points and timeLimitSec must be positive");
        }
        long created = m.get("createdAt") instanceof Number n ? n.longValue() : System.currentTimeMillis();
        return new Task(String.valueOf(id), type, String.valueOf(content), points, limit, created);
    }

    private static int number(Object v, String field) {
        if (v instanceof Number n) {
            return n.intValue();
        }
        throw new IllegalArgumentException("task field '" + field + "' must be a number");
    }

    @Override
    public String toString() {
        return "#" + id + " [" + type + "] \"" + content + "\" (" + points + " pts, " + timeLimitSec + " s)";
    }
}
