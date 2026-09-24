package gg.kumite.core.rating;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The belts from lowest to highest and the Dan ranks of the best players: place 1 is the highest Dan
 * ({@code danRanks}. Dan), place {@code danRanks} the 1. Dan.
 */
public final class BeltLadder {

    private final List<Belt> belts;
    private final int danRanks;

    /**
     * @param belts    at least one belt; sorted by minimum rating here
     * @param danRanks how many top players carry a Dan rank (0 = none)
     */
    public BeltLadder(List<Belt> belts, int danRanks) {
        if (belts.isEmpty()) {
            throw new IllegalArgumentException("At least one belt is needed");
        }
        if (danRanks < 0) {
            throw new IllegalArgumentException("danRanks must not be negative");
        }
        this.belts = belts.stream().sorted(Comparator.comparingInt(Belt::minRating)).toList();
        this.danRanks = danRanks;
    }

    public List<Belt> belts() {
        return belts;
    }

    public int danRanks() {
        return danRanks;
    }

    /** The belt of a rating; ratings below the lowest threshold get the lowest belt. */
    public Belt belt(double rating) {
        Belt result = belts.getFirst();
        for (Belt belt : belts) {
            if (rating >= belt.minRating()) {
                result = belt;
            }
        }
        return result;
    }

    /** The belt above, if any. */
    public Optional<Belt> next(Belt belt) {
        int index = belts.indexOf(belt);
        return index >= 0 && index + 1 < belts.size() ? Optional.of(belts.get(index + 1)) : Optional.empty();
    }

    /** Whether {@code after} is a higher belt than {@code before}. */
    public boolean isPromotion(Belt before, Belt after) {
        return belts.indexOf(after) > belts.indexOf(before);
    }

    /** The Dan rank of a leaderboard position (1 = best), if it has one. */
    public OptionalInt dan(int position) {
        if (position < 1 || position > danRanks) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(danRanks - position + 1);
    }
}
