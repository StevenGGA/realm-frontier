package mcc.live;

import java.util.Locale;
import java.util.StringJoiner;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;
import top.theillusivec4.curios.api.CuriosApi;

/** Extra effects at release only. ArtBuild supplies the weapon and school attributes. */
final class ArtGear {
    private ArtGear() {}

    static void apply(ServerPlayer p, int n, boolean magic, ArtBuild b) {
        ItemStack hand = p.getMainHandItem();
        if (n == 12) {
            if (Arts.item(hand).equals("irons_spellbooks:graybeard_staff")) b.support("长者手杖", .08);
        } else if (!hand.isEmpty()) {
            mainHand(p, hand, n, magic, new HandEffects(b, null));
        }
        if (!magic && p.getOffhandItem().is(Items.SHIELD) && (n == 1 || n == 2 || n == 5))
            b.effect("副手盾牌", "guard", 1);
        if (magic && (n == 6 || n == 9)) {
            // Only functional Curios slots, never inventory or a second copy of the same bonus.
            CuriosApi.getCuriosInventory(p).ifPresent(slots -> {
                if (slots.isEquipped(s -> Arts.item(s).equals("irons_spellbooks:greater_conjurers_talisman")))
                    b.effect("高级召唤师护符", "echo", 2);
                else if (slots.isEquipped(s -> Arts.item(s).equals("irons_spellbooks:conjurers_talisman")))
                    b.effect("召唤师护符", "echo", 1);
            });
        }
    }

    // Both consumers follow the same enchantment and modifier branches. In particular,
    // never count converted Tinkers enchantments as a second source.
    private static void mainHand(ServerPlayer p, ItemStack hand, int n, boolean magic, HandEffects effects) {
        if (hand.getItem() instanceof IModifiable) tinkers(hand, magic, effects);
        else {
            weapon(Arts.item(hand), n, magic, effects);
            enchantments(p, hand, magic, effects);
        }
    }

    private record HandEffects(ArtBuild build, StringJoiner notes) {
        void cool(String name, double amount) {
            if (build != null) build.cool(name, amount);
            else if (!"金剑".equals(name)) notes.add(name + String.format(Locale.ROOT, "冷却 −%.1f%%", 100*amount));
        }
        void buff(String name, String key, int level) { effect(name,key,level); }
        void effect(String name, String key, int level) {
            if (build != null) { build.effect(name,key,level); return; }
            String text = switch (key) {
                case "crit" -> "会心 " + level + "（" + ("追踪弓".equals(name) ? "" : "完美拔刀倍率 +0." + level + "，其他")
                        + "每级 10% 概率增伤 50%）";
                case "break" -> "命中后破甲 " + level + " 点，持续 3 秒";
                case "guard" -> "首次有效命中获得抗性 I " + (1+level) + " 秒";
                case "speed" -> "起手速度 I " + (3+2*level) + " 秒";
                case "haste" -> "起手急迫 I " + (3+2*level) + " 秒";
                case "fire" -> "术法点燃 " + (1+level) + " 秒";
                case "frost" -> "术法寒霜 +" + level + " 层";
                case "leech" -> "术法汲取 " + (4*level) + "%";
                case "shock" -> "术法雷链 " + (5+level) + " 格";
                default -> key + " " + level;
            };
            notes.add(name + "·" + text);
        }
    }

    static String detail(ServerPlayer p, ItemStack hand) {
        if (hand.isEmpty()) return "";
        String id = Arts.item(hand);
        StringJoiner notes = new StringJoiner("，");
        if (hand.getItem() instanceof IModifiable) {
            if (!ToolStack.isInitialized(hand)) return "匠魂装备待初始化";
            var tool = ToolStack.copyFrom(hand);
            if (tool.isBroken()) return "匠魂装备已损坏，专属奥义词条停用";
            notes.add("匠魂 " + tool.getMaterials().getList().size() + " 部件");
        }
        boolean magicAllowed = !Mcc.origin(p).equals("mcc:origin_01");
        if (id.equals("twilightforest:glass_sword") && !Mcc.origin(p).equals("mcc:origin_10"))
            notes.add("天地一线、法天象地、刹那千击释放后碎剑");
        if (magicAllowed && id.equals("irons_spellbooks:graybeard_staff")) notes.add("万家灯火治疗与护盾 +8%");
        // No charge, roll or buff in preview. The caller labels conditional magic effects.
        int context = switch (id) {
            case "irons_spellbooks:autoloader_crossbow", "twilightforest:seeker_bow" -> 4;
            case "create:potato_cannon", "irons_spellbooks:artificer_cane" -> 5;
            default -> 0;
        };
        if (context != 0) notes.add(context == 4 ? "落日贯城" : "神机降世");
        mainHand(p, hand, context, magicAllowed, new HandEffects(null, notes));
        return notes.length() == 0 ? "" : "奥义适配 · " + notes;
    }

