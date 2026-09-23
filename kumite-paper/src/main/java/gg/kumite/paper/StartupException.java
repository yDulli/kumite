package gg.kumite.paper;

/**
 * Kumite cannot start. The message is logged as is and should tell the admin what to fix.
 */
final class StartupException extends Exception {

    private static final long serialVersionUID = 1L;

    StartupException(String message, Throwable cause) {
        super(message, cause);
    }
}
