package taskbattle.common;

/** The kinds of challenges, with default points and time limit (seconds). */
public enum TaskType {
    REVERSE_STRING("Reverse the given string", 10, 30),
    PRIME_CHECK("Is the number prime? Answer YES or NO", 10, 25),
    SORT_NUMBERS("Sort the numbers ascending, separated by commas", 15, 40),
    WORD_COUNT("How many words does the text contain?", 10, 30),
    PALINDROME("Is the word a palindrome? Answer YES or NO", 5, 20),
    ARITHMETIC("Calculate the expression (result is an integer)", 15, 40);

    private final String instruction;
    private final int defaultPoints;
    private final int defaultTimeLimitSec;

    TaskType(String instruction, int defaultPoints, int defaultTimeLimitSec) {
        this.instruction = instruction;
        this.defaultPoints = defaultPoints;
        this.defaultTimeLimitSec = defaultTimeLimitSec;
    }

    public String instruction() {
        return instruction;
    }

    public int defaultPoints() {
        return defaultPoints;
    }

    public int defaultTimeLimitSec() {
        return defaultTimeLimitSec;
    }

    /** Accepts the full name or a short alias (REVERSE, PRIME, SORT, COUNT, PALINDROME, MATH). */
    public static TaskType parse(String s) {
        if (s == null) {
            return null;
        }
        String v = s.trim().toUpperCase();
        return switch (v) {
            case "REVERSE", "REVERSE_STRING" -> REVERSE_STRING;
            case "PRIME", "PRIME_CHECK" -> PRIME_CHECK;
            case "SORT", "SORT_NUMBERS" -> SORT_NUMBERS;
            case "COUNT", "WORDS", "WORD_COUNT" -> WORD_COUNT;
            case "PALINDROME", "PAL" -> PALINDROME;
            case "MATH", "ARITH", "ARITHMETIC" -> ARITHMETIC;
            default -> null;
        };
    }
}
