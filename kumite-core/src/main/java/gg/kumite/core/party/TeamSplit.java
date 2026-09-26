package gg.kumite.core.party;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Splits a party into teams for party matches.
 */
public final class TeamSplit {

    private TeamSplit() {
    }

    /** Two random teams whose sizes differ by at most one. */
    public static List<List<UUID>> split(List<UUID> members, Random random) {
        if (members.size() < 2) {
            throw new IllegalArgumentException("A split needs at least two players");
        }
        List<UUID> shuffled = new ArrayList<>(members);
        Collections.shuffle(shuffled, random);
        List<UUID> first = new ArrayList<>();
        List<UUID> second = new ArrayList<>();
        for (int i = 0; i < shuffled.size(); i++) {
            (i % 2 == 0 ? first : second).add(shuffled.get(i));
        }
        return List.of(List.copyOf(first), List.copyOf(second));
    }

    /** Every player on their own team (free for all). */
    public static List<List<UUID>> freeForAll(List<UUID> members) {
        if (members.size() < 2) {
            throw new IllegalArgumentException("A free for all needs at least two players");
        }
        return members.stream().map(List::of).toList();
    }
}
