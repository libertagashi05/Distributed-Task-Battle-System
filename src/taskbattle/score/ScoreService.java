package taskbattle.score;

import java.nio.file.Path;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import taskbattle.common.Args;
import taskbattle.common.ConsoleInput;
import taskbattle.common.GatewayClient;
import taskbattle.common.Log;
import taskbattle.common.Message;
import taskbattle.common.MessageType;
import taskbattle.common.NamedThreadFactory;
import taskbattle.common.NetUtil;
import taskbattle.common.PlayerScore;
import taskbattle.common.Role;
import taskbattle.common.ScoreboardRemote;
import taskbattle.common.Task;
import taskbattle.common.TaskSolver;

/**
 * Score Service:
 *  - receives a copy of every TASK and every ANSWER over its socket connection to the Gateway,
 *  - validates the answers (correct / wrong / too late),
 *  - calculates the points (first correct solver gets full points, later correct ones get half),
 *  - keeps the scoreboard (saved to data/scoreboard.json),
 *  - publishes the scoreboard with Java RMI (rmi://host:1099/Scoreboard).
 */
public class ScoreService {

    /** Extra time allowed for network delay when checking the time limit. */
    private static final long GRACE_MS = 2000;

    private static final class TaskRecord {
        final Task task;
        final long receivedAt = System.currentTimeMillis();
        final Set<String> answeredBy = ConcurrentHashMap.newKeySet();
        String firstCorrect;

        TaskRecord(Task task) {
            this.task = task;
        }
    }

    private final Map<String, TaskRecord> tasks = new ConcurrentHashMap<>();
    private final Scoreboard board;
    private final AtomicInteger evaluated = new AtomicInteger();
    private final ExecutorService evaluators =
            Executors.newFixedThreadPool(4, new NamedThreadFactory("score-worker", true));
    private final ScheduledExecutorService cleaner =
            Executors.newSingleThreadScheduledExecutor(new NamedThreadFactory("task-cleaner", true));
    private GatewayClient client;
    private static Registry rmiRegistry;
    private static ScoreboardRemoteImpl rmiObject;

    public ScoreService(Scoreboard board) {
        this.board = board;
    }

    public static void main(String[] argv) {
        Args args = new Args(argv);
        Log.init("SCORE");
        String host = args.get("host", "localhost");
        int rmiPort = args.getInt("rmi-port", ScoreboardRemote.DEFAULT_REGISTRY_PORT);
        int objectPort = args.getInt("rmi-object-port", ScoreboardRemote.DEFAULT_OBJECT_PORT);
        String advertise = args.get("advertise-ip", NetUtil.bestLanAddress());

        ScoreService service = new ScoreService(new Scoreboard(Path.of(args.get("data", "data/scoreboard.json"))));
        try {
            service.startRmi(advertise, rmiPort, objectPort);
        } catch (RemoteException e) {
            Log.error("Could not start RMI on port " + rmiPort + ": " + e.getMessage());
            System.exit(1);
        }
        service.client = new GatewayClient(host, args.getInt("port", 5000), Role.SCORE,
                args.get("name", "ScoreKeeper"), service::onMessage);
        service.client.start();
        service.cleaner.scheduleAtFixedRate(service::cleanupOldTasks, 30, 30, TimeUnit.SECONDS);

        service.printHelp();
        ConsoleInput.run(service::command);
        service.client.stop();
        Log.info("Score Service stopped.");
        System.exit(0);
    }

    private void startRmi(String advertiseIp, int registryPort, int objectPort) throws RemoteException {
        // The address written into the RMI stub: other laptops use it to call us back.
        System.setProperty("java.rmi.server.hostname", advertiseIp);
        ScoreboardRemoteImpl impl = new ScoreboardRemoteImpl(board, evaluated);
        ScoreboardRemote stub = (ScoreboardRemote) UnicastRemoteObject.exportObject(impl, objectPort);
        Registry registry = LocateRegistry.createRegistry(registryPort);
        registry.rebind(ScoreboardRemote.BINDING_NAME, stub);
        // keep strong references, otherwise the registry/object could be garbage-collected
        rmiRegistry = registry;
        rmiObject = impl;
        Log.info("RMI Scoreboard published at rmi://" + advertiseIp + ":" + registryPort + "/"
                + ScoreboardRemote.BINDING_NAME + " (object port " + objectPort + ")");
        Log.info("If other laptops cannot reach it, restart with --advertise-ip <this laptop's Wi-Fi IP>");
    }

    // ------------------------------------------------------------ incoming

