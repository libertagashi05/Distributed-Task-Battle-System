package taskbattle.common;

import java.util.HashMap;
import java.util.Map;

/** Very small command-line parser: --key value  |  --key=value  |  --flag */
public class Args {

    private final Map<String, String> values = new HashMap<>();

    public Args(String[] args) {
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (!a.startsWith("--")) {
                continue;
            }
            String key = a.substring(2);
            String value = "true";
            int eq = key.indexOf('=');
            if (eq >= 0) {
                value = key.substring(eq + 1);
                key = key.substring(0, eq);
            } else if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                value = args[++i];
            }
            values.put(key.toLowerCase(), value);
        }
    }

    public boolean has(String key) {
        return values.containsKey(key.toLowerCase());
    }

    public String get(String key, String def) {
        return values.getOrDefault(key.toLowerCase(), def);
    }

    public int getInt(String key, int def) {
        String v = values.get(key.toLowerCase());
        if (v == null || v.equals("true")) {
            return def;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            System.err.println("Invalid number for --" + key + ": " + v + " (using " + def + ")");
            return def;
        }
    }
}
