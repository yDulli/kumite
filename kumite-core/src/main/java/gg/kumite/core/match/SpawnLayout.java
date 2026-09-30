package gg.kumite.core.match;

import java.util.ArrayList;
import java.util.List;

/**
 * Where every player of a match starts. With at most as many teams as the arena has spawns, each team starts at its
 * spawn and team mates stand side by side (across the spawn's view direction). With more teams (free for all), the
 * players are spread evenly along the path through the spawns, everyone facing the middle. The {@link Shape#RING} puts
 * everyone on a circle around the middle instead (king of the hill: nobody starts on the hill).
 */
public final class SpawnLayout {

    /** Distance between team mates standing side by side. */
    static final double SPACING = 1.2;

    /** How the players of a free for all stand. */
    public enum Shape {
        /** Along the path through the spawns (the middle one of an odd number stands in the middle). */
        LINE,
        /** Evenly on a circle around the spawns' middle, as far out as the spawns. */
        RING
    }

    /** A position with view direction (Minecraft yaw: 0 = south/+z, 90 = west/-x). */
    public record Point(double x, double y, double z, float yaw, float pitch) {
    }

    private SpawnLayout() {
    }

    /**
     * @param spawns    the arena's spawns (at least two)
     * @param teamSizes players per team
     * @return per team, one start position per player
     */
    public static List<List<Point>> layout(List<Point> spawns, List<Integer> teamSizes) {
        return layout(spawns, teamSizes, Shape.LINE);
    }

    /** Like {@link #layout(List, List)}; a {@link Shape#RING} puts every player on the ring, whatever the teams. */
    public static List<List<Point>> layout(List<Point> spawns, List<Integer> teamSizes, Shape shape) {
        if (spawns.size() < 2) {
            throw new IllegalArgumentException("An arena needs at least two spawns");
        }
        if (shape == Shape.RING) {
            return ring(spawns, teamSizes);
        }
        return teamSizes.size() <= spawns.size() ? teams(spawns, teamSizes) : spread(spawns, teamSizes);
    }

    /** The middle of the spawns (x, y, z; yaw and pitch zero). */
    public static Point center(List<Point> spawns) {
        return new Point(spawns.stream().mapToDouble(Point::x).average().orElse(0),
                spawns.stream().mapToDouble(Point::y).average().orElse(0),
                spawns.stream().mapToDouble(Point::z).average().orElse(0), 0, 0);
    }

    /** How far the spawns are from their middle on average (horizontally): the radius of the ring. */
    public static double ringRadius(List<Point> spawns) {
        Point center = center(spawns);
        return spawns.stream().mapToDouble(spawn -> distance(spawn, center)).average().orElse(0);
    }

    private static List<List<Point>> ring(List<Point> spawns, List<Integer> teamSizes) {
        int players = teamSizes.stream().mapToInt(Integer::intValue).sum();
        Point center = center(spawns);
        double radius = ringRadius(spawns);
        Point first = spawns.getFirst();
        // Start where the first spawn is, then go around.
        double start = Math.atan2(first.z() - center.z(), first.x() - center.x());
        List<Point> positions = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            double angle = start + 2 * Math.PI * i / players;
            double x = center.x() + Math.cos(angle) * radius;
            double z = center.z() + Math.sin(angle) * radius;
            positions.add(new Point(x, center.y(), z, facing(x, z, center.x(), center.z(), first.yaw()), 0));
        }
        return split(positions, teamSizes);
    }

    private static List<List<Point>> teams(List<Point> spawns, List<Integer> teamSizes) {
        List<List<Point>> result = new ArrayList<>();
        for (int team = 0; team < teamSizes.size(); team++) {
            Point spawn = spawns.get(team);
            int size = teamSizes.get(team);
            double yaw = Math.toRadians(spawn.yaw());
            // Right-hand direction of someone looking along the yaw.
            double rightX = -Math.cos(yaw);
            double rightZ = -Math.sin(yaw);
            List<Point> points = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                double offset = (i - (size - 1) / 2.0) * SPACING;
                points.add(new Point(spawn.x() + rightX * offset, spawn.y(), spawn.z() + rightZ * offset, spawn.yaw(),
                        spawn.pitch()));
            }
            result.add(points);
        }
        return result;
    }

    private static List<List<Point>> spread(List<Point> spawns, List<Integer> teamSizes) {
        int players = teamSizes.stream().mapToInt(Integer::intValue).sum();
        double[] lengths = new double[spawns.size() - 1];
        double total = 0;
        for (int i = 0; i < lengths.length; i++) {
            lengths[i] = distance(spawns.get(i), spawns.get(i + 1));
            total += lengths[i];
        }
        double centerX = spawns.stream().mapToDouble(Point::x).average().orElse(0);
        double centerZ = spawns.stream().mapToDouble(Point::z).average().orElse(0);
        List<Point> positions = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            double target = players == 1 ? 0 : total * i / (players - 1);
            int segment = 0;
            while (segment < lengths.length - 1 && target > lengths[segment]) {
                target -= lengths[segment];
                segment++;
            }
            Point from = spawns.get(segment);
            Point to = spawns.get(segment + 1);
            double t = lengths[segment] == 0 ? 0 : Math.min(1, target / lengths[segment]);
            double x = from.x() + (to.x() - from.x()) * t;
            double y = from.y() + (to.y() - from.y()) * t;
            double z = from.z() + (to.z() - from.z()) * t;
            positions.add(new Point(x, y, z, facing(x, z, centerX, centerZ, from.yaw()), 0));
        }
        return split(positions, teamSizes);
    }

    private static List<List<Point>> split(List<Point> positions, List<Integer> teamSizes) {
        List<List<Point>> result = new ArrayList<>();
        int next = 0;
        for (int size : teamSizes) {
            result.add(List.copyOf(positions.subList(next, next + size)));
            next += size;
        }
        return result;
    }

    /** Yaw that looks from (x, z) towards the center; players standing on the center keep {@code fallback}. */
    static float facing(double x, double z, double centerX, double centerZ, float fallback) {
        double dx = centerX - x;
        double dz = centerZ - z;
        if (Math.abs(dx) < 1e-6 && Math.abs(dz) < 1e-6) {
            return fallback;
        }
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private static double distance(Point a, Point b) {
        double dx = a.x() - b.x();
        double dz = a.z() - b.z();
        return Math.sqrt(dx * dx + dz * dz);
    }
}
