package mcc.live;

import java.util.List;
import java.util.Locale;

/** Requirements of the actual fitted parts, independently of the tool's native stats. */
record Tempering(double shape, double primary, double support, double ability) {
    static Tempering read(String type, int[] tiers, List<String> installed) {
        int heads = switch (type) {
            case "tconstruct:longbow", "tconstruct:shuriken" -> 2;
            default -> 1;
        };
        int shape = switch (type) {
            case "tconstruct:longbow", "tconstruct:cleaver", "tconstruct:broad_axe",
                 "tconstruct:sledge_hammer", "tconstruct:scythe", "tconstruct:javelin" -> 10;
            default -> 0;
        };
        double sum = 0, auxiliary = 0, ability = 0;
        for (int i = 0; i < tiers.length; i++) {
            int value = switch (tiers[i]) {
                case 2 -> 10;
                case 3 -> 20;
                case 4 -> 50;
                default -> tiers[i] >= 5 ? 65 : 0;
            };
            if (i < heads) sum += value;
            else auxiliary = Math.max(auxiliary, value);
        }
        for (String id : installed) {
            int value = switch (id) {
                case "tconstruct:dual_wielding", "tconstruct:parrying", "tconstruct:multishot",
                     "tconstruct:throwing", "tconstruct:spilling" -> 20;
                case "tconstruct:ballista", "tconstruct:returning", "tconstruct:crystalshot",
                     "tconstruct:channeling" -> 35;
                default -> 0;
            };
            ability = Math.max(ability, value);
        }
        return new Tempering(shape, sum / heads, auxiliary / 2, ability);
    }

    double threshold() {
        return Math.max(Math.max(shape, primary), Math.max(support, ability));
    }

    String explanation() {
        return String.format(Locale.ROOT, "取最高项 · 器型 %.0f，主件均值 %.1f，辅件折半 %.1f，能力 %.0f",
                shape, primary, support, ability);
    }
}
