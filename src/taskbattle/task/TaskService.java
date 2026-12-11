package taskbattle.task;

import java.util.List;
import java.util.Map;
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
import taskbattle.common.TaskType;

/**
 * Task Service: creates challenges and sends them over a socket (through the Gateway) to the solvers.
 * It also receives the RESULT of every answer so the creator can follow the battle.
 */
public class TaskService {

    private final GatewayClient client;
    private final TaskGenerator generator;
    private final String rmiHost;
    private final int rmiPort;
    private final ScheduledExecutorService autoSender =
            Executors.newSingleThreadScheduledExecutor(new NamedThreadFactory("auto-sender", true));
    private ScheduledFuture<?> autoJob;
    private volatile String target = "ALL";

    public TaskService(String host, int port, String name, String prefix, String rmiHost, int rmiPort) {
        this.generator = new TaskGenerator(prefix);
        this.rmiHost = rmiHost;
        this.rmiPort = rmiPort;
        this.client = new GatewayClient(host, port, Role.TASK, name, this::onMessage);
    }

    public static void main(String[] argv) {
        Args args = new Args(argv);
        String host = args.get("host", "localhost");
        String name = args.get("name", "TaskMaster");
        Log.init("TASK-" + name);
        TaskService service = new TaskService(host, args.getInt("port", 5000), name,
                args.get("prefix", "T"), args.get("rmi-host", host), args.getInt("rmi-port", 1099));
        service.client.start();
        if (args.has("auto")) {
            service.startAuto(args.getInt("auto", 8));
        }
        service.printHelp();
        ConsoleInput.run(service::command);
        service.client.stop();
        Log.info("Task Service stopped.");
        System.exit(0);
    }

    // ------------------------------------------------------------ incoming

    private void onMessage(Message m) {
        switch (m.type()) {
            case MessageType.REGISTER_ACK -> { /* already logged by GatewayClient */ }
            case MessageType.NOTICE -> Log.info("[Gateway] " + m.getString("message"));
            case MessageType.ERROR -> Log.error("[Gateway ERROR " + m.getString("code") + "] " + m.getString("message"));
            case MessageType.RESULT -> Log.info(String.format("RESULT task #%s | solver=%s | answer='%s' | %s | +%d pts (total %d) | %s",
                    m.getString("taskId"), m.getString("solver"), m.getString("answer"),
                    m.getBoolean("correct", false) ? "CORRECT" : "WRONG",
                    m.getInt("points", 0), m.getInt("totalScore", 0), m.getString("reason")));
            case MessageType.SERVICES -> printServices(m.getList("services"));
            default -> Log.info("Received " + m.type() + ": " + m);
        }
    }

    @SuppressWarnings("unchecked")
    private void printServices(List<Object> services) {
        Log.print("Services registered at the Gateway:");
        if (services == null || services.isEmpty()) {
            Log.print("  (none)");
            return;
        }
        for (Object o : services) {
            Map<String, Object> s = (Map<String, Object>) o;
            Log.print(String.format("  %-7s %-20s %-22s since %s", s.get("role"), s.get("name"), s.get("address"), s.get("connectedSince")));
        }
    }

    // ------------------------------------------------------------ outgoing

    private void send(Task task) {
        Message m = new Message(MessageType.TASK).put("task", task.toMap()).put("target", target);
        if (client.send(m)) {
            Log.info("SENT task " + task + " -> target " + target);
        } else {
            Log.warn("Not connected to the Gateway - task #" + task.getId() + " was not sent");
        }
    }

    private synchronized void startAuto(int seconds) {
        stopAuto();
        int s = Math.max(1, seconds);
        autoJob = autoSender.scheduleAtFixedRate(() -> send(generator.random()), 0, s, TimeUnit.SECONDS);
        Log.info("AUTO mode: a random task every " + s + " s (type 'stop' to end)");
    }

    private synchronized void stopAuto() {
        if (autoJob != null) {
            autoJob.cancel(false);
            autoJob = null;
            Log.info("AUTO mode stopped");
        }
    }

    // ------------------------------------------------------------- console

    private void printHelp() {
        Log.print("""
                ---------------------------------------------------------------------
                 TASK SERVICE commands
                   new                    send a random task
                   new <type>             send a random task of a type
                                          types: REVERSE PRIME SORT COUNT PALINDROME MATH
                   custom <type> <text>   send your own task, e.g.  custom PRIME 97
                                                                    custom SORT 9,4,7,1
                   burst <n>              send n random tasks at once
                   auto <seconds>         send a random task every N seconds
                   stop                   stop auto mode
                   target ALL|ANY|<name>  who receives tasks (ALL = battle, ANY = round robin)
                   services               list services registered at the Gateway
                   score                  show scoreboard (Java RMI)
                   help | quit
                ---------------------------------------------------------------------""");
    }

    private boolean command(String line) {
        String[] parts = line.split("\\s+", 3);
        String cmd = parts[0].toLowerCase();
        switch (cmd) {
            case "new" -> {
                if (parts.length == 1) {
                    send(generator.random());
                } else {
                    TaskType type = TaskType.parse(parts[1]);
                    if (type == null) {
                        Log.print("Unknown type. Use REVERSE PRIME SORT COUNT PALINDROME MATH");
                    } else {
                        send(generator.create(type));
                    }
                }
            }
            case "custom" -> {
                if (parts.length < 3) {
                    Log.print("Usage: custom <type> <content>");
                    break;
                }
                TaskType type = TaskType.parse(parts[1]);
                if (type == null) {
                    Log.print("Unknown type. Use REVERSE PRIME SORT COUNT PALINDROME MATH");
                    break;
                }
                try {
                    send(generator.custom(type, parts[2]));
                } catch (IllegalArgumentException e) {
                    Log.print("Invalid content for " + type + ": " + e.getMessage());
                }
            }
            case "burst" -> {
                int n = parts.length > 1 ? parseIntOr(parts[1], 3) : 3;
                for (int i = 0; i < n; i++) {
                    send(generator.random());
                }
            }
            case "auto" -> startAuto(parts.length > 1 ? parseIntOr(parts[1], 8) : 8);
            case "stop" -> stopAuto();
            case "target" -> {
                if (parts.length > 1) {
                    target = parts[1];
                }
                Log.info("Tasks are now sent to: " + target);
            }
            case "services" -> {
                if (!client.send(new Message(MessageType.LIST_SERVICES))) {
                    Log.warn("Not connected to the Gateway");
                }
            }
            case "score" -> RmiClient.printScoreboard(rmiHost, rmiPort, null);
            case "help" -> printHelp();
            case "quit", "exit" -> {
                return false;
            }
            default -> Log.print("Unknown command. Type 'help'.");
        }
        return true;
    }

    private static int parseIntOr(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
