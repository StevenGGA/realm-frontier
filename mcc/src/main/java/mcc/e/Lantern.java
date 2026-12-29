package mcc.e;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable state for one beneficiary of mcc:ult_12. Amounts are shares of that
 * beneficiary's maximum health. Advance the server clock before applying inputs.
 */
public final class Lantern {
    private static final int INTERVAL = 2 * 20, PULSES = 4, WATCH_TICKS = 6 * 20;

    public record Source(String worldId, UUID playerUuid, long castNumber) {
        public Source {
            Objects.requireNonNull(worldId);
            Objects.requireNonNull(playerUuid);
        }
    }

    /** Use the verified linked colony even when casting in another dimension. */
    public record Colony(int population, boolean crowned) {
        public Colony {
            if (population < 0) throw new IllegalArgumentException("Negative population");
        }

        public boolean celebration() {
            return crowned && population >= 75;
        }
    }

    /** Healing due since the last tick, kept separate for each caster. */
    public record Step(Lantern state, Map<Source, Double> healing) {}

    private record Light(long start, double scale, boolean watching) {
        int pulses(long tick) {
            return (int) Math.min(PULSES, (tick - start) / INTERVAL);
        }
    }

    // One shared shield slot. Only its owner may add a conversion to the residual base.
    private record Ward(Source owner, double base, long baseEnd, double extra, long extraEnd) {
        static final Ward EMPTY = new Ward(null, 0, 0, 0, 0);

        double total() {
            return base + extra;
        }

        Ward expire(long tick) {
            return new Ward(owner, tick < baseEnd ? base : 0, baseEnd, tick < extraEnd ? extra : 0, extraEnd);
        }

        Ward refresh(Ward next) {
            return next.total() >= total() ? next : this;
        }

        Ward absorb(double damage) {
            // Spend the portion expiring first.
            double usedBase = baseEnd <= extraEnd ? Math.min(base, damage)
                    : Math.min(base, Math.max(0, damage - extra));
            return new Ward(owner, base - usedBase, baseEnd, Math.max(0, extra - (damage - usedBase)), extraEnd);
        }
    }

    private final long tick;
    private final Map<Source, Light> lights;
    private final Ward ward;

    public Lantern(long tick) {
        this(tick, Map.of(), Ward.EMPTY);
    }

    private Lantern(long tick, Map<Source, Light> lights, Ward ward) {
        if (tick < 0) throw new IllegalArgumentException("Negative server time");
        this.tick = tick;
        this.lights = Map.copyOf(lights);
        this.ward = ward;
    }

    public double shield() {
        return ward.total();
    }

    public double reduction() {
        return lights.isEmpty() ? 0 : 0.15;
    }

    public Lantern cast(Source source, Colony colony, double holyBonus, double healingBonus) {
        if (lights.containsKey(source)) return this;
        double scale = 1 + Math.min(0.5, UltimateRules.nonNegative(holyBonus) + UltimateRules.nonNegative(healingBonus));
        var next = new HashMap<>(lights);
        next.put(source, new Light(tick, scale, false));
        double initial = UltimateRules.shield(colony.population()) * scale;
        Ward incoming = new Ward(source, initial, tick + INTERVAL * PULSES, 0, 0);
        return new Lantern(tick, next, ward.refresh(incoming));
    }

    public Lantern absorb(double damageRatio) {
        return new Lantern(tick, lights, ward.absorb(UltimateRules.nonNegative(damageRatio)));
    }

    public Lantern watch(Source source) {
        Light light = lights.get(source);
        if (light == null || light.watching()) return this;
        var next = new HashMap<>(lights);
        next.put(source, new Light(light.start(), light.scale(), true));
        double remaining = source.equals(ward.owner()) ? ward.base() : 0;
        double converted = (PULSES - light.pulses(tick)) * 0.04 * light.scale();
        Ward incoming = new Ward(source, remaining, light.start() + INTERVAL * PULSES, converted, tick + WATCH_TICKS);
        return new Lantern(tick, next, ward.refresh(incoming));
    }

    public Step advanceTo(long now) {
        if (now < tick) throw new IllegalArgumentException("Server time went backwards");
        var next = new HashMap<Source, Light>();
        var healing = new HashMap<Source, Double>();
        lights.forEach((source, light) -> {
            int due = light.pulses(now) - light.pulses(tick);
            if (!light.watching() && due > 0) healing.put(source, due * 0.05 * light.scale());
            if (light.pulses(now) < PULSES) next.put(source, light);
        });
        return new Step(new Lantern(now, next, ward.expire(now)), Map.copyOf(healing));
    }
}
