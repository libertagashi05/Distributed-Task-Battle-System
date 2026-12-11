package taskbattle.task;

import java.util.Random;
import java.util.StringJoiner;
import java.util.concurrent.atomic.AtomicInteger;

import taskbattle.common.Task;
import taskbattle.common.TaskSolver;
import taskbattle.common.TaskType;

/** Creates random or custom tasks with unique IDs. Thread-safe. */
public class TaskGenerator {

    private static final String[] WORDS = {
        "java", "socket", "thread", "server", "client", "network", "message", "laptop", "battle",
        "distributed", "service", "gateway", "score", "solver", "packet", "router", "cloud", "data",
        "system", "program", "student", "project", "queue", "port"
    };
    private static final String[] PALINDROMES = {
        "level", "radar", "kayak", "civic", "rotor", "madam", "refer", "racecar", "stats", "noon", "deed"
    };
    private static final int[] PRIMES = {2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37, 41, 43, 47, 53, 59, 61,
        67, 71, 73, 79, 83, 89, 97, 101, 103, 107, 109, 113, 127, 131, 137, 139, 149, 151, 157, 163, 167, 173};

    private final Random rnd = new Random();
    private final AtomicInteger counter = new AtomicInteger();
    private final String prefix;

    public TaskGenerator(String prefix) {
        this.prefix = prefix;
    }

    public Task random() {
        TaskType[] types = TaskType.values();
        return create(types[rnd.nextInt(types.length)]);
    }

    public synchronized Task create(TaskType type) {
        return build(type, generateContent(type));
    }

    /** Custom content typed by the user; throws IllegalArgumentException if it does not fit the type. */
    public Task custom(TaskType type, String content) {
        TaskSolver.expectedAnswer(type, content); // validates the content
        return build(type, content.trim());
    }

    private Task build(TaskType type, String content) {
        String id = String.format("%s%03d", prefix, counter.incrementAndGet());
        return new Task(id, type, content, type.defaultPoints(), type.defaultTimeLimitSec(), System.currentTimeMillis());
    }

    private String generateContent(TaskType type) {
        return switch (type) {
            case REVERSE_STRING -> word() + (rnd.nextBoolean() ? " " + word() : "");
            case PRIME_CHECK -> String.valueOf(rnd.nextBoolean() ? PRIMES[rnd.nextInt(PRIMES.length)] : 4 + rnd.nextInt(170));
            case SORT_NUMBERS -> {
                StringJoiner j = new StringJoiner(",");
                int n = 5 + rnd.nextInt(4);
                for (int i = 0; i < n; i++) {
                    j.add(String.valueOf(1 + rnd.nextInt(99)));
                }
                yield j.toString();
            }
            case WORD_COUNT -> {
                StringJoiner j = new StringJoiner(" ");
                int n = 4 + rnd.nextInt(9);
                for (int i = 0; i < n; i++) {
                    j.add(word());
                }
                yield j.toString();
            }
            case PALINDROME -> rnd.nextBoolean() ? PALINDROMES[rnd.nextInt(PALINDROMES.length)] : word();
            case ARITHMETIC -> expression();
        };
    }

    private String word() {
        return WORDS[rnd.nextInt(WORDS.length)];
    }

    private String expression() {
        int a = 1 + rnd.nextInt(20);
        int b = 1 + rnd.nextInt(20);
        int c = 1 + rnd.nextInt(10);
        return switch (rnd.nextInt(4)) {
            case 0 -> a + " + " + b + " * " + c;
            case 1 -> "(" + a + " + " + b + ") * " + c;
            case 2 -> a + " * " + b + " - " + c;
            default -> (a * c) + " / " + c + " + " + b; // division always exact
        };
    }
}
