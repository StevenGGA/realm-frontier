package mcc.b;

import java.util.Objects;

/** 5.4. Whole-second test model. Normal HP, mitigation, scoring and death side effects stay outside. */
public record Life(Phase phase, boolean opportunityUsed, long startSecond, double initialHealth,
                   double extraDamage, double returnedHealth, long deaths) {
    public static final int BORROW_SECONDS = 6;
    public enum Phase { NORMAL, BORROWED, DEAD }
    public enum Event { NEW_FIGHT, FATAL, EXTRA_DAMAGE, HEAL, CREDITED_HOSTILE_KILL, RESPAWN }

    public Life {
        Objects.requireNonNull(phase);
        if (deaths < 0 || startSecond < 0 || !Double.isFinite(initialHealth)
                || !Double.isFinite(extraDamage) || !Double.isFinite(returnedHealth)
                || initialHealth < 0 || extraDamage < 0 || returnedHealth < 0
                || phase == Phase.BORROWED && (!opportunityUsed || initialHealth <= extraDamage)) {
            throw new IllegalArgumentException("invalid life state");
        }
    }

    public static Life initial() { return new Life(Phase.NORMAL, false, 0, 0, 0, 0, 0); }

    static void validate(Event event, double points) {
        Objects.requireNonNull(event);
        if (!Double.isFinite(points) || points < 0 || event == Event.FATAL && points == 0) {
            throw new IllegalArgumentException("invalid health points");
        }
    }

    public double remaining(long second) {
        if (phase != Phase.BORROWED) return 0;
        if (second < startSecond) throw new IllegalArgumentException("clock moved backwards");
        long elapsed = second - startSecond;
        if (elapsed >= BORROW_SECONDS) return 0;
        return Math.max(0, initialHealth * ((BORROW_SECONDS - elapsed) / (double) BORROW_SECONDS)
                - extraDamage);
    }

    private Life death() {
        return new Life(Phase.DEAD, opportunityUsed, 0, 0, 0, 0, deaths + 1);
    }

    Life advance(long second) {
        return phase == Phase.BORROWED && remaining(second) == 0 ? death() : this;
    }

    /** Called after advance. FATAL carries maximum health. A credited kill is already validated. */
    Life apply(Event event, double points, long second, boolean huangquan) {
        if (phase == Phase.DEAD) {
            return event == Event.RESPAWN
                    ? new Life(Phase.NORMAL, opportunityUsed, 0, 0, 0, 0, deaths) : this;
        }
        if (phase == Phase.BORROWED) {
            return switch (event) {
                case FATAL -> death();
                case EXTRA_DAMAGE -> points >= remaining(second) ? death()
                        : new Life(phase, true, startSecond, initialHealth, extraDamage + points, 0, deaths);
                case CREDITED_HOSTILE_KILL ->
                        new Life(Phase.NORMAL, true, 0, 0, 0, remaining(second), deaths);
                default -> this; // Healing, gear changes and resets cannot extend the countdown.
            };
        }
        return switch (event) {
            case NEW_FIGHT -> new Life(Phase.NORMAL, false, 0, 0, 0, 0, deaths);
            case FATAL -> huangquan && !opportunityUsed
                    ? new Life(Phase.BORROWED, true, second, points, 0, 0, deaths) : death();
            default -> this;
        };
    }
}
