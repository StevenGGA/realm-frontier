package dev.realm.frontier.boiler;

/** All plates under a single tank receive the same extra time from one consumed crystal. */
final class Firing {
    static final int HEAT = 2;
    static final int CAP = 60 * 60 * 20;

    private Firing() {}

    static int duration(int rpm) {
        if (rpm < -32 || rpm > 32 || rpm % 8 != 0) return 0;
        return Math.abs(rpm) / 8 * 5 * 60 * 20;
    }

    static int remaining(long until, long now) {
        if (now < 0 || until <= now || until - now > CAP) return 0;
        return (int)(until - now);
    }

    static boolean fits(int longest, int duration) {
        return duration > 0 && longest >= 0 && longest <= CAP - duration;
    }
}
