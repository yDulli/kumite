package gg.kumite.paper.storage;

/**
 * A versioned schema change. Its SQL lives in {@code db/migration/<dialect>/V<version>__<name>.sql}.
 *
 * @param version strictly increasing version number, starting at 1
 * @param name    snake_case description, part of the file name
 */
public record Migration(int version, String name) {

    public Migration {
        if (version < 1) {
            throw new IllegalArgumentException("Migration versions start at 1");
        }
        if (!name.matches("[a-z0-9_]+")) {
            throw new IllegalArgumentException("Migration names are snake_case: " + name);
        }
    }

    /** Classpath location of this migration's SQL for the given dialect. */
    public String resourcePath(SqlDialect dialect) {
        return "db/migration/" + dialect.id() + "/V" + version + "__" + name + ".sql";
    }
}
