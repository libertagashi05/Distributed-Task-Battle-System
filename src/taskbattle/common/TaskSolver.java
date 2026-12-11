package taskbattle.common;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Computes the correct answer of a task and checks submitted answers.
 * Used by the Score Service (validation), the Task Service (to check custom tasks)
 * and the Solver's automatic mode.
 */
public final class TaskSolver {

    private TaskSolver() {
    }

    /** Correct answer for a task; throws IllegalArgumentException if the content is invalid for its type. */
    public static String expectedAnswer(TaskType type, String content) {
        String c = content == null ? "" : content.trim();
        return switch (type) {
            case REVERSE_STRING -> new StringBuilder(c).reverse().toString();
            case PRIME_CHECK -> isPrime(parseLong(c)) ? "YES" : "NO";
            case SORT_NUMBERS -> join(sorted(parseNumbers(c)));
            case WORD_COUNT -> String.valueOf(countWords(c));
            case PALINDROME -> isPalindrome(c) ? "YES" : "NO";
            case ARITHMETIC -> formatNumber(new ExpressionParser(c).parse());
        };
    }

    /** True if the answer is correct (tolerant to spaces, letter case of YES/NO, etc.). */
    public static boolean isCorrect(TaskType type, String content, String answer) {
        if (answer == null) {
            return false;
        }
        String expected = expectedAnswer(type, content);
        String a = answer.trim();
        try {
            return switch (type) {
                case REVERSE_STRING -> a.equals(expected);
                case PRIME_CHECK, PALINDROME -> expected.equals(normalizeYesNo(a));
                case SORT_NUMBERS -> parseNumbers(a).equals(parseNumbers(expected));
                case WORD_COUNT -> parseLong(a) == Long.parseLong(expected);
                case ARITHMETIC -> Math.abs(Double.parseDouble(a) - Double.parseDouble(expected)) < 1e-6;
            };
        } catch (IllegalArgumentException e) { // includes NumberFormatException
            return false;
        }
    }

    // --------------------------------------------------------------- helpers

    static String normalizeYesNo(String s) {
        String v = s.trim().toLowerCase(Locale.ROOT);
        return switch (v) {
            case "yes", "y", "true", "po", "1" -> "YES";
            case "no", "n", "false", "jo", "0" -> "NO";
            default -> null;
        };
    }

    static boolean isPrime(long n) {
        if (n < 2) {
            return false;
        }
        if (n % 2 == 0) {
            return n == 2;
        }
        for (long i = 3; i * i <= n; i += 2) {
            if (n % i == 0) {
                return false;
            }
        }
        return true;
    }

    static boolean isPalindrome(String s) {
        String w = s.toLowerCase(Locale.ROOT);
        if (w.isEmpty()) {
            throw new IllegalArgumentException("empty word");
        }
        return new StringBuilder(w).reverse().toString().equals(w);
    }

    static int countWords(String s) {
        String t = s.trim();
        return t.isEmpty() ? 0 : t.split("\\s+").length;
    }

    static long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + s + "' is not an integer");
        }
    }

    static List<Long> parseNumbers(String s) {
        List<Long> list = new ArrayList<>();
        for (String part : s.trim().split("[,;\\s]+")) {
            if (!part.isEmpty()) {
                list.add(parseLong(part));
            }
        }
        if (list.isEmpty()) {
            throw new IllegalArgumentException("no numbers given");
        }
        return list;
    }

    private static List<Long> sorted(List<Long> list) {
        List<Long> copy = new ArrayList<>(list);
        Collections.sort(copy);
        return copy;
    }

    private static String join(List<Long> list) {
        StringBuilder sb = new StringBuilder();
        for (Long n : list) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(n);
        }
        return sb.toString();
    }

    private static String formatNumber(double d) {
        if (d == Math.rint(d) && !Double.isInfinite(d)) {
            return String.valueOf((long) d);
        }
        return String.valueOf(d);
    }

    /** Recursive-descent parser for + - * / and parentheses. */
    private static final class ExpressionParser {
        private final String s;
        private int pos;

        ExpressionParser(String s) {
            this.s = s.replace(" ", "");
        }

        double parse() {
            if (s.isEmpty()) {
                throw new IllegalArgumentException("empty expression");
            }
            double v = expression();
            if (pos != s.length()) {
                throw new IllegalArgumentException("unexpected '" + s.charAt(pos) + "' in expression");
            }
            return v;
        }

        private double expression() {
            double v = term();
            while (pos < s.length() && (s.charAt(pos) == '+' || s.charAt(pos) == '-')) {
                char op = s.charAt(pos++);
                double r = term();
                v = op == '+' ? v + r : v - r;
            }
            return v;
        }

        private double term() {
            double v = factor();
            while (pos < s.length() && (s.charAt(pos) == '*' || s.charAt(pos) == '/' || s.charAt(pos) == 'x')) {
                char op = s.charAt(pos++);
                double r = factor();
                if (op == '/') {
                    if (r == 0) {
                        throw new IllegalArgumentException("division by zero");
                    }
                    v = v / r;
                } else {
                    v = v * r;
                }
            }
            return v;
        }

        private double factor() {
            if (pos >= s.length()) {
                throw new IllegalArgumentException("expression ends unexpectedly");
            }
            char c = s.charAt(pos);
            if (c == '-') {
                pos++;
                return -factor();
            }
            if (c == '(') {
                pos++;
                double v = expression();
                if (pos >= s.length() || s.charAt(pos) != ')') {
                    throw new IllegalArgumentException("missing ')'");
                }
                pos++;
                return v;
            }
            int start = pos;
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) {
                pos++;
            }
            if (start == pos) {
                throw new IllegalArgumentException("number expected at position " + pos);
            }
            return Double.parseDouble(s.substring(start, pos));
        }
    }
}
