package mcc.live;

/** Conditional damage is a fraction of the already adapted main-hand estimate.
 * Native enchantments, other equipment and secondary hits never enter this pool. */
enum BladeTraits {
    PLAIN(""),
    WOOD("初锋 · 敌人生命至少 90% 时增伤 15%"),
    STONE("凿甲 · 敌人每点护甲增伤 1.5%，上限 15%"),
    IRON("可靠 · 25% 概率省下本击实际消耗的 1 耐久，破碎时无效"),
    GOLD("魔导 · 主手铁魔法法强 +8%，奥义冷却 −4%（灯火除外）"),
    DIAMOND("洞悉 · 3 秒内连击同一敌人，第 2 击 +8%，第 3 击起 +16%"),
    NETHERITE("余烬 · 同敌每击积 1 层，最多 3 层，4 秒内换敌每层增伤 8%"),
    CERTUS("导电 · 敌人浸水或淋雨时增伤 16%"),
    QUARTZ("余热 · 敌人燃烧时增伤 16%");

    static final double SPELL = .08;
    static final double SAVE = .25;
    static boolean savedWear(boolean sameHeldSword, int before, int after) {
        return sameHeldSword && before >= 0 && after == before + 1;
    }
    final String description;
    BladeTraits(String description) { this.description = description; }

    static BladeTraits of(String id) {
        return switch (id) {
            case "minecraft:wooden_sword" -> WOOD;
            case "minecraft:stone_sword" -> STONE;
            case "minecraft:iron_sword" -> IRON;
            case "minecraft:golden_sword" -> GOLD;
            case "minecraft:diamond_sword" -> DIAMOND;
            case "minecraft:netherite_sword" -> NETHERITE;
            case "ae2:certus_quartz_sword" -> CERTUS;
            case "ae2:nether_quartz_sword" -> QUARTZ;
            default -> PLAIN;
        };
    }

    String tip() {
        if (this == PLAIN || this == GOLD) return description;
        return "满蓄对敌 · " + description;
    }

    record Chain(BladeTraits kind, int target, int count, int tick) {
        boolean valid(BladeTraits held, int now) {
            int elapsed = now - tick;
            return kind == held && elapsed >= 0 && elapsed <= (kind == DIAMOND ? 60 : 80);
        }
    }

    /** Input chain contains only previously confirmed hits of this weapon type. */
    double extra(Chain chain, int target, double lifeFraction, int armor, boolean wet, boolean burning) {
        return switch (this) {
            case WOOD -> lifeFraction >= .90 ? .15 : 0;
            case STONE -> .015 * Math.clamp(armor, 0, 10);
            case DIAMOND -> chain != null && chain.target == target ? .08 * Math.min(2, chain.count) : 0;
            case NETHERITE -> chain != null && chain.target != target ? .08 * Math.min(3, chain.count) : 0;
            case CERTUS -> wet ? .16 : 0;
            case QUARTZ -> burning ? .16 : 0;
            default -> 0;
        };
    }

    Chain confirmed(Chain previous, int target, int tick) {
        if (this != DIAMOND && this != NETHERITE) return null;
        int count = previous != null && previous.target == target ? previous.count + 1 : 1;
        return new Chain(this, target, Math.min(this == DIAMOND ? 2 : 3, count), tick);
    }
}
