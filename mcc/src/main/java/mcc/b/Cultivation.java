package mcc.b;

import static mcc.b.CharacterRules.MAX_LEVEL;
import static mcc.b.CharacterRules.WINDOW_SECONDS;

import java.util.Objects;

/** 4.2. Immutable progress. Times are monotonic server seconds, never client time. */
public record Cultivation(Track xing, Track ming, long asOfSecond, Window window) {
    public enum Activity {
        MELEE(1, 2), RANGED(2, 1), SPELL(2, 1), GATHER(1, 2), CRAFT(2, 1),
        MACHINE_WORK(2, 1), BUILD(1, 2), EXPLORE(2, 2), CARE(2, 1);

        final int xing, ming;
        Activity(int xing, int ming) { this.xing = xing; this.ming = ming; }
    }

    /** Eligibility comes from validated, equipped techniques only. */
    public enum Match { NONE, XING, MING, BOTH }

    public static int cost(int level) {
        if (level < 0 || level >= MAX_LEVEL) throw new IllegalArgumentException("no next level");
        return 10 + 5 * (level / 20);
    }

    public record Track(int level, double remainder) {
        public Track {
            if (level < 0 || level > MAX_LEVEL || !Double.isFinite(remainder) || remainder < 0
                    || (level == MAX_LEVEL ? remainder != 0 : remainder >= cost(level))) {
                throw new IllegalArgumentException("invalid level or unspent XP");
            }
        }

        public Track earn(double xp) {
            if (!Double.isFinite(xp) || xp < 0) throw new IllegalArgumentException("invalid XP");
            int next = level;
            double left = remainder + xp;
            while (next < MAX_LEVEL && left >= cost(next)) {
                left -= cost(next);
                next++;
            }
            return new Track(next, next == MAX_LEVEL ? 0 : left);
        }
    }

    public record Award(double xing, double ming) {}

    public record Window(long startSecond, int startXing, int startMing, int maxXing, int maxMing,
                         boolean matchXing, boolean matchMing) {
        public Window {
            if (startSecond < 0 || startXing < 0 || startXing > MAX_LEVEL
                    || startMing < 0 || startMing > MAX_LEVEL
                    || maxXing < 1 || maxXing > 2 || maxMing < 1 || maxMing > 2) {
                throw new IllegalArgumentException("invalid active window");
            }
        }

        public Award award() {
            int gap = startXing - startMing;
            double factor = Math.abs(gap) > 20 ? 1.50 : Math.abs(gap) > 10 ? 1.25 : 1;
            // One point for both slots combined. At equal levels use xing deterministically.
            boolean bonusXing = matchXing && (!matchMing || gap <= 0);
            return new Award((maxXing + (bonusXing ? 1 : 0)) * (gap < 0 ? factor : 1),
                    (maxMing + (matchMing && !bonusXing ? 1 : 0)) * (gap > 0 ? factor : 1));
        }
    }

    public Cultivation {
        Objects.requireNonNull(xing);
        Objects.requireNonNull(ming);
        if (asOfSecond < 0 || window != null && (window.startSecond > asOfSecond
                || asOfSecond - window.startSecond >= WINDOW_SECONDS
                || window.startXing > xing.level || window.startMing > ming.level)) {
            throw new IllegalArgumentException("inconsistent window");
        }
    }

    public static Cultivation atLevels(int xing, int ming) {
        return new Cultivation(new Track(xing, 0), new Track(ming, 0), 0, null);
    }

    public CharacterRules.Panel panel() {
        return CharacterRules.panel(xing.level, ming.level);
    }

    /** Close a nonempty [start, start+60) just once. Skipped empty intervals pay nothing. */
    public Cultivation advance(long second) {
        if (second < asOfSecond) throw new IllegalArgumentException("clock moved backwards");
        if (second == asOfSecond) return this;
        if (window == null || second - window.startSecond < WINDOW_SECONDS) {
            return new Cultivation(xing, ming, second, window);
        }
        Award xp = window.award();
        return new Cultivation(xing.earn(xp.xing), ming.earn(xp.ming), second, null);
    }

    public Cultivation activity(long second, Activity action, Match match) {
        Objects.requireNonNull(match);
        Cultivation now = advance(second);
        Window w = now.window;
        boolean x = match == Match.XING || match == Match.BOTH;
        boolean m = match == Match.MING || match == Match.BOTH;
        Window next = w == null
                ? new Window(second, now.xing.level, now.ming.level, action.xing, action.ming, x, m)
                : new Window(w.startSecond, w.startXing, w.startMing,
                        Math.max(w.maxXing, action.xing), Math.max(w.maxMing, action.ming),
                        w.matchXing || x, w.matchMing || m);
        return new Cultivation(now.xing, now.ming, second, next);
    }

    /** Firsts bypass caps and catch-up. Keep any active window's original levels. */
    Cultivation first(long second, boolean boss) {
        Cultivation now = advance(second);
        int amount = boss ? 15 : 5;
        return new Cultivation(now.xing.earn(amount), now.ming.earn(amount), second, now.window);
    }
}
