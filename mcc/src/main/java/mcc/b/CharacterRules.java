package mcc.b;

import java.util.List;
import java.util.Objects;

/** 4.1 / 5.1–5.2. Health points, fractional bonuses and seconds throughout. */
public final class CharacterRules {
    private CharacterRules() {}

    public static final int MAX_LEVEL = 100;
    public static final int WINDOW_SECONDS = 60;
    public static final int BAG_SLOTS = 144;
    public static final int BAG_UPGRADES = 7;
    public static final String BAG_ITEM = "sophisticatedbackpacks:netherite_backpack";
    public static final List<String> STARTS = List.of(
            "mcc:start_01", "mcc:start_02", "mcc:start_03", "mcc:start_04",
            "mcc:start_05", "mcc:start_06", "mcc:start_07");

    private static double checked(double value) {
        if (!Double.isFinite(value) || value < 0 || value > MAX_LEVEL) {
            throw new IllegalArgumentException("expected 0..100, got " + value);
        }
        return value;
    }

    public static double rank(double xing, double ming) {
        checked(xing);
        checked(ming);
        return 0.75 * Math.min(xing, ming) + 0.25 * Math.max(xing, ming);
    }

    public static double baseUltimate(double rank) {
        return 6 + 0.08 * checked(rank);
    }

    public record Panel(double rank, int maxHealth, double maxMana, double flatAttack,
                        double physicalDamage, double spellPower, double manaRegen,
                        double movementSpeed, double knockbackResistance, double baseUltimate) {}

    public static Panel panel(double xing, double ming) {
        double r = rank(xing, ming);
        return new Panel(r, 20 + 2 * (int) Math.floor(r / 10), 100 + 2 * r, 0.04 * r,
                0.003 * r, 0.003 * r, 0.003 * r, 0.0005 * r, 0.001 * r, baseUltimate(r));
    }

    public enum Driver {
        PHYSICAL("physical"), UNIVERSAL("universal"), MAGIC("magic");
        public final String id;
        Driver(String id) { this.id = id; }
    }

    public record Slots(int gongfa, int ultimate, int legacy) {}

    public enum Origin {
        TIANYAN("mcc:origin_01", "天厌", 1, 1, 1),
        CANGMING("mcc:origin_02", "沧溟", 1, 1, 1),
        XINGZHIZI("mcc:origin_03", "星之子", 1, 1, 1),
        ZHUZHAO("mcc:origin_04", "烛照", 1, 1, 1),
        YINIANQIANJI("mcc:origin_05", "一念千机", 1, 1, 1),
        YONGHENGHUIXIANG("mcc:origin_06", "永恒回响", 1, 1, 1),
        HUANGQUAN("mcc:origin_07", "黄泉借火", 1, 1, 1),
        FANGU("mcc:origin_08", "凡骨", 1, 1, 2),
        LIANGYI("mcc:origin_09", "阴阳两仪", 2, 2, 1),
        TIANJUAN("mcc:origin_10", "天眷", 1, 1, 1);

        public final String id;
        public final String name;
        public final Slots slots;

        Origin(String id, String name, int gongfa, int ultimate, int legacy) {
            this.id = id;
            this.name = name;
            this.slots = new Slots(gongfa, ultimate, legacy);
        }

        public static Origin fromId(String id) {
            for (Origin o : values()) if (o.id.equals(id)) return o;
            throw new IllegalArgumentException("unknown origin: " + id);
        }

        /** Browsing, trading and basic work do not go through the combat gate. */
        public boolean supports(Driver category) {
            return switch (category) {
                case PHYSICAL -> this != TIANJUAN;
                case MAGIC -> this != TIANYAN;
                case UNIVERSAL -> true;
            };
        }

        /** A universal ability still needs a concrete, permitted mode to activate. */
        public boolean allows(Driver category, Driver actual) {
            Objects.requireNonNull(category);
            Objects.requireNonNull(actual);
            return actual != Driver.UNIVERSAL && (category == Driver.UNIVERSAL || category == actual)
                    && supports(actual);
        }

        public boolean warnBeforeConfirm(String startId) {
            return this == TIANYAN && "mcc:start_05".equals(startId);
        }
    }
}