    private static void weapon(String id, int n, boolean magic, HandEffects b) {
        switch (id) {
            case "minecraft:golden_sword" -> b.cool("金剑", .04);
            case "minecraft:diamond_sword" -> b.effect("钻石剑", "crit", 1);
            case "minecraft:netherite_sword" -> b.effect("下界合金剑", "break", 1);
            case "minecraft:mace" -> b.effect("重锤", "break", 1);
            case "twilightforest:knightmetal_sword" -> b.effect("骑士剑", "break", 2);
            case "cataclysm:void_forge" -> b.effect("虚空锻锤", "break", 2);
            case "cataclysm:gauntlet_of_guard" -> b.effect("守卫者护手", "guard", 2);
            case "irons_spellbooks:amethyst_rapier" -> b.buff("紫晶刺剑", "haste", 1);
            case "irons_spellbooks:autoloader_crossbow" -> { if (n == 4) b.cool("自动装填弩", .06); }
            case "twilightforest:seeker_bow" -> { if (n == 4) b.effect("追踪弓", "crit", 2); }
            case "create:potato_cannon" -> { if (n == 5) b.effect("土豆加农炮", "break", 2); }
            case "irons_spellbooks:artificer_cane" -> { if (n == 5) b.cool("匠师之杖", .07); }
        }
        if (!magic) return;
        switch (id) {
            case "irons_spellbooks:boreal_blade" -> b.effect("北冰之刃", "frost", 2);
            case "irons_spellbooks:ice_staff" -> b.effect("冰霜魔杖", "frost", 2);
            case "twilightforest:ice_sword" -> b.effect("寒冰剑", "frost", 1);
            case "twilightforest:ice_bow" -> b.effect("寒冰弓", "frost", 2);
            case "irons_spellbooks:twilight_gale" -> b.effect("暮光飓风", "shock", 2);
            case "irons_spellbooks:lightning_rod" -> b.effect("雷霆之杖", "shock", 2);
            case "irons_spellbooks:pyrium_staff" -> b.effect("炽金魔杖", "fire", 2);
            case "twilightforest:fiery_sword" -> b.effect("炽铁剑", "fire", 2);
            case "cataclysm:the_incinerator" -> b.effect("炎葬", "fire", 3);
            case "irons_spellbooks:blood_staff" -> b.effect("猩红神杖", "leech", 1);
            case "twilightforest:lifedrain_scepter" -> b.effect("吸血权杖", "leech", 1);
        }
    }

    private static void enchantments(ServerPlayer p, ItemStack hand, boolean magic, HandEffects b) {
        var registry = p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for (var entry : hand.getAllEnchantments(registry).entrySet()) {
            var id = entry.getKey();
            int level = Math.min(3, entry.getIntValue());
            if (level <= 0) continue;
            if (id.is(Enchantments.BREACH)) b.effect("破甲附魔", "break", level);
            if (id.is(Enchantments.PIERCING)) b.effect("穿透附魔", "break", level);
            if (id.is(Enchantments.QUICK_CHARGE)) b.cool("快速装填", .015 * level);
            if (!magic) continue;
            if (id.is(Enchantments.FIRE_ASPECT)) b.effect("火焰附加", "fire", level);
            if (id.is(Enchantments.FLAME)) b.effect("火矢", "fire", level);
            if (id.is(Enchantments.CHANNELING)) b.effect("引雷", "shock", level);
        }
    }

    private static void tinkers(ItemStack hand, boolean magic, HandEffects b) {
        if (!ToolStack.isInitialized(hand)) return;
        var tool = ToolStack.copyFrom(hand);
        if (tool.isBroken()) return;
        // Includes traits of fitted parts (e.g. ice and necrotic bone) as well as applied upgrades.
        for (var mod : tool.getModifiers()) {
            int level = Math.min(3, mod.getLevel());
            if (level <= 0) continue;
            switch (mod.getId().toString()) {
                case "tconstruct:piercing" -> b.effect("匠魂·穿刺", "break", level);
                case "tconstruct:parrying" -> b.effect("匠魂·招架", "guard", level);
                case "tconstruct:quick_charge" -> b.cool("匠魂·快速装填", .015 * level);
                case "tconstruct:lightweight" -> b.buff("匠魂·轻便", "speed", 1);
                case "tconstruct:fiery" -> { if (magic) b.effect("匠魂·怒火", "fire", level); }
                case "tconstruct:freezing" -> { if (magic) b.effect("匠魂·冰冻", "frost", level); }
                case "tconstruct:channeling" -> { if (magic) b.effect("匠魂·引雷", "shock", level); }
                case "tconstruct:necrotic" -> { if (magic) b.effect("匠魂·生命窃取", "leech", level); }
            }
        }
    }
}
