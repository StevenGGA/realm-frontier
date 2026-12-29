package mcc.live;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import mcc.b.CharacterRules;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;

/** Directly equipped techniques only. No training events, resource grants or new save keys. */
public final class Mastery {
    private Mastery() {}

    // Values in the table are in the units shown to the player. Percentages are converted once.
    // Base multipliers scale the equipped weapon's speed, not the player's bare attack speed.
    private enum S {
        TEMPO("攻速", "minecraft:generic.attack_speed", "%", true),
        MOVE("移速", "minecraft:generic.movement_speed", "%", true),
        SWIM("游泳速度", "neoforge:swim_speed", "%", true),
        SNEAK("潜行速度", "minecraft:player.sneaking_speed", "%", true),
        JUMP("跳跃力度", "minecraft:generic.jump_strength", "%", true),
        FALL("摔伤倍率", "minecraft:generic.fall_damage_multiplier", "%", true),
        BURN("燃烧时长", "minecraft:generic.burning_time", "%", true),
        MINING("破坏速度", "minecraft:player.block_break_speed", "%", true),
        BLOCK("方块交互距离", "minecraft:player.block_interaction_range", " 格"),
        REACH("实体交互距离", "minecraft:player.entity_interaction_range", " 格"),
        SWEEP("横扫倍率", "minecraft:player.sweeping_damage_ratio", "%"),
        IMPACT("攻击击退", "minecraft:generic.attack_knockback", ""),
        POISE("击退抗性", "minecraft:generic.knockback_resistance", "%"),
        BLAST("爆炸击退抗性", "minecraft:generic.explosion_knockback_resistance", "%"),
        ARMOR("护甲", "minecraft:generic.armor", ""),
        TOUGH("护甲韧性", "minecraft:generic.armor_toughness", ""),
        CRIT("近战暴伤倍率", "irons_lib:crit_damage", "%"),
        PIERCE("护甲穿透", "irons_lib:armor_pierce", " 点"),
        ARROW("实体箭伤害", "irons_lib:arrow_damage", "%"),
        PROJECTILE("投射物伤害", "irons_lib:projectile_damage", "%"),
        HEAL("自身受治疗", "irons_lib:healing_received", "%"),
        MANA("法力上限", "irons_spellbooks:max_mana", " 点"),
        REGEN("回蓝", "irons_spellbooks:mana_regen", "%"),
        CAST("施法加速", "irons_spellbooks:cast_time_reduction", "%"),
        CDR("法术冷却缩减", "irons_spellbooks:cooldown_reduction", "%"),
        RESIST("法术抗性", "irons_spellbooks:spell_resist", "%"),
        SPELL("通用法强", "irons_spellbooks:spell_power", "%"),
        FIRE("火焰法强", "irons_spellbooks:fire_spell_power", "%"),
        ICE("冰霜法强", "irons_spellbooks:ice_spell_power", "%"),
        STORM("雷霆法强", "irons_spellbooks:lightning_spell_power", "%"),
        ENDER("末影法强", "irons_spellbooks:ender_spell_power", "%"),
        HOLY("神圣法强", "irons_spellbooks:holy_spell_power", "%"),
        BLOOD("鲜血法强", "irons_spellbooks:blood_spell_power", "%"),
        SUMMON("召唤伤害", "irons_spellbooks:summon_damage", "%");

        final String label, attribute, unit;
        final boolean scaleBase;

        S(String label, String attribute, String unit) { this(label, attribute, unit, false); }
        S(String label, String attribute, String unit, boolean scaleBase) {
            this.label = label;
            this.attribute = attribute;
            this.unit = unit;
            this.scaleBase = scaleBase;
        }

        String format(double value) {
            return label + (value > 0 ? " +" : " ") + BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() + unit;
        }
    }

