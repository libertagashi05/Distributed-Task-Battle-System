package taskbattle.common;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Thread-safe console logger. Every line shows time, service, level and the THREAD name,
 * so the multithreading is visible in the console. Lines are also appended to logs/<service>.log.
 */
public final class Log {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static String service = "APP";
    private static PrintWriter file;

    private Log() {
    }

    public static synchronized void init(String serviceName) {
        service = serviceName;
        try {
            Files.createDirectories(Path.of("logs"));
            String fileName = "logs/" + serviceName.toLowerCase().replaceAll("[^a-z0-9_-]", "_") + ".log";
            file = new PrintWriter(new FileWriter(fileName, true), true);
            file.println("==================== " + service + " started ====================");
        } catch (IOException e) {
            System.err.println("Could not open log file: " + e.getMessage());
        }
    }

    public static void info(String msg) {
        log("INFO", msg);
    }

    public static void warn(String msg) {
        log("WARN", msg);
    }

    public static void error(String msg) {
        log("ERROR", msg);
    }

    /** Plain text for the user (menus, tables) - printed without the log prefix. */
    public static synchronized void print(String text) {
        System.out.println(text);
        if (file != null) {
            file.println(text);
        }
    }

    private static synchronized void log(String level, String msg) {
        String line = String.format("[%s] [%s] [%-5s] [%s] %s",
                LocalTime.now().format(TIME), service, level, Thread.currentThread().getName(), msg);
        System.out.println(line);
        if (file != null) {
            file.println(line);
        }
    }
}
