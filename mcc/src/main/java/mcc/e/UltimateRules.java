package mcc.e;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** §8.2–8.3. All attack methods take the final U and return damage before mitigation. */
public final class UltimateRules {
    private UltimateRules() {}

    public static double power(double r, double g) {
        return (6 + 0.08 * nonNegative(r)) * (1 + Math.min(1, nonNegative(g)));
    }

    /** Round up once, after the two reduction caps, on the server tick grid. */
    public static long cooldownTicks(int seconds, double ultimateReduction, double spellReduction) {
        var spell = BigDecimal.valueOf(Math.min(0.5, nonNegative(spellReduction)));
        var reduction = BigDecimal.valueOf(nonNegative(ultimateReduction))
                .add(spell.multiply(BigDecimal.valueOf(0.5))).min(BigDecimal.valueOf(0.25));
        return BigDecimal.valueOf(20L * nonNegative(seconds)).multiply(BigDecimal.ONE.subtract(reduction))
                .setScale(0, RoundingMode.CEILING).longValueExact();
    }

    public static double line(double u, double heldSeconds) {
        return line(u, heldSeconds, false, 1.5);
    }

    /** The extension belongs to mcc:origin_04. Both endpoints are inclusive. */
    public static double line(double u, double heldSeconds, boolean extended, double critMultiplier) {
        nonNegative(u);
        nonNegative(critMultiplier);
        if (nonNegative(heldSeconds) < 0.8) return u * 2.6;
        if (heldSeconds > (extended ? 1.25 : 1.1)) return u * 4.8;
        return u * 4.8 * Math.clamp(critMultiplier, 1.5, 1.8);
    }

    public static double giant(double u, int sweeps, int stomps, boolean finisher) {
        if (nonNegative(sweeps) > 6 - nonNegative(stomps)) {
            throw new IllegalArgumentException("Shared budget is six attacks");
        }
        return nonNegative(u) * (2.4 * sweeps + 1.8 * stomps + (finisher ? 5.6 : 0));
    }

    public static double flurry(double u, double speed) {
        nonNegative(speed);
        int slashes = speed >= 2.4 ? 10 : speed >= 2.2 ? 9 : speed >= 2 ? 8 : speed >= 1.8 ? 7 : 6;
        return nonNegative(u) * (0.8 * slashes + 3.2);
    }

    public static double arrow(double u, double heldSeconds, double pierceDistance, double burstDistance) {
        double charge = Math.min(1, nonNegative(heldSeconds) / 1.5);
        double pierce = (2 + 2 * charge) * distanceBonus(pierceDistance);
        return nonNegative(u) * (pierce + (charge == 1 ? 2 * distanceBonus(burstDistance) : 0));
    }

    private static double distanceBonus(double distance) {
        return 1 + 0.1 * Math.min(4, Math.floor(nonNegative(distance) / 10));
    }

    public enum Shot { GUN, CANNON }

    /** One caster, one target, ordered hits. Timing and hit detection are external. */
    public static double mech(double u, Shot... shots) {
        int power = 100, marks = 0;
        double total = 0;
        for (Shot shot : shots) {
            switch (shot) {
                case GUN -> {
                    power -= 5;
                    marks = Math.min(4, marks + 1);
                    total += 0.8;
                }
                case CANNON -> {
                    power -= 30;
                    total += 4 + 0.6 * marks;
                    marks = 0;
                }
            }
            if (power < 0) throw new IllegalArgumentException("Insufficient mech power");
        }
        return nonNegative(u) * total;
    }

    /** Count is the number of distinct whitelisted kinds supplied by C, never visual swords. */
    public static double swords(double u, int count) {
        return swordHits(u, count, 4, 0, true);
    }

    /** Each target gets at most one hit per volley and one finisher per cast. */
    public static double swordHits(double u, int count, int focused, int spread, boolean finisher) {
        if (nonNegative(focused) > 4 - nonNegative(spread)) {
            throw new IllegalArgumentException("At most four volleys per target");
        }
        double bonus = 1 + 0.01 * Math.min(28, nonNegative(count));
        return nonNegative(u) * (focused + 0.65 * spread + (finisher ? 3.5 : 0)) * bonus;
    }

    public static double thunder(double u, int dashHits, boolean wet, boolean pillarHit) {
        return nonNegative(u) * (1.5 * Math.min(2, nonNegative(dashHits))
                + (pillarHit ? 5 : 0) + (wet && (dashHits > 0 || pillarHit) ? 1.5 : 0));
    }

    public static double ice(double u, double shatterSeconds, boolean frozenBefore, boolean inWater) {
        double shatter = nonNegative(shatterSeconds) <= 1 ? 4.5 : 3;
        return nonNegative(u) * (1.5 + shatter + (frozenBefore || inWater ? 1 : 0));
    }

    public static double spirits(double u, int souls) {
        return nonNegative(u) * (3 * 1.5 + 2.5 + 0.8 * Math.min(3, nonNegative(souls)));
    }

    public static double abyss(double u, int seconds, int projectiles, double extraMana) {
        double stacks = Math.min(3, nonNegative(projectiles) / 4 + Math.floor(nonNegative(extraMana) / 100));
        return nonNegative(u) * (Math.min(3, nonNegative(seconds)) + 4 + 0.5 * stacks);
    }

    public static double stars(double u, boolean closed) {
        return nonNegative(u) * (4 * 0.75 + (closed ? 3 * 2 : 3));
    }

    public static double lanternDamage(double u) {
        return nonNegative(u) * 3;
    }

    /** Share of beneficiary maximum health. Zero residents use the learned fallback. */
    public static double shield(int population) {
        if (nonNegative(population) < 5) return 0.20;
        if (population < 12) return 0.22;
        if (population < 24) return 0.24;
        if (population < 40) return 0.26;
        return 0.28;
    }

    static double nonNegative(double value) {
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Expected nonnegative finite value");
        return value;
    }

    private static int nonNegative(int value) {
        if (value < 0) throw new IllegalArgumentException("Expected nonnegative count");
        return value;
    }
}
