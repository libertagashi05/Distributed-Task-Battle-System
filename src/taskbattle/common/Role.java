package taskbattle.common;

/** The kind of service that registers at the Gateway. */
public enum Role {
    TASK,
    SOLVER,
    SCORE;

    public static Role parse(String s) {
        if (s == null) {
            return null;
        }
        try {
            return Role.valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
