package taskbattle.gateway;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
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
import taskbattle.common.Log;
import taskbattle.common.Message;
import taskbattle.common.MessageType;
import taskbattle.common.NamedThreadFactory;
import taskbattle.common.NetUtil;
import taskbattle.common.Role;
import taskbattle.common.Task;

/**
 * Coordinator / Gateway Service.
 *  - ServerSocket that accepts all services (one thread per connection).
 *  - Registry of connected services (name -> handler).
 *  - Routes TASK, ANSWER and RESULT messages between the services.
 *  - Detects disconnected clients (socket errors + heartbeat timeout).
 *  - Sends ERROR messages when a request cannot be served.
 */
public class GatewayService {

    public static final int DEFAULT_PORT = 5000;

    private final int port;
    private final long heartbeatTimeoutMs;
    /** Registered services, key = unique service name. */
    private final Map<String, ClientHandler> registry = new ConcurrentHashMap<>();
    /** Every open connection (registered or not), used by the heartbeat monitor. */
    private final Set<ClientHandler> connections = ConcurrentHashMap.newKeySet();
    private final ExecutorService handlerPool = Executors.newCachedThreadPool(new NamedThreadFactory("client", true));
    private final ScheduledExecutorService monitor =
            Executors.newSingleThreadScheduledExecutor(new NamedThreadFactory("heartbeat-monitor", true));
    private final AtomicInteger roundRobin = new AtomicInteger();
    private final AtomicInteger routedMessages = new AtomicInteger();

    public GatewayService(int port, long heartbeatTimeoutMs) {
        this.port = port;
        this.heartbeatTimeoutMs = heartbeatTimeoutMs;
    }

    public static void main(String[] argv) {
        Args args = new Args(argv);
        Log.init("GATEWAY");
        GatewayService gw = new GatewayService(args.getInt("port", DEFAULT_PORT), args.getInt("timeout", 15) * 1000L);
        try {
            gw.start();
        } catch (IOException e) {
            Log.error("Cannot start Gateway on port " + gw.port + ": " + e.getMessage());
            System.exit(1);
        }
        gw.printHelp();
        ConsoleInput.run(gw::command);
        Log.info("Gateway stopped.");
        System.exit(0);
    }

    public void start() throws IOException {
        ServerSocket server = new ServerSocket(port); // binds on all network interfaces (0.0.0.0)
        Log.info("Gateway listening on TCP port " + port);
        Log.info("Other laptops must connect to one of these addresses:");
        for (String ip : NetUtil.describeLanAddresses()) {
            Log.info("    " + ip + "   -> --host " + ip.split(" ")[0] + " --port " + port);
        }

        Thread acceptor = new Thread(() -> acceptLoop(server), "acceptor");
        acceptor.setDaemon(true);
        acceptor.start();

        monitor.scheduleAtFixedRate(this::checkHeartbeats, 5, 5, TimeUnit.SECONDS);
        Log.info("Heartbeat monitor started (timeout " + heartbeatTimeoutMs / 1000 + " s)");
    }