    // Primary steps at I / II / III / IV / V = 1 / 2 / 3 / 4 / 6. Secondary = 0 / 1 / 1 / 2 / 2.
    private static final String[] STAGES = {"未学", "入门", "小成", "登堂", "大成", "圆满"};
    private record Style(String id, S main, double step, S side, double extra) {
        double amount(int level, boolean secondary) {
            int count = secondary ? level / 2 : level == 5 ? 6 : level;
            return Math.round((secondary ? extra : step) * count * 100) / 100.0;
        }

        String text(int level) {
            if (level == 0) return "尚未领悟";
            String first = main.format(amount(level, false));
            return STAGES[level] + "  " + first + (level < 2 ? "" : "、" + side.format(amount(level, true)));
        }
    }

    private static final Style[] STYLES = {
        // 刀剑与身法
        new Style("mcc:gf_00", S.TEMPO, 0.8, S.SWEEP, 3), // 试剑篇
        new Style("mcc:gf_01", S.TEMPO, 1, S.MOVE, 1), // 疾风劲
        new Style("mcc:gf_02", S.SWEEP, 1.5, S.TEMPO, 1.5), // 疾风连刃诀
        new Style("mcc:gf_03", S.MOVE, 0.8, S.TEMPO, 2), // 疾风无间经
        new Style("mcc:gf_04", S.TEMPO, 1.3, S.REACH, 0.08), // 疾风无量经
        new Style("mcc:gf_05", S.MOVE, 0.8, S.FALL, -4), // 踏雪无痕
        new Style("mcc:gf_06", S.SWIM, 2, S.MOVE, 1.5), // 踏雪凌波诀
        new Style("mcc:gf_07", S.FALL, -2, S.JUMP, 2.5), // 踏雪登天经
        new Style("mcc:gf_08", S.REACH, 0.04, S.TEMPO, 1.5), // 断脉经
        new Style("mcc:gf_09", S.CRIT, 1.5, S.REACH, 0.08), // 拔刀诀
        new Style("mcc:gf_10", S.REACH, 0.05, S.PIERCE, 1), // 独孤剑经
        new Style("mcc:gf_11", S.SNEAK, 2, S.REACH, 0.15), // 独孤无相剑经
        new Style("mcc:gf_12", S.SNEAK, 2.5, S.CRIT, 3), // 猎刃诀
        new Style("mcc:gf_13", S.MINING, 1.5, S.TEMPO, 1), // 草木皆兵
        new Style("mcc:gf_14", S.TEMPO, 1.1, S.CRIT, 2.5), // 返璞归真
        new Style("mcc:gf_15", S.MOVE, 0.7, S.POISE, 2), // 走桩步
        new Style("mcc:gf_16", S.JUMP, 0.8, S.FALL, -4), // 燕行步
        new Style("mcc:gf_17", S.MINING, 1.8, S.REACH, 0.08), // 樵夫斧法
        new Style("mcc:gf_18", S.MINING, 2, S.PIERCE, 1), // 开山斧法
        // 拳掌与横练
        new Style("mcc:gf_19", S.POISE, 1, S.TOUGH, 0.5), // 锻体诀
        new Style("mcc:gf_20", S.IMPACT, 0.04, S.TEMPO, 1), // 八极劲
        new Style("mcc:gf_21", S.TEMPO, 0.9, S.IMPACT, 0.12), // 八极拳经
        new Style("mcc:gf_22", S.IMPACT, 0.06, S.PIERCE, 1), // 八极崩山经
        new Style("mcc:gf_23", S.POISE, 1.2, S.CRIT, 2.5), // 龙象功
        new Style("mcc:gf_24", S.IMPACT, 0.05, S.SWEEP, 4), // 龙象经
        new Style("mcc:gf_25", S.SWEEP, 2, S.IMPACT, 0.15), // 大荒龙象经
        new Style("mcc:gf_26", S.POISE, 1.5, S.ARMOR, 1), // 不动山经
        new Style("mcc:gf_27", S.TEMPO, 0.7, S.POISE, 3), // 以柔克刚
        new Style("mcc:gf_28", S.TOUGH, 0.25, S.ARMOR, 1), // 金刚不坏功
        new Style("mcc:gf_29", S.TOUGH, 0.35, S.POISE, 4), // 不灭金刚经
        new Style("mcc:gf_30", S.TEMPO, 0.9, S.HEAL, 2), // 逆血功
        new Style("mcc:gf_31", S.HEAL, 1.2, S.TEMPO, 1.5), // 逆血真经
        new Style("mcc:gf_32", S.HEAL, 1.5, S.CRIT, 3), // 九转逆血经
        new Style("mcc:gf_33", S.POISE, 1.4, S.BLAST, 5), // 站桩功
        new Style("mcc:gf_34", S.TOUGH, 0.2, S.HEAL, 2), // 铁布衫
        new Style("mcc:gf_35", S.CRIT, 1, S.IMPACT, 0.1), // 抡锤篇
        new Style("mcc:gf_36", S.CRIT, 1.2, S.PIERCE, 1), // 百锻锤法
        // 心法与百艺
        new Style("mcc:gf_37", S.HEAL, 0.8, S.POISE, 2), // 基础吐纳法
        new Style("mcc:gf_38", S.TEMPO, 0.7, S.REACH, 0.1), // 藏剑经
        new Style("mcc:gf_39", S.REACH, 0.04, S.MOVE, 1.5), // 大藏剑经
        new Style("mcc:gf_40", S.TEMPO, 1, S.REACH, 0.12), // 万剑藏锋经
        new Style("mcc:gf_41", S.ARROW, 0.7, S.MOVE, 1), // 引弓篇
        new Style("mcc:gf_42", S.SNEAK, 2, S.ARROW, 2), // 鹰眼诀
        new Style("mcc:gf_43", S.ARROW, 0.9, S.PIERCE, 1), // 穿杨箭诀
        new Style("mcc:gf_44", S.ARROW, 1.1, S.SNEAK, 4), // 贯日箭经
        new Style("mcc:gf_45", S.ARROW, 1.3, S.MOVE, 1.5), // 射日真经
        new Style("mcc:gf_46", S.BLOCK, 0.08, S.MINING, 2), // 采药记
        new Style("mcc:gf_47", S.HEAL, 1, S.BURN, -4), // 百草经
        new Style("mcc:gf_48", S.BURN, -2, S.HEAL, 2), // 万毒不侵
        new Style("mcc:gf_49", S.HEAL, 1.4, S.BLOCK, 0.2), // 神农百草经
        new Style("mcc:gf_50", S.MOVE, 0.6, S.HEAL, 2), // 驯兽篇
        new Style("mcc:gf_51", S.REACH, 0.03, S.MOVE, 2), // 驭兽经
        new Style("mcc:gf_52", S.POISE, 1.1, S.MOVE, 2), // 统御术
        new Style("mcc:gf_53", S.MINING, 1.6, S.BLOCK, 0.15), // 巧手篇
        new Style("mcc:gf_54", S.PROJECTILE, 0.6, S.MINING, 2), // 机括术
        new Style("mcc:gf_55", S.MINING, 2, S.PROJECTILE, 1.5), // 百机诀
        new Style("mcc:gf_56", S.BLOCK, 0.1, S.PROJECTILE, 2), // 百机经
        new Style("mcc:gf_57", S.PROJECTILE, 0.9, S.BLOCK, 0.25), // 神机百炼
        // 元素与术法
        new Style("mcc:gf_58", S.REGEN, 0.8, S.MANA, 4), // 养气诀
        new Style("mcc:gf_59", S.CAST, 0.8, S.REGEN, 1.5), // 百转心经
        new Style("mcc:gf_60", S.CAST, 1, S.CDR, 1), // 百转行气诀
        new Style("mcc:gf_61", S.CDR, 0.5, S.CAST, 2), // 千转心经
        new Style("mcc:gf_62", S.SPELL, 0.8, S.REGEN, 2), // 万法归元经
        new Style("mcc:gf_63", S.MANA, 3, S.SPELL, 1.5), // 沧海经
        new Style("mcc:gf_64", S.MANA, 5, S.REGEN, 2.5), // 无量沧海经
        new Style("mcc:gf_65", S.RESIST, 1, S.MANA, 8), // 北冥真经
        new Style("mcc:gf_66", S.CAST, 0.9, S.POISE, 3), // 星阵经
        new Style("mcc:gf_67", S.FIRE, 1, S.BURN, -4), // 焚心诀
        new Style("mcc:gf_68", S.FIRE, 1.1, S.CAST, 1.5), // 聚烬诀
        new Style("mcc:gf_69", S.FIRE, 1.3, S.CDR, 1), // 焚心真经
        new Style("mcc:gf_70", S.FIRE, 1.5, S.MANA, 8), // 大日焚天经
        new Style("mcc:gf_71", S.ICE, 1, S.POISE, 2), // 寒心诀
        new Style("mcc:gf_72", S.ICE, 1.1, S.CAST, 1.5), // 凝霜诀
        new Style("mcc:gf_73", S.ICE, 1.3, S.RESIST, 2), // 寒心真经
        new Style("mcc:gf_74", S.ICE, 1.5, S.CDR, 1), // 广寒冰魄经
        new Style("mcc:gf_75", S.STORM, 1, S.MOVE, 1.5), // 奔雷诀
        new Style("mcc:gf_76", S.STORM, 1.2, S.REGEN, 2), // 奔雷正法
        new Style("mcc:gf_77", S.STORM, 1.5, S.CAST, 2), // 九霄奔雷经
        new Style("mcc:gf_78", S.CAST, 1.1, S.SPELL, 1.5), // 连环诀
        // 御物与生灵
        new Style("mcc:gf_79", S.BLOCK, 0.08, S.REACH, 0.1), // 驭物篇
        new Style("mcc:gf_80", S.MOVE, 0.8, S.ENDER, 2), // 移形诀
        new Style("mcc:gf_81", S.ENDER, 1, S.FALL, -4), // 留影经
        new Style("mcc:gf_82", S.ENDER, 1.2, S.CDR, 1), // 移形换影经
        new Style("mcc:gf_83", S.ENDER, 1.4, S.PROJECTILE, 1.5), // 咫尺天涯
        new Style("mcc:gf_84", S.REACH, 0.04, S.SUMMON, 3), // 御剑真解
        new Style("mcc:gf_85", S.SUMMON, 1.3, S.FALL, -5), // 太虚御剑真经
        new Style("mcc:gf_86", S.SUMMON, 1, S.MANA, 5), // 唤灵诀
        new Style("mcc:gf_87", S.SUMMON, 1.2, S.REGEN, 2), // 养灵诀
        new Style("mcc:gf_88", S.MOVE, 0.8, S.HEAL, 2.5), // 御灵同心诀
        new Style("mcc:gf_89", S.TEMPO, 0.8, S.MOVE, 1.8), // 天灵同契经
        new Style("mcc:gf_90", S.SUMMON, 1.1, S.RESIST, 2), // 万灵谱
        new Style("mcc:gf_91", S.BLOOD, 1, S.SUMMON, 3), // 祭魂经
        new Style("mcc:gf_92", S.SUMMON, 1.4, S.HEAL, 3), // 万灵真经
        new Style("mcc:gf_93", S.HOLY, 1.1, S.SUMMON, 4), // 众生经
        new Style("mcc:gf_94", S.HOLY, 1.2, S.REGEN, 2), // 济世经
        new Style("mcc:gf_95", S.HEAL, 1.1, S.REACH, 0.08), // 青囊经
        new Style("mcc:gf_96", S.HEAL, 1.3, S.RESIST, 1.5), // 回春医经
        new Style("mcc:gf_97", S.HEAL, 1.6, S.ARMOR, 1), // 太素医经
        new Style("mcc:gf_98", S.BLOOD, 1.2, S.MANA, 6), // 血河经
        new Style("mcc:gf_99", S.BLOOD, 1.5, S.HEAL, 3), // 幽冥血河经
    };

