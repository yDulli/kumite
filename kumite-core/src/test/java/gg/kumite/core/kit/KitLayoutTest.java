package gg.kumite.core.kit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

class KitLayoutTest {

    /** Kit: sword in 0, 30 potions (as identical items) in 1..30, pearls in 8 replaced, empty rest. */
    private static List<String> kit() {
        List<String> kit = new ArrayList<>(Collections.nCopies(KitLayout.STORAGE_SLOTS, null));
        kit.set(0, "sword");
        for (int slot = 1; slot <= 30; slot++) {
            kit.set(slot, "potion");
        }
        kit.set(8, "pearl");
        kit.set(35, "steak");
        return kit;
    }

    @Test
    void identityKeepsTheKitAsDefined() {
        List<String> kit = kit();
        KitLayout identity = KitLayout.identity();

        assertThat(identity.arrange(kit)).isEqualTo(kit);
        assertThat(identity.isValidFor(kit)).isFalse(); // identity maps empty kit slots to themselves
        assertThat(KitLayout.solve(kit, kit, Objects::equals)).get()
                .satisfies(layout -> assertThat(layout.isIdentityFor(kit)).isTrue());
    }

    @Test
    void solvesARearrangedInventoryAndReproducesIt() {
        List<String> kit = kit();
        List<String> arranged = new ArrayList<>(kit);
        Collections.swap(arranged, 0, 4);   // sword to slot 4
        Collections.swap(arranged, 8, 1);   // pearl to slot 1
        Collections.swap(arranged, 35, 31); // steak into an empty slot

        KitLayout layout = KitLayout.solve(kit, arranged, Objects::equals).orElseThrow();

        assertThat(layout.arrange(kit)).isEqualTo(arranged);
        assertThat(layout.isValidFor(kit)).isTrue();
        assertThat(layout.isIdentityFor(kit)).isFalse();
    }

    @Test
    void randomPermutationsAlwaysRoundTrip() {
        Random random = new Random(42);
        List<String> kit = kit();
        for (int run = 0; run < 200; run++) {
            List<String> arranged = new ArrayList<>(kit);
            Collections.shuffle(arranged, random);

            KitLayout layout = KitLayout.solve(kit, arranged, Objects::equals).orElseThrow();

            assertThat(layout.arrange(kit)).isEqualTo(arranged);
            assertThat(KitLayout.decode(layout.encode())).isEqualTo(layout);
        }
    }

    @Test
    void rejectsArrangementsWithForeignMissingOrDuplicatedItems() {
        List<String> kit = kit();

        List<String> foreign = new ArrayList<>(kit);
        foreign.set(31, "diamond");
        List<String> missing = new ArrayList<>(kit);
        missing.set(0, null);
        List<String> duplicated = new ArrayList<>(kit);
        duplicated.set(31, "sword");

        assertThat(KitLayout.solve(kit, foreign, Objects::equals)).isEmpty();
        assertThat(KitLayout.solve(kit, missing, Objects::equals)).isEmpty();
        assertThat(KitLayout.solve(kit, duplicated, Objects::equals)).isEmpty();
    }

    @Test
    void layoutBecomesInvalidWhenTheKitChanges() {
        List<String> kit = kit();
        List<String> arranged = new ArrayList<>(kit);
        Collections.swap(arranged, 0, 33);
        KitLayout layout = KitLayout.solve(kit, arranged, Objects::equals).orElseThrow();

        List<String> changedKit = new ArrayList<>(kit);
        changedKit.set(0, null); // admin removed the sword

        assertThat(layout.isValidFor(changedKit)).isFalse();
    }

    @Test
    void decodeRejectsGarbage() {
        assertThatThrownBy(() -> KitLayout.decode("1,2,3")).isInstanceOf(IllegalArgumentException.class);
        String[] outOfRange = new String[KitLayout.STORAGE_SLOTS];
        Arrays.fill(outOfRange, "40");
        assertThatThrownBy(() -> KitLayout.decode(String.join(",", outOfRange))).isInstanceOf(IllegalArgumentException.class);
        assertThat(Optional.of(KitLayout.identity().encode()).map(KitLayout::decode)).contains(KitLayout.identity());
    }
}
