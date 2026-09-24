package gg.kumite.core.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class BeltLadderTest {

    private final BeltLadder ladder = new BeltLadder(List.of(
            new Belt("Yellow", "#F5D547", 1350),
            new Belt("White", "#F2F2F2", 0),
            new Belt("Black", "#52525B", 2100),
            new Belt("Orange", "#F59E0B", 1500)), 10);

    @Test
    void beltsFollowTheThresholds() {
        assertThat(ladder.belt(-50).name()).isEqualTo("White");
        assertThat(ladder.belt(1349.9).name()).isEqualTo("White");
        assertThat(ladder.belt(1350).name()).isEqualTo("Yellow");
        assertThat(ladder.belt(1500).name()).isEqualTo("Orange");
        assertThat(ladder.belt(3000).name()).isEqualTo("Black");
        assertThat(ladder.belts()).extracting(Belt::name).containsExactly("White", "Yellow", "Orange", "Black");
    }

    @Test
    void promotionsAndNextBelt() {
        Belt yellow = ladder.belt(1400);
        Belt orange = ladder.belt(1550);

        assertThat(ladder.isPromotion(yellow, orange)).isTrue();
        assertThat(ladder.isPromotion(orange, yellow)).isFalse();
        assertThat(ladder.isPromotion(orange, orange)).isFalse();
        assertThat(ladder.next(yellow)).contains(orange);
        assertThat(ladder.next(ladder.belt(2200))).isEmpty();
    }

    @Test
    void placeOneIsTheTenthDan() {
        assertThat(ladder.dan(1)).hasValue(10);
        assertThat(ladder.dan(10)).hasValue(1);
        assertThat(ladder.dan(11)).isEmpty();
        assertThat(ladder.dan(0)).isEmpty();
        assertThat(new BeltLadder(List.of(new Belt("White", "#F2F2F2", 0)), 0).dan(1)).isEmpty();
    }

    @Test
    void rejectsBrokenBelts() {
        assertThatThrownBy(() -> new BeltLadder(List.of(), 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Belt("Red", "red", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Belt(" ", "#FFFFFF", 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