    public static String totals(int n,int level) {
        return STYLES[n].text(Math.clamp(level,1,5));
    }

    /** Current and next totals, independent of the client world and server registries. */
    public static String describe(int n, int level) {
        if (n < 0 || n >= STYLES.length) return "";
        int stage = Math.clamp(level, 0, 5);
        Style style = STYLES[n];
        return "直装生效  " + style.text(stage)
                + (stage == 5 ? "（已满）" : "\n下境  " + style.text(stage + 1));
    }

    // Lazy registry resolution on the first server refresh. An absent optional attribute
    // must not prevent the player or the other techniques from loading.
    private record Binding(Style style, boolean secondary, Holder<Attribute> attribute,
                           ResourceLocation source, Operation operation, double divisor) {
        void apply(ServerPlayer p, int level) {
            var instance = p.getAttribute(attribute);
            if (instance == null) return;
            var prior = instance.getModifier(source);
            double value = level == 0 ? 0 : style.amount(level, secondary) / divisor;
            if (value == 0) {
                if (prior != null) instance.removeModifier(source);
            } else if (prior == null || prior.operation() != operation || prior.amount() != value) {
                if (prior != null) instance.removeModifier(source);
                instance.addTransientModifier(new AttributeModifier(source, value, operation));
            }
        }
    }

