package taskbattle.common;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * TCP client used by the Task, Solver and Score services to talk to the Gateway.
 *
 * Threads:
 *  - "gateway-reader"  : connects, registers, then blocks reading incoming JSON lines.
 *                        If the connection breaks it waits 3 s and reconnects automatically.
 *  - "heartbeat-N"     : sends a HEARTBEAT every 5 s so the Gateway knows we are alive.
 * send() can be called from any thread (it is synchronized).
 */
public class GatewayClient {

    public static final int HEARTBEAT_INTERVAL_SEC = 5;
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int RECONNECT_DELAY_MS = 3000;

    private final String host;
    private final int port;
    private final Role role;
    private final String name;
    private final Consumer<Message> handler;
    private final ScheduledExecutorService heartbeat =
            Executors.newSingleThreadScheduledExecutor(new NamedThreadFactory("heartbeat", true));

    private volatile boolean running = true;
    private volatile boolean registered = false;
    private volatile Socket socket;
    private volatile PrintWriter out;

    public GatewayClient(String host, int port, Role role, String name, Consumer<Message> handler) {
        this.host = host;
        this.port = port;
        this.role = role;
        this.name = name;
        this.handler = handler;
    }

    public void start() {
        Thread reader = new Thread(this::connectionLoop, "gateway-reader");
        reader.setDaemon(true);
        reader.start();
        heartbeat.scheduleAtFixedRate(() -> {
            if (out != null) {
                send(new Message(MessageType.HEARTBEAT));
            }
        }, HEARTBEAT_INTERVAL_SEC, HEARTBEAT_INTERVAL_SEC, TimeUnit.SECONDS);
    }

    private void connectionLoop() {
        while (running) {
            try (Socket s = new Socket()) {
                Log.info("Connecting to Gateway " + host + ":" + port + " ...");
                s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
                s.setTcpNoDelay(true);
                s.setKeepAlive(true);
                socket = s;
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                PrintWriter writer = new PrintWriter(new BufferedWriter(
                        new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8)), true);
                Log.info("TCP connection established " + s.getLocalAddress().getHostAddress() + ":"
                        + s.getLocalPort() + " -> " + host + ":" + port + ". Registering as " + role + " '" + name + "'");
                // REGISTER is written directly; other threads may only send after REGISTER_ACK.
                writer.println(new Message(MessageType.REGISTER).put("role", role.name()).put("name", name).toJson());

                String line;
                while (running && (line = in.readLine()) != null) {
                    Message msg;
                    try {
                        msg = Message.parse(line);
                    } catch (IllegalArgumentException e) {
                        Log.warn("Ignoring invalid message from Gateway: " + e.getMessage());
                        continue;
                    }
                    if (MessageType.REGISTER_ACK.equals(msg.type())) {
                        out = writer;
                        registered = true;
                        Log.info("REGISTERED at Gateway: " + msg.getString("message"));
                    }
                    try {
                        handler.accept(msg);
                    } catch (RuntimeException e) {
                        Log.error("Error while handling " + msg.type() + ": " + e);
                    }
                }
                if (running) {
                    Log.warn("Gateway closed the connection.");
                }
            } catch (IOException e) {
                if (running) {
                    Log.warn("Cannot reach Gateway at " + host + ":" + port + " -> " + e.getMessage());
                }
            } finally {
                registered = false;
                out = null;
                socket = null;
            }
            if (running) {
                Log.info("Reconnecting in " + RECONNECT_DELAY_MS / 1000 + " seconds...");
                try {
                    Thread.sleep(RECONNECT_DELAY_MS);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /** Sends a message to the Gateway. Returns false if we are not connected. */
    public boolean send(Message m) {
        PrintWriter w = out;
        if (w == null) {
            return false;
        }
        synchronized (this) {
            w.println(m.toJson());
            return !w.checkError();
        }
    }

    public boolean isConnected() {
        return registered;
    }

    public String getName() {
        return name;
    }

    public void stop() {
        running = false;
        heartbeat.shutdownNow();
        Socket s = socket;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // closing anyway
            }
        }
    }
}
