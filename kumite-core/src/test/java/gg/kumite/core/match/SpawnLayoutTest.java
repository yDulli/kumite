package gg.kumite.core.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import gg.kumite.core.match.SpawnLayout.Point;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpawnLayoutTest {

    // Two spawns 20 blocks apart on the z axis, looking at each other.
    private final List<Point> spawns = List.of(new Point(0.5, 64, -9.5, 0, 0), new Point(0.5, 64, 10.5, 180, 0));

    @Test
    void oneVersusOneUsesTheSpawns() {
        List<List<Point>> layout = SpawnLayout.layout(spawns, List.of(1, 1));

        assertThat(layout.get(0)).containsExactly(spawns.get(0));
        assertThat(layout.get(1)).containsExactly(spawns.get(1));
    }

    @Test
    void teamMatesStandSideBySideAcrossTheViewDirection() {
        List<List<Point>> layout = SpawnLayout.layout(spawns, List.of(2, 3));

        List<Point> first = layout.get(0);
        assertThat(first).hasSize(2);
        assertThat(first.get(0).z()).isCloseTo(-9.5, within(1e-9));
        assertThat(first.get(1).z()).isCloseTo(-9.5, within(1e-9));
        assertThat(Math.abs(first.get(0).x() - first.get(1).x())).isCloseTo(SpawnLayout.SPACING, within(1e-9));
        assertThat((first.get(0).x() + first.get(1).x()) / 2).isCloseTo(0.5, within(1e-9));
        List<Point> second = layout.get(1);
        assertThat(second).extracting(Point::x).containsExactly(0.5 - SpawnLayout.SPACING, 0.5,
                0.5 + SpawnLayout.SPACING);
        assertThat(second).allSatisfy(point -> assertThat(point.yaw()).isEqualTo(180f));
    }

    @Test
    void freeForAllSpreadsEveryoneEvenlyFacingTheMiddle() {
        List<List<Point>> layout = SpawnLayout.layout(spawns, List.of(1, 1, 1, 1, 1));

        List<Point> points = layout.stream().map(List::getFirst).toList();
        assertThat(points).extracting(Point::z).containsExactly(-9.5, -4.5, 0.5, 5.5, 10.5);
        assertThat(points).allSatisfy(point -> assertThat(point.x()).isEqualTo(0.5));
        assertThat(points.get(0).yaw()).isCloseTo(0f, within(1e-4f));
        assertThat(Math.abs(points.get(4).yaw())).isCloseTo(180f, within(1e-4f));
        // The one in the middle keeps the first spawn's direction.
        assertThat(points.get(2).yaw()).isEqualTo(0f);
    }

    @Test
    void theRingKeepsEveryoneOffTheMiddle() {
        List<List<Point>> layout = SpawnLayout.layout(spawns, List.of(1, 1, 1), SpawnLayout.Shape.RING);

        Point center = SpawnLayout.center(spawns);
        assertThat(center.x()).isCloseTo(0.5, within(1e-9));
        assertThat(center.z()).isCloseTo(0.5, within(1e-9));
        assertThat(SpawnLayout.ringRadius(spawns)).isCloseTo(10, within(1e-9));
        List<Point> points = layout.stream().map(List::getFirst).toList();
        // The first one stands on the first spawn, the others a third of the circle further each.
        assertThat(points.get(0).x()).isCloseTo(0.5, within(1e-9));
        assertThat(points.get(0).z()).isCloseTo(-9.5, within(1e-9));
        assertThat(points).allSatisfy(point -> {
            assertThat(Math.hypot(point.x() - 0.5, point.z() - 0.5)).isCloseTo(10, within(1e-9));
            assertThat(point.y()).isEqualTo(64);
        });
        assertThat(Math.hypot(points.get(1).x() - points.get(2).x(), points.get(1).z() - points.get(2).z()))
                .isCloseTo(10 * Math.sqrt(3), within(1e-9));
        assertThat(points.get(0).yaw()).isCloseTo(0f, within(1e-4f));
    }

    @Test
    void facingPointsTowardsTheCenter() {
        assertThat(SpawnLayout.facing(10, 0, 0, 0, 0)).isCloseTo(90f, within(1e-4f));
        assertThat(SpawnLayout.facing(-10, 0, 0, 0, 0)).isCloseTo(-90f, within(1e-4f));
        assertThat(SpawnLayout.facing(0, -10, 0, 0, 0)).isCloseTo(0f, within(1e-4f));
    }
}
