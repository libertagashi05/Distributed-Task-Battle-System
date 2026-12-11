package taskbattle.common;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A network message. On the wire every message is ONE line of JSON terminated by '\n',
 * e.g. {"type":"ANSWER","taskId":"T001","answer":"olleh"}
 */
public class Message {

    private final Map<String, Object> data;

    public Message(String type) {
        this.data = new LinkedHashMap<>();
        data.put("type", type);
    }

    private Message(Map<String, Object> data) {
        this.data = data;
    }

    /** Parses one JSON line. Throws IllegalArgumentException if it is not a valid message. */
    @SuppressWarnings("unchecked")
    public static Message parse(String line) {
        Object o = Json.parse(line);
        if (!(o instanceof Map)) {
            throw new IllegalArgumentException("message must be a JSON object");
        }
        Map<String, Object> map = (Map<String, Object>) o;
        if (!(map.get("type") instanceof String)) {
            throw new IllegalArgumentException("message has no 'type' field");
        }
        return new Message(map);
    }

    public static Message error(String code, String text) {
        return new Message(MessageType.ERROR).put("code", code).put("message", text);
    }

    public static Message notice(String text) {
        return new Message(MessageType.NOTICE).put("message", text);
    }

    public String type() {
        return (String) data.get("type");
    }

    public Message put(String key, Object value) {
        data.put(key, value);
        return this;
    }

    public boolean has(String key) {
        return data.get(key) != null;
    }

    public String getString(String key) {
        Object v = data.get(key);
        return v == null ? null : v.toString();
    }

    public String getString(String key, String def) {
        String v = getString(key);
        return v == null ? def : v;
    }

    public long getLong(String key, long def) {
        Object v = data.get(key);
        if (v instanceof Number n) {
            return n.longValue();
        }
        if (v instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return def;
    }

    public int getInt(String key, int def) {
        return (int) getLong(key, def);
    }

    public boolean getBoolean(String key, boolean def) {
        Object v = data.get(key);
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof String s) {
            return Boolean.parseBoolean(s);
        }
        return def;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getMap(String key) {
        Object v = data.get(key);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    @SuppressWarnings("unchecked")
    public List<Object> getList(String key) {
        Object v = data.get(key);
        return v instanceof List ? (List<Object>) v : null;
    }

    public Message copy() {
        return new Message(new LinkedHashMap<>(data));
    }

    public String toJson() {
        return Json.stringify(data);
    }

    @Override
    public String toString() {
        return toJson();
    }
}
