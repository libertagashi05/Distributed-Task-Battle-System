package taskbattle.common;

/** All message types of the Task Battle protocol. */
public final class MessageType {

    private MessageType() {
    }

    /** client -> gateway : {role, name} */
    public static final String REGISTER = "REGISTER";
    /** gateway -> client : {clientId, message} */
    public static final String REGISTER_ACK = "REGISTER_ACK";
    /** client -> gateway every few seconds, used to detect dead clients */
    public static final String HEARTBEAT = "HEARTBEAT";
    /** task -> gateway -> solver(s) + score : {task:{...}, target} */
    public static final String TASK = "TASK";
    /** solver -> gateway -> score : {taskId, answer, timeTakenMs} */
    public static final String ANSWER = "ANSWER";
    /** score -> gateway -> solver + task services : {taskId, solver, correct, points, ...} */
    public static final String RESULT = "RESULT";
    /** any client -> gateway : asks for the list of registered services */
    public static final String LIST_SERVICES = "LIST_SERVICES";
    /** gateway -> client : {services:[...]} */
    public static final String SERVICES = "SERVICES";
    /** gateway -> client : informational message (service joined/left, delivery info) */
    public static final String NOTICE = "NOTICE";
    /** gateway -> client : {code, message} */
    public static final String ERROR = "ERROR";
}
