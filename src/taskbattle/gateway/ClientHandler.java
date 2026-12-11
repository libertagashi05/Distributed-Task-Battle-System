package taskbattle.gateway;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import taskbattle.common.Log;
import taskbattle.common.Message;
import taskbattle.common.Role;

/**
 * One thread per connected service. Reads JSON lines from the socket and hands them to the Gateway.
 * send() is synchronized because several threads may write to the same client at once
 * (e.g. a RESULT and a NOTICE routed from two different handler threads).
 */
class ClientHandler implements Runnable {

    private final Socket socket;
    private final GatewayService gateway;
    private final String remoteAddress;
    private final long connectedAt = System.currentTimeMillis();
    private PrintWriter out;

    private volatile Role role;
    private volatile String name;
    private volatile long lastSeen = System.currentTimeMillis();
    private volatile String closeReason;

    ClientHandler(Socket socket, GatewayService gateway) {
        this.socket = socket;
        this.gateway = gateway;
        this.remoteAddress = socket.getInetAddress().getHostAddress() + ":" + socket.getPort();
    }

    @Override
    public void run() {
        Thread.currentThread().setName("conn-" + remoteAddress);
        try {
            BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = new PrintWriter(new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)), true);
            String line;
            while ((line = in.readLine()) != null) {
                lastSeen = System.currentTimeMillis();
                Message msg;
                try {
                    msg = Message.parse(line);
                } catch (IllegalArgumentException e) {
                    Log.warn("Bad message from " + label() + ": " + e.getMessage());
                    send(Message.error("BAD_MESSAGE", "Could not parse your message: " + e.getMessage()));
                    continue;
                }
                gateway.handle(this, msg);
            }
            if (closeReason == null) {
                closeReason = "connection closed by client";
            }
        } catch (IOException e) {
            if (closeReason == null) {
                closeReason = "connection lost (" + e.getMessage() + ")";
            }
        } catch (RuntimeException e) {
            closeReason = "internal error: " + e;
            Log.error("Unexpected error in handler of " + label() + ": " + e);
        } finally {
            close(null);
            gateway.onDisconnected(this, closeReason);
        }
    }

    /** Thread-safe send; returns false if the client cannot be reached. */
    boolean send(Message m) {
        synchronized (this) {
            if (out == null || socket.isClosed()) {
                return false;
            }
            out.println(m.toJson());
            return !out.checkError();
        }
    }

    void close(String reason) {
        if (reason != null && closeReason == null) {
            closeReason = reason;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // already closed
        }
    }

    void registered(Role role, String name) {
        this.role = role;
        this.name = name;
        Thread.currentThread().setName("handler-" + role.name().toLowerCase() + "-" + name);
    }

    String label() {
        return name == null ? "unregistered client " + remoteAddress : role + " '" + name + "' (" + remoteAddress + ")";
    }

    Role getRole() {
        return role;
    }

    String getName() {
        return name;
    }

    String getRemoteAddress() {
        return remoteAddress;
    }

    long getLastSeen() {
        return lastSeen;
    }

    long getConnectedAt() {
        return connectedAt;
    }
}
