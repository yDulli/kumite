package gg.kumite.paper.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MenuLayoutTest {

    /** 10-16, 19-25, 28-34, 37-43: the inside of a framed six-row menu. */
    private static final List<Integer> FOUR_ROWS = IntStream.rangeClosed(1, 4)
            .flatMap(row -> IntStream.rangeClosed(row * 9 + 1, row * 9 + 7)).boxed().toList();

    private static MenuLayout layout(boolean center) {
        return new MenuLayout(6, null, null, Map.of("kits", FOUR_ROWS), center);
    }

    @Test
    void withoutCenteringListsStartAtTheFirstSlot() {
        assertThat(layout(false).content("kits", 3, 54)).containsExactly(10, 11, 12);
    }

    @Test
    void aFullRowTakesTheMiddleRow() {
        assertThat(layout(true).content("kits", 7, 54)).containsExactly(19, 20, 21, 22, 23, 24, 25);
    }

    @Test
    void aShortRowIsCenteredAndEvenCountsLeaveTheCenterFree() {
        assertThat(layout(true).content("kits", 1, 54)).containsExactly(22);
        assertThat(layout(true).content("kits", 2, 54)).containsExactly(21, 23);
        assertThat(layout(true).content("kits", 3, 54)).containsExactly(21, 22, 23);
        assertThat(layout(true).content("kits", 4, 54)).containsExactly(20, 21, 23, 24);
    }

    @Test
    void moreRowsStayInTheMiddleWithTheLastRowCentered() {
        assertThat(layout(true).content("kits", 9, 54))
                .containsExactly(19, 20, 21, 22, 23, 24, 25, 30, 32);
        assertThat(layout(true).content("kits", 15, 54)).startsWith(10).endsWith(25, 31);
        assertThat(layout(true).content("kits", 40, 54)).hasSize(28);
    }

    @Test
    void spreadSlotsAreCenteredAsTheyAre() {
        MenuLayout bots = new MenuLayout(6, null, null, Map.of("difficulties", List.of(19, 21, 23, 25, 28, 30, 32, 34)), true);

        assertThat(bots.content("difficulties", 4, 54)).containsExactly(19, 21, 23, 25);
        assertThat(bots.content("difficulties", 2, 54)).containsExactly(21, 23);
    }
}