    private static final class Server {
        static final List<Binding> ALL = bindings();

        private static List<Binding> bindings() {
            var list = new ArrayList<Binding>(STYLES.length * 2);
            for (Style style : STYLES) {
                var source = ResourceLocation.fromNamespaceAndPath("mcc", "mastery/" + Practice.key(style.id));
                bind(list, style, false, source);
                bind(list, style, true, source);
            }
            return List.copyOf(list);
        }

        private static void bind(List<Binding> list, Style style, boolean secondary, ResourceLocation source) {
            S stat = secondary ? style.side : style.main;
            var op = stat.scaleBase ? Operation.ADD_MULTIPLIED_BASE : Operation.ADD_VALUE;
            BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.parse(stat.attribute)).ifPresent(
                    holder -> list.add(new Binding(style, secondary, holder, source, op, stat.unit.equals("%") ? 100 : 1)));
        }
    }

    private static Style selected(ServerPlayer p, String slot) {
        String id = Mcc.data(p).getString(slot);
        if (id.length() != 9 || !Practice.BOOKS.containsKey(id) || !Practice.permitted(p, id)) return null;
        int n = (id.charAt(7) - '0') * 10 + id.charAt(8) - '0';
        if (n < 0 || n >= STYLES.length || !STYLES[n].id.equals(id)) return null;
        return Practice.level(p, n) > 0 ? STYLES[n] : null;
    }

    private static int stage(ServerPlayer p, Style style) {
        return style == null ? 0 : Math.clamp(Mcc.data(p).getInt(Practice.key(style.id)), 0, 5);
    }

    private static boolean knownOrigin(String id) {
        for (var origin : CharacterRules.Origin.values()) if (origin.id.equals(id)) return true;
        return false;
    }

    /** Caller owns timing. Sweep our own known sources, including after clone or an empty loadout. */
    public static void refresh(ServerPlayer p) {
        String origin = Mcc.origin(p);
        boolean ready = Mcc.ready(p) && p.isAlive() && !p.isSpectator() && knownOrigin(origin);
        Style first = ready ? selected(p, "book1") : null;
        Style second = ready && Practice.YY.equals(origin) ? selected(p, "book2") : null;
        if (first != null && second != null && Practice.root(first.id).equals(Practice.root(second.id))) {
            second = null;
        }
        int firstLevel = stage(p, first), secondLevel = stage(p, second);
        for (Binding rule : Server.ALL) {
            rule.apply(p, rule.style == first ? firstLevel : rule.style == second ? secondLevel : 0);
        }
    }
}