    private void acceptLoop(ServerSocket server) {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                socket.setTcpNoDelay(true);
                socket.setKeepAlive(true);
                ClientHandler handler = new ClientHandler(socket, this);
                connections.add(handler);
                Log.info("NEW CONNECTION from " + handler.getRemoteAddress() + " (open connections: " + connections.size() + ")");
                handlerPool.execute(handler);
            } catch (IOException e) {
                Log.error("Accept failed: " + e.getMessage());
            }
        }
    }

    // ================================================================ routing

    /** Called by a ClientHandler thread for every message it receives. */
    void handle(ClientHandler c, Message m) {
        String type = m.type();
        if (MessageType.HEARTBEAT.equals(type)) {
            return; // lastSeen already updated by the handler
        }
        if (MessageType.REGISTER.equals(type)) {
            register(c, m);
            return;
        }
        if (c.getRole() == null) {
            Log.warn("Rejected " + type + " from " + c.label() + ": not registered");
            c.send(Message.error("NOT_REGISTERED", "Send REGISTER before any other message"));
            return;
        }
        switch (type) {
            case MessageType.TASK -> routeTask(c, m);
            case MessageType.ANSWER -> routeAnswer(c, m);
            case MessageType.RESULT -> routeResult(c, m);
            case MessageType.LIST_SERVICES -> c.send(servicesMessage());
            default -> {
                Log.warn("Unknown message type '" + type + "' from " + c.label());
                c.send(Message.error("UNKNOWN_TYPE", "Unknown message type: " + type));
            }
        }
    }

    private void register(ClientHandler c, Message m) {
        if (c.getRole() != null) {
            c.send(Message.error("ALREADY_REGISTERED", "You are already registered as " + c.getName()));
            return;
        }
        Role role = Role.parse(m.getString("role"));
        if (role == null) {
            Log.warn("Registration with invalid role '" + m.getString("role") + "' from " + c.label());
            c.send(Message.error("INVALID_ROLE", "Role must be one of TASK, SOLVER, SCORE"));
            c.close("invalid role");
            return;
        }
        String name = m.getString("name", "").trim();
        if (name.isEmpty()) {
            name = role.name().toLowerCase() + "-" + c.getRemoteAddress();
        }
        if (role == Role.SCORE) {
            ClientHandler existing = findFirst(Role.SCORE);
            if (existing != null) {
                Log.warn("Rejected second Score Service from " + c.getRemoteAddress() + " (" + existing.label() + " is active)");
                c.send(Message.error("SCORE_ALREADY_CONNECTED", "Another Score Service is already registered: " + existing.label()));
                c.close("duplicate score service");
                return;
            }
        }
        ClientHandler previous = registry.putIfAbsent(name, c);
        if (previous != null) {
            Log.warn("Rejected registration of '" + name + "' from " + c.getRemoteAddress() + ": name already used by " + previous.label());
            c.send(Message.error("NAME_TAKEN", "The name '" + name + "' is already used. Start with another --name"
                    + " (if you just lost the connection, the old one is removed after the heartbeat timeout)."));
            c.close("name taken");
            return;
        }
        c.registered(role, name);
        Log.info("REGISTERED " + c.label() + "  | online: " + onlineSummary());
        c.send(new Message(MessageType.REGISTER_ACK)
                .put("clientId", name)
                .put("role", role.name())
                .put("message", "Welcome " + name + "! Online services: " + onlineSummary()));
        broadcastNotice(role + " '" + name + "' joined from " + c.getRemoteAddress(), c);
        if (role == Role.SOLVER && findFirst(Role.SCORE) == null) {
            c.send(Message.notice("Warning: no Score Service is online yet, answers cannot be validated."));
        }
    }

    private void routeTask(ClientHandler from, Message m) {
        if (from.getRole() != Role.TASK) {
            from.send(Message.error("FORBIDDEN", "Only a TASK service may send tasks"));
            return;
        }
        Task task;
        try {
            task = Task.fromMap(m.getMap("task"));
        } catch (IllegalArgumentException e) {
            Log.warn("Invalid task from " + from.label() + ": " + e.getMessage());
            from.send(Message.error("BAD_TASK", "Invalid task: " + e.getMessage()));
            return;
        }
        ClientHandler score = findFirst(Role.SCORE);
        if (score == null) {
            Log.warn("Task #" + task.getId() + " rejected: no Score Service online");
            from.send(Message.error("NO_SCORE_SERVICE", "Task #" + task.getId()
                    + " not sent: the Score Service is offline, answers could not be validated"));
            return;
        }
        List<ClientHandler> solvers = byRole(Role.SOLVER);
        if (solvers.isEmpty()) {
            Log.warn("Task #" + task.getId() + " rejected: no Solver online");
            from.send(Message.error("NO_SOLVER", "Task #" + task.getId() + " not sent: no Solver is connected"));
            return;
        }

        String target = m.getString("target", "ALL").trim();
        List<ClientHandler> recipients = new ArrayList<>();
        if (target.equalsIgnoreCase("ALL")) {
            recipients.addAll(solvers);
        } else if (target.equalsIgnoreCase("ANY")) {
            recipients.add(solvers.get(Math.floorMod(roundRobin.getAndIncrement(), solvers.size())));
        } else {
            ClientHandler s = registry.get(target);
            if (s == null || s.getRole() != Role.SOLVER) {
                from.send(Message.error("UNKNOWN_SOLVER", "No solver named '" + target + "'. Online solvers: " + names(solvers)));
                return;
            }
            recipients.add(s);
        }

        Message forward = new Message(MessageType.TASK)
                .put("task", task.toMap())
                .put("from", from.getName())
                .put("recipients", names(recipients));
        // Score first, so it knows the task before any answer can arrive.
        score.send(forward);
        List<String> delivered = new ArrayList<>();
        for (ClientHandler s : recipients) {
            if (s.send(forward)) {
                delivered.add(s.getName());
            } else {
                Log.warn("Could not deliver task #" + task.getId() + " to " + s.label());
            }
        }
        routedMessages.incrementAndGet();
        Log.info("ROUTE TASK " + task + " from '" + from.getName() + "' -> solvers " + delivered + " (+ copy to Score)");
        from.send(Message.notice("Task #" + task.getId() + " delivered to " + delivered));
    }

    private void routeAnswer(ClientHandler from, Message m) {
        if (from.getRole() != Role.SOLVER) {
            from.send(Message.error("FORBIDDEN", "Only a SOLVER may send answers"));
            return;
        }
        String taskId = m.getString("taskId");
        if (taskId == null) {
            from.send(Message.error("BAD_ANSWER", "Answer has no taskId"));
            return;
        }
        ClientHandler score = findFirst(Role.SCORE);
        if (score == null) {
            Log.warn("Answer for #" + taskId + " from '" + from.getName() + "' cannot be validated: Score Service offline");
            from.send(Message.error("NO_SCORE_SERVICE", "Your answer for task #" + taskId
                    + " could not be validated: the Score Service is offline"));
            return;
        }
        // The gateway stamps the solver name itself, so a solver cannot answer in someone else's name.
        Message forward = m.copy().put("solver", from.getName());
        if (score.send(forward)) {
            routedMessages.incrementAndGet();
            Log.info("ROUTE ANSWER task #" + taskId + " from '" + from.getName() + "' answer='" + m.getString("answer") + "' -> Score");
        } else {
            from.send(Message.error("DELIVERY_FAILED", "Score Service could not be reached"));
        }
    }

    private void routeResult(ClientHandler from, Message m) {
        if (from.getRole() != Role.SCORE) {
            from.send(Message.error("FORBIDDEN", "Only the SCORE service may send results"));
            return;
        }
        String solverName = m.getString("solver");
        ClientHandler solver = solverName == null ? null : registry.get(solverName);
        if (solver != null) {
            solver.send(m);
        } else {
            Log.warn("Result for task #" + m.getString("taskId") + " not delivered: solver '" + solverName + "' is offline");
        }
        for (ClientHandler t : byRole(Role.TASK)) {
            t.send(m);
        }
        routedMessages.incrementAndGet();
        Log.info("ROUTE RESULT task #" + m.getString("taskId") + " solver='" + solverName + "' correct="
                + m.getBoolean("correct", false) + " points=" + m.getInt("points", 0) + " -> solver + task services");
    }

    // ======================================================= disconnections

    void onDisconnected(ClientHandler c, String reason) {
        connections.remove(c);
        if (c.getName() != null && registry.remove(c.getName(), c)) {
            Log.warn("DISCONNECTED " + c.label() + " - reason: " + reason + "  | online: " + onlineSummary());
            String text = c.getRole() + " '" + c.getName() + "' disconnected (" + reason + ")";
            if (c.getRole() == Role.SCORE) {
                text += ". Answers cannot be validated until it comes back.";
            }
            broadcastNotice(text, null);
        } else {
            Log.info("Connection " + c.getRemoteAddress() + " closed (" + reason + ")");
        }
    }

    private void checkHeartbeats() {
        long now = System.currentTimeMillis();
        for (ClientHandler c : connections) {
            long silent = now - c.getLastSeen();
            if (silent > heartbeatTimeoutMs) {
                Log.warn("HEARTBEAT TIMEOUT: " + c.label() + " silent for " + silent / 1000 + " s -> closing connection");
                c.close("heartbeat timeout (" + silent / 1000 + " s without messages)");
            }
        }
    }

    // ================================================================ helpers

    private void broadcastNotice(String text, ClientHandler except) {
        Message notice = Message.notice(text);
        for (ClientHandler c : registry.values()) {
            if (c != except) {
                c.send(notice);
            }
        }
    }

    private List<ClientHandler> byRole(Role role) {
        List<ClientHandler> list = new ArrayList<>();
        for (ClientHandler c : registry.values()) {
            if (c.getRole() == role) {
                list.add(c);
            }
        }
        list.sort((a, b) -> a.getName().compareTo(b.getName()));
        return list;
    }

    private ClientHandler findFirst(Role role) {
        List<ClientHandler> list = byRole(role);
        return list.isEmpty() ? null : list.get(0);
    }

    private static List<String> names(List<ClientHandler> list) {
        List<String> n = new ArrayList<>();
        for (ClientHandler c : list) {
            n.add(c.getName());
        }
        return n;
    }

    private String onlineSummary() {
        return "TASK=" + names(byRole(Role.TASK)) + " SOLVER=" + names(byRole(Role.SOLVER))
                + " SCORE=" + names(byRole(Role.SCORE));
    }

    private Message servicesMessage() {
        List<Object> list = new ArrayList<>();
        for (Role r : Role.values()) {
            for (ClientHandler c : byRole(r)) {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("name", c.getName());
                s.put("role", r.name());
                s.put("address", c.getRemoteAddress());
                s.put("connectedSince", new SimpleDateFormat("HH:mm:ss").format(new Date(c.getConnectedAt())));
                list.add(s);
            }
        }
        return new Message(MessageType.SERVICES).put("services", list);
    }

    // ================================================================ console

    private void printHelp() {
        Log.print("Gateway commands:  list | stats | help | quit");
    }

    private boolean command(String line) {
        switch (line.toLowerCase()) {
            case "list" -> {
                Log.print("Registered services: " + registry.size());
                for (Role r : Role.values()) {
                    for (ClientHandler c : byRole(r)) {
                        long ago = (System.currentTimeMillis() - c.getLastSeen()) / 1000;
                        Log.print(String.format("  %-7s %-20s %-22s last seen %d s ago", r, c.getName(), c.getRemoteAddress(), ago));
                    }
                }
            }
            case "stats" -> Log.print("Open connections: " + connections.size() + ", registered: " + registry.size()
                    + ", routed messages: " + routedMessages.get());
            case "help" -> printHelp();
            case "quit", "exit" -> {
                return false;
            }
            default -> Log.print("Unknown command. " + "Type 'help'.");
        }
        return true;
    }
}