    private void onMessage(Message m) {
        switch (m.type()) {
            case MessageType.REGISTER_ACK -> { /* logged by GatewayClient */ }
            case MessageType.TASK -> onTask(m);
            // Each answer is evaluated on a worker thread, so many answers can be processed in parallel.
            case MessageType.ANSWER -> evaluators.submit(() -> evaluate(m));
            case MessageType.NOTICE -> Log.info("[Gateway] " + m.getString("message"));
            case MessageType.ERROR -> Log.error("[Gateway ERROR " + m.getString("code") + "] " + m.getString("message"));
            default -> Log.info("Received " + m.type());
        }
    }

    private void onTask(Message m) {
        try {
            Task task = Task.fromMap(m.getMap("task"));
            tasks.put(task.getId(), new TaskRecord(task));
            Log.info("TASK REGISTERED for validation: " + task + " sent to " + m.getList("recipients"));
        } catch (IllegalArgumentException e) {
            Log.error("Invalid task copy received: " + e.getMessage());
        }
    }

    private void evaluate(Message m) {
        String taskId = m.getString("taskId");
        String solver = m.getString("solver", "?");
        String answer = m.getString("answer", "");
        Message result = new Message(MessageType.RESULT)
                .put("taskId", taskId)
                .put("solver", solver)
                .put("answer", answer);
        boolean correct = false;
        int points = 0;
        String reason;
        String expected = "?";

        TaskRecord rec = tasks.get(taskId);
        if (rec == null) {
            reason = "Unknown task (not registered or already expired)";
        } else {
            Task t = rec.task;
            long elapsed = System.currentTimeMillis() - rec.receivedAt;
            try {
                expected = TaskSolver.expectedAnswer(t.getType(), t.getContent());
            } catch (IllegalArgumentException e) {
                expected = "invalid task: " + e.getMessage();
            }
            // synchronized on the record: two solvers answering the same task at the same
            // moment cannot both become "first correct".
            synchronized (rec) {
                if (!rec.answeredBy.add(solver)) {
                    reason = "Already answered this task - only the first answer counts";
                } else if (elapsed > t.getTimeLimitSec() * 1000L + GRACE_MS) {
                    board.recordLate(solver);
                    reason = "Too late: " + elapsed / 1000 + " s > limit " + t.getTimeLimitSec() + " s";
                } else if (safeIsCorrect(t, answer)) {
                    correct = true;
                    if (rec.firstCorrect == null) {
                        rec.firstCorrect = solver;
                        points = t.getPoints();
                        reason = "First correct answer - full points";
                    } else {
                        points = Math.max(1, t.getPoints() / 2);
                        reason = "Correct, but '" + rec.firstCorrect + "' was faster - half points";
                    }
                    board.recordCorrect(solver, points);
                } else {
                    board.recordWrong(solver);
                    reason = "Wrong answer";
                }
            }
        }
        evaluated.incrementAndGet();
        result.put("correct", correct)
                .put("points", points)
                .put("expected", expected)
                .put("reason", reason)
                .put("totalScore", board.pointsOf(solver));
        Log.info(String.format("VALIDATED task #%s | solver=%s | answer='%s' | expected='%s' | %s | +%d -> total %d | %s",
                taskId, solver, answer, expected, correct ? "CORRECT" : "WRONG", points, board.pointsOf(solver), reason));
        if (!client.send(result)) {
            Log.warn("Result for task #" + taskId + " could not be sent: Gateway not connected");
        }
    }

    private static boolean safeIsCorrect(Task t, String answer) {
        try {
            return TaskSolver.isCorrect(t.getType(), t.getContent(), answer);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Forget tasks whose time limit expired more than a minute ago. */
    private void cleanupOldTasks() {
        long now = System.currentTimeMillis();
        tasks.entrySet().removeIf(e -> {
            TaskRecord r = e.getValue();
            boolean old = now - r.receivedAt > r.task.getTimeLimitSec() * 1000L + 60_000;
            if (old) {
                Log.info("Task #" + e.getKey() + " closed. Answers: " + r.answeredBy.size()
                        + ", winner: " + (r.firstCorrect == null ? "nobody" : r.firstCorrect));
            }
            return old;
        });
    }

    // ------------------------------------------------------------- console

    private void printHelp() {
        Log.print("Score Service commands:  board | tasks | reset | help | quit");
    }

    private boolean command(String line) {
        switch (line.toLowerCase()) {
            case "board" -> {
                Log.print("SCOREBOARD (" + evaluated.get() + " answers evaluated)");
                Log.print(PlayerScore.formatTable(board.snapshot()));
            }
            case "tasks" -> {
                Log.print("Tasks known to the Score Service: " + tasks.size());
                for (TaskRecord r : tasks.values()) {
                    Log.print("  " + r.task + " answers=" + r.answeredBy + " winner=" + r.firstCorrect);
                }
            }
            case "reset" -> {
                board.reset();
                Log.info("Scoreboard reset");
            }
            case "help" -> printHelp();
            case "quit", "exit" -> {
                return false;
            }
            default -> Log.print("Unknown command. Type 'help'.");
        }
        return true;
    }
}
