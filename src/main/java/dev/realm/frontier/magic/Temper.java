package dev.realm.frontier.magic;

import dev.realm.frontier.Panel;
import java.util.ArrayList;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/** An item carries a copy of the field, never a reference to a player's spellbook. */
final class Temper {
    private Temper() {}
    static final String KEY = "realmfrontier_temper_v1";
    private static final Set<String> MELEE = Set.of("sword", "cleaver", "dagger", "hand_axe", "broad_axe",
        "kama", "scythe", "mattock", "sledge_hammer", "vein_hammer", "rapier", "battle_axe", "frying_pan");

    static boolean weaponId(String namespace, String path) {
        return switch (namespace) {
            case "tconstruct" -> MELEE.contains(path);
            case "realmindustry" -> "forged_knife".equals(path);
            default -> false;
        };
    }
    private static boolean weapon(ItemStack held) {
        if (held.isEmpty() || held.getCount() != 1) return false;
        if (held.is(ItemTags.SWORDS) || held.is(ItemTags.AXES) || held.is(Items.MACE) || held.is(Items.TRIDENT)) return true;
        var id = BuiltInRegistries.ITEM.getKey(held.getItem());
        return weaponId(id.getNamespace(),id.getPath());
    }

    static void write(CompoundTag root, Weave w, String name, boolean hadLore) {
        var art = new CompoundTag();
        art.putString("pattern", w.encode());
        art.putString("name", Practice.cleanName(name));
        art.putBoolean("hadLore", hadLore);
        root.put(KEY, art);
    }
    static Weave read(CompoundTag root) {
        return Weave.decode(root.getCompound(KEY).getString("pattern")).orElse(Weave.EMPTY);
    }
    private static CompoundTag data(ItemStack s) {
        return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
    }
    static Weave imprint(ItemStack s) {
        if (!weapon(s) || !s.has(DataComponents.CUSTOM_DATA)) return Weave.EMPTY;
        return read(data(s));
    }
    private static Component label(String name) {
        return Component.literal("器印 · " + Practice.cleanName(name) + " · 近战施力");
    }
    private static ItemStack shard(ServerPlayer p) {
        var plain = new ItemStack(Items.AMETHYST_SHARD);
        for (var stack : p.getInventory().items)
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack,plain)) return stack;
        return ItemStack.EMPTY;
    }
    private static void change(ServerPlayer p, InteractionHand hand, ItemStack shown, Weave expected, String name) {
        ItemStack held = p.getItemInHand(hand);
        if (!weapon(held) || !ItemStack.isSameItemSameComponents(held,shown)) {
            Magic.tell(p, "手中兵器变了，请重新确认。");
            return;
        }
        var root = data(held);
        var lore = held.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
        if (expected == null) {
            if (!root.contains(KEY)) return;
            var art = root.getCompound(KEY);
            var lines = new ArrayList<>(lore.lines());
            int index = lines.lastIndexOf(label(art.getString("name")));
            if (index >= 0) {
                lines.remove(index);
                if (lines.isEmpty() && !art.getBoolean("hadLore")) held.remove(DataComponents.LORE);
                else held.set(DataComponents.LORE, new ItemLore(lines));
            }
            CustomData.update(DataComponents.CUSTOM_DATA, held, tag -> tag.remove(KEY));
            Magic.tell(p, "已洗去器印。");
        } else {
            Practice path = Practice.of(p);
            if (root.contains(KEY) || path.selected() <= 0 || !path.knows(expected)
                    || !path.active().equals(expected) || !path.title(path.selected()).equals(name)) {
                Magic.tell(p, "术谱已变，请重新选术。");
                return;
            }
            if (lore.lines().size() >= 256) {
                Magic.tell(p, "兵器铭文已满。");
                return;
            }
            ItemStack reagent = shard(p);
            if (reagent.isEmpty()) {
                Magic.tell(p, "背包里需要一片普通紫水晶碎片。");
                return;
            }
            boolean hadLore = held.has(DataComponents.LORE);
            CustomData.update(DataComponents.CUSTOM_DATA, held, tag -> write(tag, expected, name, hadLore));
            held.set(DataComponents.LORE, lore.withLineAdded(label(name)));
            reagent.shrink(1);
            Magic.tell(p, "炼成「" + name + "」。主手持此兵器命中敌怪即可施力。");
        }
        p.getInventory().setChanged();
        p.inventoryMenu.broadcastChanges();
    }

    static void open(ServerPlayer p) {
        Panel.open(p, "炼器 · 刻术", (player,ui) -> {
            Practice path = Practice.of(player);
            Weave selected = path.selected() > 0 ? path.active() : Weave.EMPTY;
            String name = path.title(path.selected());
            ui.add(Items.BOOKSHELF,selected.load() == 0 ? "先选择已悟之术" : "待刻 · " + name,
                "选择术谱，任一手拿剑、斧、重锤、三叉戟或匠魂近战兵器。刻术消耗背包里一片普通紫水晶碎片。\n"
                + "使用时主手持器。合适的器印优先于双臂，横扫一次只触发一次。换人后看持有者的性与气海。",MagicMenu::library);
            for (var hand : InteractionHand.values()) {
                ItemStack held = player.getItemInHand(hand);
                String side = hand == InteractionHand.MAIN_HAND ? "主手" : "副手";
                if (!weapon(held)) {
                    ui.info(Items.IRON_SWORD,side + " · 缺少兵器","先把兵器拿在这只手上，再来炼器。");
                    continue;
                }
                var shown = held.copy();
                var root = data(held);
                String title = side + " · " + held.getHoverName().getString();
                if (root.contains(KEY)) {
                    Weave w = read(root);
                    String inscription = Practice.cleanName(root.getCompound(KEY).getString("name"));
                    ui.add(held.getItem(), "洗去器印 · " + title, "当前刻有「" + inscription + "」。"
                        + (path.viable(w) ? "命中消耗 " + Arts.cost(Practice.Art.STRIKE,w) + " 气。" : "当前无法驾驭。")
                        + "\n点此移除。保留其他属性，不返还碎片。",who -> change(who, hand, shown, null, ""));
                } else if (selected.load() > 0) {
                    ui.add(held.getItem(), "刻术 · " + title, "消耗一片紫水晶碎片，刻入「" + name + "」。\n"
                        + "近战施力消耗 " + Arts.cost(Practice.Art.STRIKE,selected) + " 气。"
                        + (shard(player).isEmpty() ? "\n缺少普通紫水晶碎片。" : ""), who -> change(who,hand,shown,selected,name));
                } else ui.info(held.getItem(), title, "先在术库选择已悟术式。");
            }
            ui.add(Items.FEATHER,"返回行功","查看主动与被动术式。",Magic::openArts);
        });
    }
}
