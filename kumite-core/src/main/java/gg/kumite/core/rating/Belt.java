package gg.kumite.core.rating;

import java.util.Objects;

/**
 * A belt (league) reached from a minimum rating.
 *
 * @param name      display name, e.g. "Black"
 * @param color     hex color like {@code #52525B}
 * @param minRating lowest rating of the belt
 */
public record Belt(String name, String color, int minRating) {

    public Belt {
        Objects.requireNonNull(name);
        Objects.requireNonNull(color);
        if (name.isBlank()) {
            throw new IllegalArgumentException("A belt needs a name");
        }
        if (!color.matches("#[0-9A-Fa-f]{6}")) {
            throw new IllegalArgumentException("Belt color must look like #F2F2F2: " + color);
        }
    }
}
