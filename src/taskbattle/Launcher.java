package taskbattle;

import java.util.Arrays;

import taskbattle.gateway.GatewayService;
import taskbattle.gui.ScoreboardGui;
import taskbattle.score.ScoreService;
import taskbattle.solver.SolverService;
import taskbattle.task.TaskService;

/**
 * Entry point of taskbattle.jar. Each service is a separate Java application (separate process):
 *   java -jar taskbattle.jar gateway [--port 5000]
 *   java -jar taskbattle.jar score   --host <gatewayIP>
 *   java -jar taskbattle.jar task    --host <gatewayIP>
 *   java -jar taskbattle.jar solver  --host <gatewayIP> --name Alice
 *   java -jar taskbattle.jar gui     --rmi-host <scoreIP>
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            usage();
            return;
        }
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (args[0].toLowerCase()) {
            case "gateway" -> GatewayService.main(rest);
            case "task" -> TaskService.main(rest);
            case "solver" -> SolverService.main(rest);
            case "score" -> ScoreService.main(rest);
            case "gui" -> ScoreboardGui.main(rest);
            default -> usage();
        }
    }

    private static void usage() {
        System.out.println("""
                Distributed Task Battle System
                Usage: java -jar taskbattle.jar <service> [options]

                  gateway  [--port 5000] [--timeout 15]
                  score    --host <gatewayIP> [--port 5000] [--rmi-port 1099] [--advertise-ip <myIP>]
                  task     --host <gatewayIP> [--name TaskMaster] [--prefix T] [--rmi-host <scoreIP>] [--auto 8]
                  solver   --host <gatewayIP> --name <name> [--rmi-host <scoreIP>] [--auto] [--threads 4]
                  gui      --rmi-host <scoreIP> [--rmi-port 1099]
                """);
    }
}
