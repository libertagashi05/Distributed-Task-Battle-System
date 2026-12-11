package taskbattle.solver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import taskbattle.common.Args;
import taskbattle.common.ConsoleInput;
import taskbattle.common.GatewayClient;
import taskbattle.common.Log;
import taskbattle.common.Message;
import taskbattle.common.MessageType;
import taskbattle.common.NamedThreadFactory;
import taskbattle.common.RmiClient;
import taskbattle.common.Role;
import taskbattle.common.Task;
import taskbattle.common.TaskSolver;

/**
 * Solver Service: receives tasks from the network, lets the user solve them and sends the answers back.
 *
 * Threads:
 *  - gateway-reader  : receives TASK / RESULT messages (network thread)
 *  - main            : reads the user's commands (console thread)
 *  - task-timer-N    : one timer per task; removes it when its time limit expires
 *  - solver-worker-N : thread pool used in AUTO mode, several tasks are solved in parallel
 */
public class SolverService {

    /** A task that was received and is waiting for an answer. */
    private static final class PendingTask {
        final Task task;
        final long receivedAt = System.currentTimeMillis();
        volatile ScheduledFuture<?> timeout;

        PendingTask(Task task) {
            this.task = task;
        }

        long secondsLeft() {
            long left = task.getTimeLimitSec() * 1000L - (System.currentTimeMillis() - receivedAt);
            return Math.max(0, left / 1000);
        }
    }

    private final Map<String, PendingTask> pending = new ConcurrentHashMap<>();
    private final ScheduledExecutorService timers =
            Executors.newScheduledThreadPool(2, new NamedThreadFactory("task-timer", true));
    private final ExecutorService workers;
    private final Random rnd = new Random();
    private final GatewayClient client;
    private final String name;
    private final String rmiHost;
    private final int rmiPort;
    private final double autoErrorRate;
    private volatile boolean auto;

    public SolverService(String host, int port, String name, String rmiHost, int rmiPort, int threads,
                         boolean auto, double autoErrorRate) {
        this.name = name;
        this.rmiHost = rmiHost;
        this.rmiPort = rmiPort;
        this.auto = auto;
        this.autoErrorRate = autoErrorRate;
        this.workers = Executors.newFixedThreadPool(threads, new NamedThreadFactory("solver-worker", true));
        this.client = new GatewayClient(host, port, Role.SOLVER, name, this::onMessage);
    }

    public static void main(String[] argv) {
        Args args = new Args(argv);
        String host = args.get("host", "localhost");
        String name = args.get("name", "Solver" + (100 + new Random().nextInt(900)));
        Log.init("SOLVER-" + name);
        SolverService solver = new SolverService(host, args.getInt("port", 5000), name,
                args.get("rmi-host", host), args.getInt("rmi-port", 1099), args.getInt("threads", 4),
                args.has("auto"), args.getInt("error-rate", 15) / 100.0);
        solver.client.start();
        solver.printHelp();
        if (solver.auto) {
            Log.info("AUTO mode is ON - tasks are solved by the worker thread pool");
        }
        ConsoleInput.run(solver::command);
        solver.client.stop();
        Log.info("Solver stopped.");
        System.exit(0);
    }

    // ------------------------------------------------------------ incoming

    private void onMessage(Message m) {
        switch (m.type()) {
            case MessageType.REGISTER_ACK -> { /* logged by GatewayClient */ }
            case MessageType.TASK -> onTask(m);
            case MessageType.RESULT -> onResult(m);
            case MessageType.NOTICE -> Log.info("[Gateway] " + m.getString("message"));
            case MessageType.ERROR -> Log.error("[Gateway ERROR " + m.getString("code") + "] " + m.getString("message"));
            default -> Log.info("Received " + m.type());
        }
    }

    private void onTask(Message m) {
        Task task;
        try {
            task = Task.fromMap(m.getMap("task"));
        } catch (IllegalArgumentException e) {
            Log.error("Received an invalid task: " + e.getMessage());
            return;
        }
        PendingTask p = new PendingTask(task);
        if (pending.putIfAbsent(task.getId(), p) != null) {
            Log.warn("Task #" + task.getId() + " received twice - ignored");
            return;
        }
        // Each task has its own timer: when the time limit is over the task is removed.
        p.timeout = timers.schedule(() -> {
            if (pending.remove(task.getId(), p)) {
                Log.warn("TIME UP for task #" + task.getId() + " - no answer was sent (" + task.getTimeLimitSec() + " s)");
            }
        }, task.getTimeLimitSec(), TimeUnit.SECONDS);

        Log.info("NEW TASK received from '" + m.getString("from") + "': " + task);
        Log.print("   >> " + task.getType().instruction() + ":  " + task.getContent());
        if (auto) {
            workers.submit(() -> autoSolve(p));
        } else {
            Log.print("   >> answer with:  " + task.getId() + " <answer>     (" + pending.size() + " task(s) waiting)");
        }
    }

    private void onResult(Message m) {
        boolean correct = m.getBoolean("correct", false);
        String status = correct ? "[CORRECT]" : "[WRONG]  ";
        Log.info(String.format("%s task #%s | your answer '%s' | expected '%s' | +%d pts | total %d | %s",
                status, m.getString("taskId"), m.getString("answer"), m.getString("expected"),
                m.getInt("points", 0), m.getInt("totalScore", 0), m.getString("reason")));
    }

