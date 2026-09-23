package gg.kumite.paper.config;

/**
 * A configuration file is missing, unreadable or contains a value Kumite cannot work with.
 * The message is shown to admins as is, so it must be short and actionable.
 */
public final class ConfigException extends Exception {

    private static final long serialVersionUID = 1L;

    public ConfigException(String message) {
        super(message);
    }

    public ConfigException(String message, Throwable cause) {
        super(message, cause);
    }
}
