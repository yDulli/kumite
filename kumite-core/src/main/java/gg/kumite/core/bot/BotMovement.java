package gg.kumite.core.bot;

/**
 * Where a practice bot wants to walk: at the target from far away, circling it (strafing) in fighting range,
 * backing off when it is too close. Pure math, one decision per tick.
 */
public final class BotMovement {

    /** Closer than this (blocks) the bot backs off a little. */
    static final double TOO_CLOSE = 1.3;

    /**
     * Horizontal velocity for this tick.
     *
     * @param dx       target x minus bot x
     * @param dz       target z minus bot z
     * @param strafing +1 or -1: which way the bot circles right now
     * @return {vx, vz}
     */
    public static double[] velocity(double dx, double dz, BotDifficulty difficulty, int strafing) {
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 1e-6) {
            return new double[] {0, 0};
        }
        double dirX = dx / distance;
        double dirZ = dz / distance;
        double forward;
        if (distance > difficulty.reach() * 0.9) {
            forward = difficulty.speed();
        } else if (distance < TOO_CLOSE) {
            forward = -difficulty.speed() * 0.5;
        } else {
            forward = difficulty.speed() * 0.25;
        }
        double sideways = distance < difficulty.reach() + 2 ? difficulty.strafe() : difficulty.strafe() * 0.5;
        // Perpendicular to the direction, left or right.
        double vx = dirX * forward - dirZ * sideways * strafing;
        double vz = dirZ * forward + dirX * sideways * strafing;
        double length = Math.sqrt(vx * vx + vz * vz);
        double max = difficulty.speed() * 1.1;
        if (length > max) {
            vx = vx / length * max;
            vz = vz / length * max;
        }
        return new double[] {vx, vz};
    }

    /** Yaw (Minecraft degrees) that looks along (dx, dz). */
    public static float yaw(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** Pitch (Minecraft degrees, positive = down) that looks at a point {@code dy} higher, {@code distance} away. */
    public static float pitch(double dy, double distance) {
        return (float) -Math.toDegrees(Math.atan2(dy, Math.max(distance, 1e-6)));
    }

    private BotMovement() {
    }
}
