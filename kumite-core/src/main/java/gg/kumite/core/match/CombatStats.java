package gg.kumite.core.match;

/**
 * Combat statistics of one player in one match. Updated from event handlers on the main thread; all counters are
 * primitive so recording does not allocate.
 */
public final class CombatStats {

    /**
     * Immutable result, stored with the match record.
     *
     * @param hits              melee hits on opponents
     * @param longestCombo      most hits in a row without being hit back
     * @param damageDealt       damage dealt to opponents (melee and arrows, after armor)
     * @param damageTaken       damage taken from any source
     * @param criticalHits      critical melee hits
     * @param potionsThrown     splash potions thrown
     * @param potionsMissed     thrown splash potions that barely hit the thrower
     * @param pearlsThrown      ender pearls thrown
     * @param goldenApplesEaten golden apples eaten
     * @param arrowsShot        arrows shot
     * @param arrowsHit         arrows that hit an opponent
     */
    public record Summary(
            int hits,
            int longestCombo,
            double damageDealt,
            double damageTaken,
            int criticalHits,
            int potionsThrown,
            int potionsMissed,
            int pearlsThrown,
            int goldenApplesEaten,
            int arrowsShot,
            int arrowsHit
    ) {

        /** Share of arrows that hit, 0–100. */
        public int bowAccuracy() {
            return arrowsShot == 0 ? 0 : Math.round(100f * arrowsHit / arrowsShot);
        }

        /** Share of splash potions that were not missed, 0–100. */
        public int potionAccuracy() {
            return potionsThrown == 0 ? 0 : Math.round(100f * (potionsThrown - potionsMissed) / potionsThrown);
        }
    }

    private int hits;
    private int combo;
    private int longestCombo;
    private double damageDealt;
    private double damageTaken;
    private int criticalHits;
    private int potionsThrown;
    private int potionsMissed;
    private int pearlsThrown;
    private int goldenApplesEaten;
    private int arrowsShot;
    private int arrowsHit;

    /** This player hit an opponent in melee. */
    public void meleeHit(double damage, boolean critical) {
        hits++;
        combo++;
        longestCombo = Math.max(longestCombo, combo);
        damageDealt += damage;
        if (critical) {
            criticalHits++;
        }
    }

    /** An arrow of this player hit an opponent. */
    public void arrowHit(double damage) {
        arrowsHit++;
        damageDealt += damage;
    }

    /** This player hurt an opponent by other means (splash potions, …); no hit, no combo. */
    public void otherDamage(double damage) {
        damageDealt += damage;
    }

    /** This player took damage; a hit by an opponent ends the current combo. */
    public void damaged(double damage, boolean byOpponent) {
        damageTaken += damage;
        if (byOpponent) {
            combo = 0;
        }
    }

    public void potionThrown() {
        potionsThrown++;
    }

    public void potionMissed() {
        potionsMissed++;
    }

    public void pearlThrown() {
        pearlsThrown++;
    }

    public void goldenAppleEaten() {
        goldenApplesEaten++;
    }

    public void arrowShot() {
        arrowsShot++;
    }

    /** Current combo (for the scoreboard). */
    public int combo() {
        return combo;
    }

    public int hits() {
        return hits;
    }

    public Summary summary() {
        return new Summary(hits, longestCombo, damageDealt, damageTaken, criticalHits, potionsThrown, potionsMissed,
                pearlsThrown, goldenApplesEaten, arrowsShot, arrowsHit);
    }
}
