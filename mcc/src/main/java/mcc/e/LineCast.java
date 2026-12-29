package mcc.e;

/** One player's mcc:ult_01. Only the cooldown deadline survives a disconnect. */
public final class LineCast {
    private final long cooldownUntil;
    private final long hitAt;
    private final double damage;

    private LineCast(long cooldownUntil, long hitAt, double damage) {
        this.cooldownUntil = cooldownUntil;
        this.hitAt = hitAt;
        this.damage = damage;
    }

    public static LineCast restore(long cooldownUntil) {
        return new LineCast(cooldownUntil, -1, 0);
    }

    public long cooldownUntil() {
        return cooldownUntil;
    }

    /** Invoke only on a validated release. Charging and cancelling before release are free. */
    public LineCast release(long tick, double u, double heldSeconds, double ultimateCdr, double spellCdr) {
        if (tick < cooldownUntil || hitAt >= 0) throw new IllegalStateException("Unavailable");
        long deadline = tick + UltimateRules.cooldownTicks(45, ultimateCdr, spellCdr);
        return new LineCast(deadline, tick + 7, UltimateRules.line(u, heldSeconds));
    }

    public LineCast interrupt() {
        return restore(cooldownUntil);
    }

    public record Result(LineCast state, double damage) {}

    public Result resolve(long tick) {
        if (hitAt < 0 || tick < hitAt) return new Result(this, 0);
        return new Result(restore(cooldownUntil), damage);
    }
}
