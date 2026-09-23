package gg.kumite.paper.storage;

/**
 * SQL flavour. MySQL and MariaDB share one dialect; each dialect has its own migration folder.
 */
public enum SqlDialect {
    SQLITE("sqlite"),
    MYSQL("mysql");

    private final String id;

    SqlDialect(String id) {
        this.id = id;
    }

    /** Folder name below {@code db/migration/}. */
    public String id() {
        return id;
    }
}
