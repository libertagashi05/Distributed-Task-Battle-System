package taskbattle.common;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.function.Predicate;

/** Reads console commands on the main thread. The handler returns false to quit. */
public final class ConsoleInput {

    private ConsoleInput() {
    }

    public static void run(Predicate<String> handler) {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        try {
            String line;
            while ((line = in.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                try {
                    if (!handler.test(line)) {
                        return;
                    }
                } catch (RuntimeException e) {
                    Log.error("Command failed: " + e);
                }
            }
        } catch (IOException e) {
            Log.warn("Console input closed: " + e.getMessage());
        }
        // stdin was closed (e.g. started in the background) - keep the service running.
        Log.info("No console input available - service keeps running (Ctrl+C to stop).");
        try {
            Thread.currentThread().join();
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