    // ------------------------------------------------------------ answers

    private void submit(String taskId, String answer) {
        if (!client.isConnected()) {
            Log.warn("Not connected to the Gateway - answer not sent (the task stays in the list)");
            return;
        }
        PendingTask p = pending.remove(taskId);
        if (p == null) {
            Log.warn("No open task #" + taskId + " (already answered, expired or never received). Type 'list'.");
            return;
        }
        ScheduledFuture<?> timer = p.timeout;
        if (timer != null) {
            timer.cancel(false);
        }
        long took = System.currentTimeMillis() - p.receivedAt;
        Message msg = new Message(MessageType.ANSWER)
                .put("taskId", taskId)
                .put("answer", answer)
                .put("timeTakenMs", took);
        if (client.send(msg)) {
            Log.info("ANSWER SENT for task #" + taskId + ": '" + answer + "' after " + took + " ms");
        } else {
            Log.error("Sending the answer for #" + taskId + " failed (connection lost)");
        }
    }

    /** AUTO mode: runs on a worker thread, "thinks" for a while, then answers (sometimes wrongly). */
    private void autoSolve(PendingTask p) {
        Task t = p.task;
        try {
            long maxThink = Math.max(500, Math.min(5000, t.getTimeLimitSec() * 1000L / 3));
            long think = 500 + (long) (rnd.nextDouble() * (maxThink - 500));
            Log.info("Working on task #" + t.getId() + " (" + t.getType() + "), thinking " + think + " ms ...");
            Thread.sleep(think);
            String answer = TaskSolver.expectedAnswer(t.getType(), t.getContent());
            if (rnd.nextDouble() < autoErrorRate) {
                answer = wrongVersion(answer);
            }
            submit(t.getId(), answer);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IllegalArgumentException e) {
            Log.error("Cannot solve task #" + t.getId() + ": " + e.getMessage());
        }
    }

    private static String wrongVersion(String answer) {
        if (answer.equals("YES")) {
            return "NO";
        }
        if (answer.equals("NO")) {
            return "YES";
        }
        try {
            return String.valueOf(Long.parseLong(answer) + 1);
        } catch (NumberFormatException e) {
            return answer + "x";
        }
    }

    // ------------------------------------------------------------- console

    private void printHelp() {
        Log.print("""
                ---------------------------------------------------------------------
                 SOLVER '%s' commands
                   list                   show tasks waiting for an answer
                   <taskId> <answer>      answer a task,  e.g.  T001 olleh
                   solve <taskId> <answer>  (same as above)
                   auto on|off            let the worker threads solve tasks automatically
                   score                  show the scoreboard (Java RMI)
                   help | quit
                 YES/NO tasks also accept: po / jo, true / false
                ---------------------------------------------------------------------""".formatted(name));
    }

    private boolean command(String line) {
        String[] parts = line.split("\\s+", 3);
        String cmd = parts[0].toLowerCase();
        switch (cmd) {
            case "list" -> listTasks();
            case "solve" -> {
                if (parts.length < 3) {
                    Log.print("Usage: solve <taskId> <answer>");
                } else {
                    submit(findId(parts[1]), parts[2]);
                }
            }
            case "auto" -> {
                auto = parts.length < 2 || parts[1].equalsIgnoreCase("on");
                Log.info("AUTO mode " + (auto ? "ON" : "OFF"));
                if (auto) {
                    for (PendingTask p : sortedPending()) {
                        workers.submit(() -> autoSolve(p));
                    }
                }
            }
            case "score" -> RmiClient.printScoreboard(rmiHost, rmiPort, name);
            case "help" -> printHelp();
            case "quit", "exit" -> {
                return false;
            }
            default -> {
                // shortcut: "<taskId> <answer>"
                String id = findId(parts[0]);
                if (pending.containsKey(id) && parts.length >= 2) {
                    submit(id, line.substring(parts[0].length()).trim());
                } else {
                    Log.print("Unknown command or task id. Type 'help' or 'list'.");
                }
            }
        }
        return true;
    }

    /** Task IDs are case-insensitive for the user (t001 == T001). */
    private String findId(String typed) {
        for (String id : pending.keySet()) {
            if (id.equalsIgnoreCase(typed)) {
                return id;
            }
        }
        return typed;
    }

    private List<PendingTask> sortedPending() {
        List<PendingTask> list = new ArrayList<>(pending.values());
        list.sort(Comparator.comparingLong(p -> p.receivedAt));
        return list;
    }

    private void listTasks() {
        List<PendingTask> list = sortedPending();
        if (list.isEmpty()) {
            Log.print("No open tasks.");
            return;
        }
        Log.print("Open tasks (" + list.size() + "):");
        for (PendingTask p : list) {
            Task t = p.task;
            Log.print(String.format("  #%-6s %-15s %3d pts  %3d s left  | %s: %s",
                    t.getId(), t.getType(), t.getPoints(), p.secondsLeft(), t.getType().instruction(), t.getContent()));
        }
    }
}
