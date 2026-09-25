package gg.kumite.core.kit;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.core.kit.KitRoom.Stack;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class KitRoomTest {

    private final KitRoom room = new KitRoom(
            List.of(new Stack("sword", 1), new Stack("pearl", 16), new Stack("potion", 1), new Stack("potion", 1)),
            Set.of("cobblestone", "golden_carrot"));

    @Test
    void kitItemsInAnyArrangementAndPoolItemsInAnyAmount() {
        assertThat(room.allows(List.of(new Stack("potion", 1), new Stack("sword", 1), new Stack("pearl", 8),
                new Stack("pearl", 8), new Stack("potion", 1), new Stack("cobblestone", 64),
                new Stack("cobblestone", 64), new Stack("golden_carrot", 64)))).isTrue();
    }

    @Test
    void removingKitItemsIsFine() {
        assertThat(room.allows(List.of(new Stack("sword", 1)))).isTrue();
        assertThat(room.allows(List.of())).isTrue();
    }

    @Test
    void kitItemsCanNotBeDuplicated() {
        assertThat(room.allows(List.of(new Stack("potion", 1), new Stack("potion", 1), new Stack("potion", 1))))
                .isFalse();
        assertThat(room.allows(List.of(new Stack("pearl", 16), new Stack("pearl", 1)))).isFalse();
    }

    @Test
    void foreignItemsAreRejected() {
        assertThat(room.allows(List.of(new Stack("sword", 1), new Stack("enchanted_golden_apple", 1)))).isFalse();
        assertThat(room.inPool("cobblestone")).isTrue();
        assertThat(room.inPool("sword")).isFalse();
    }
}
