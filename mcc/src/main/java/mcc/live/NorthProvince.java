package mcc.live;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.materials.definition.MaterialId;
import slimeknights.tconstruct.library.materials.definition.MaterialVariant;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.MaterialNBT;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;
import slimeknights.tconstruct.library.tools.part.IToolPart;

import static mcc.live.Province.stack;

/** Ground crews take actual stock. The foundry consumes cooled casts, never credits a fluid transaction. */
public final class NorthProvince implements Province {
    private static final String PIT = "miner";
    private static final String FURNACE = "smeltery|blacksmith";
    private static final String PICK = "tconstruct:pickaxe";
    private static final String HEAD = "tconstruct:pick_head";
    private static final String BINDING = "tconstruct:tool_binding";
    private static final String ROSE = "tconstruct:rose_gold_ingot";
    private static final String BLADE = "tconstruct:small_blade";
    private static final String HANDLE = "tconstruct:tool_handle";
    private static final String SWORD = "tconstruct:sword";
    private static final int BUFF_TICKS = 45;

    @Override
    public Charter charter() {
        return new Charter("北境·炉山诸厅", "焚山巨獠 · 分矿回炉，择材铸兵", "minecraft:anvil",
            List.of(
                new Tech("獠牙开井", "配发矿具，粗铁按垛冶炼", stack(Items.COBBLESTONE, 32)),
                new Tech("双坡分料", "压矿备粮，居民疾行", stack(Items.IRON_INGOT, 6)),
                new Tech("深井重镐", "合装匠魂矿镐，炉潮护居民", stack("create:iron_sheet", 8)),
                new Tech("旧器分检", "废铁旧金折粒，近炉抗火", stack(Items.COPPER_INGOT, 8)),
                new Tech("狱心复铸", "选刃铸名，炉潮护持兵者", stack(ROSE, 2))),
            List.of(
                new Site("地狱之喉", "矿班配货，原矿与旧器分线", "minecraft:iron_pickaxe"),
                new Site("狱心熔炉", "先在匠魂浇铸，交冷却成件装配", "minecraft:blast_furnace"),
                new Site("焚世巨神", "焚山巨獠背负熔火殿，山脊观礼", "minecraft:nether_star")),
            List.of(
                new Order(0, 0, "凿井行装", "备一把镐、四支火把", PIT, 12,
                    List.of(stack(Items.COBBLESTONE, 3), stack(Items.STICK, 3), stack(Items.COAL, 1)),
                    List.of(stack(Items.STONE_PICKAXE, 1), stack(Items.TORCH, 4))),
                new Order(0, 1, "双坡配载", "上行粗铁块，下行铁镐和面包", PIT, 24,
                    List.of(stack(Items.RAW_IRON, 9), stack(Items.IRON_INGOT, 3),
                            stack(Items.STICK, 2), stack(Items.WHEAT, 3)),
                    List.of(stack(Items.RAW_IRON_BLOCK, 1), stack(Items.IRON_PICKAXE, 1), stack(Items.BREAD, 1))),
                recovery("折刃分金", "普通旧铁剑或金剑，半耐久返对应金属6粒", Items.IRON_SWORD),
                new Order(0, 0, "开垛炼铁", "一垛粗铁，九锭出炉", "smeltery", 54,
                    List.of(stack(Items.RAW_IRON_BLOCK, 1), stack(Items.COAL, 2)),
                    List.of(stack(Items.IRON_INGOT, 9))),
                recovery("旧铁回炉", "普通旧铁镐、铁斧、铁甲，余料七五折", Items.IRON_PICKAXE),
                new Order(1, 0, "矿班交镐", "铁镐头补九铁粒，装成原版铁镐", FURNACE, 24,
                    List.of(preview(HEAD, "iron", 1), stack(Items.IRON_NUGGET, 9),
                            stack(Items.STICK, 2), stack(Items.COAL, 1)), List.of(stack(Items.IRON_PICKAXE, 1))),
                new Order(1, 2, "重镐·凿山", "铁镐头、玫瑰金柄、铁绑定结", "blacksmith", 40,
                    List.of(preview(HEAD, "iron", 1), preview(HANDLE, "rose_gold", 1),
                            preview(BINDING, "iron", 1), stack(Items.NAME_TAG, 1)), List.of(stack(PICK, 1))),
                new Order(1, 4, "名兵·熔雪", "铁小型剑刃、玫瑰金双柄", "blacksmith", 50,
                    List.of(preview(BLADE, "iron", 1), preview(HANDLE, "rose_gold", 2),
                            stack(Items.NAME_TAG, 1)), List.of(stack(SWORD, 1))),
                new Order(1, 4, "名兵·焚山", "玛玉灵小型剑刃、玫瑰金双柄与烈焰棒", "blacksmith", 60,
                    List.of(preview(BLADE, "manyullyn", 1), preview(HANDLE, "rose_gold", 2),
                            stack(Items.NAME_TAG, 1), stack(Items.BLAZE_ROD, 1)), List.of(stack(SWORD, 1)))),
            "近炉急迫Ⅰ，双坡使居民疾行，分检后抗火。",
            "焚山炉潮", "急迫Ⅱ、抗火。重镐使居民、复铸使主手持匠魂兵者获抗性Ⅰ。",
            List.of(stack(ROSE, 2), stack(Items.BLAZE_POWDER, 4)), 90, 600);
    }

    private static Order recovery(String title, String detail, Item sample) {
        ItemStack old = stack(sample, 1);
        old.setDamageValue(old.getMaxDamage() / 2);
        int count = yieldNuggets(metalCost(sample), old.getDamageValue(), old.getMaxDamage());
        return new Order(0, 3, title, detail, "smeltery", 20, List.of(old, stack(Items.COAL, 1)),
                List.of(stack(Items.IRON_NUGGET, count)));
    }

    // Vanilla recipe costs only. Do not extend to tags: modded equipment can carry inventories or traits.
    private static int metalCost(Item item) {
        if (item == Items.IRON_SWORD || item == Items.GOLDEN_SWORD) return 2;
        if (item == Items.IRON_PICKAXE || item == Items.IRON_AXE) return 3;
        if (item == Items.IRON_BOOTS) return 4;
        if (item == Items.IRON_HELMET) return 5;
        if (item == Items.IRON_LEGGINGS) return 7;
        if (item == Items.IRON_CHESTPLATE) return 8;
        return 0;
    }

    // Lose a quarter before rounding down. A worn-out but intact tool retains the vanilla one-nugget floor.
    static int yieldNuggets(int ingots, int damage, int max) {
        if (ingots < 2 || ingots > 8 || damage <= 0 || damage >= max) return 0;
        return Math.max(1, (int) (27L * ingots * (max - damage) / (4L * max)));
    }

    private static Order recover(Order order, List<ItemStack> slots) {
        boolean swords = order.inputs().getFirst().is(Items.IRON_SWORD);
        for (ItemStack old : slots) {
            if (old.isEmpty() || old.getCount() != 1) continue;
            int ingots = metalCost(old.getItem());
            if (ingots == 0 || swords != (ingots == 2)) continue;
            ItemStack plain = stack(old.getItem(), 1);
            int damage = old.getOrDefault(DataComponents.DAMAGE, 0);
            int amount = yieldNuggets(ingots, damage, plain.getMaxDamage());
            if (amount == 0) continue;
            plain.setDamageValue(damage);
            if (!ItemStack.isSameItemSameComponents(old, plain)) continue;
            Item metal = old.is(Items.GOLDEN_SWORD) ? Items.GOLD_NUGGET : Items.IRON_NUGGET;
            return exact(order, List.of(plain, stack(Items.COAL, 1)), stack(metal, amount));
        }
        return null;
    }

    // The catalogue may be opened before material sync. A plain icon is never a valid delivered part.
    private static ItemStack preview(String id, String metal, int count) {
        ItemStack cast = part(id, metal, count);
        return cast.isEmpty() ? stack(id, count) : cast;
    }

    private static ItemStack part(String id, String metal, int count) {
        if (!MaterialRegistry.isFullyLoaded() || !(stack(id, 1).getItem() instanceof IToolPart part)) {
            return ItemStack.EMPTY;
        }
        MaterialId material = new MaterialId("tconstruct", metal);
        if (!part.canUseMaterial(material)) return ItemStack.EMPTY;
        ItemStack result = part.withMaterial(material);
        if (result.isEmpty() || !material.equals(part.getMaterial(result)) || count > result.getMaxStackSize()) {
            return ItemStack.EMPTY;
        }
        return result.copyWithCount(count);
    }

    private static Order exact(Order order, List<ItemStack> inputs, ItemStack result) {
        if (result.isEmpty()) return null;
        return new Order(order.site(), order.tech(), order.title(), order.detail(), order.jobs(),
                order.seconds(), inputs, List.of(result));
    }

    private static boolean delivered(List<ItemStack> slots, ItemStack required) {
        if (required.isEmpty()) return false;
        int left = required.getCount();
        for (ItemStack s : slots) {
            if (!s.isEmpty() && s.getCount() <= required.getMaxStackSize()
                    && ItemStack.isSameItemSameComponents(s, required)) {
                left -= s.getCount();
                if (left <= 0) return true;
            }
        }
        return false;
    }

    private static Order assemble(Order order, List<ItemStack> slots) {
        // Only the server's recipe determines which metal is accepted. Never infer it from an offered stack.
        boolean blade = order.tech() == 4;
        boolean relic = blade && order.inputs().getLast().is(Items.BLAZE_ROD);
        ItemStack head = part(blade ? BLADE : HEAD, relic ? "manyullyn" : "iron", 1);
        if (!delivered(slots, head)) return null;
        var costs = new java.util.ArrayList<>(order.inputs());
        costs.set(0, head);
        if (order.tech() == 0) {
            // Two ingots in a cast head + nine nuggets = one vanilla three-ingot pick.
            return exact(order, List.copyOf(costs), stack(Items.IRON_PICKAXE, 1));
        }
        ItemStack handle = part(HANDLE, "rose_gold", blade ? 2 : 1);
        ItemStack last = blade ? handle : part(BINDING, "iron", 1);
        if (!delivered(slots, handle) || (!blade && !delivered(slots, last))) return null;
        costs.set(1, handle);
        if (!blade) costs.set(2, last);
        Item item = order.outputs().getFirst().getItem();
        if (!(item instanceof IModifiable toolItem)) return null;
        var definition = toolItem.getToolDefinition();
        if (!definition.isDataLoaded()) return null;
        var parts = ToolPartsHook.parts(definition);
        if (parts.size() != 3 || parts.get(0).asItem() != head.getItem()
                || parts.get(1).asItem() != handle.getItem() || parts.get(2).asItem() != last.getItem()) return null;
        var materials = MaterialNBT.of(MaterialVariant.of(parts.get(0).getMaterial(head)),
                MaterialVariant.of(parts.get(1).getMaterial(handle)), MaterialVariant.of(parts.get(2).getMaterial(last)));
        var tool = ToolStack.createTool(item, definition, materials);
        if (tool.tryValidate() != null || tool.isBroken()) return null;
        ItemStack finished = tool.createStack();
        if (!ToolStack.isInitialized(finished)) return null;
        finished.set(DataComponents.CUSTOM_NAME, Component.literal(blade ? (relic ? "焚山" : "熔雪") : "凿山"));
        return exact(order, List.copyOf(costs), finished);
    }

    @Override
    public Order match(Order order, List<ItemStack> slots, int activeBits, boolean imperial) {
        if ((activeBits & (1 << order.tech())) == 0) return null;
        if (order.site() == 0) return order.tech() == 3 ? recover(order, slots) : order;
        if (order.site() != 1 || (order.tech() != 0 && order.tech() != 2 && order.tech() != 4)) return null;
        return assemble(order, slots);
    }

    @Override
    public void pulse(Frame frame) {
        if (!frame.has(0)) return;
        for (LivingEntity worker : frame.citizens()) temper(frame, worker, true);
        for (var player : frame.players()) temper(frame, player, false);
        if (frame.active() && frame.elapsed() == 0) {
            var pos = frame.center();
            frame.level().playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.4f, 0.7f);
            frame.level().sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 1.2,
                    pos.getZ() + 0.5, 22, 0.6, 0.25, 0.6, 0.05);
        }
    }

    private static void temper(Frame frame, LivingEntity who, boolean citizen) {
        if (!who.isAlive() || who.isSpectator()) return;
        frame.grant(who, MobEffects.DIG_SPEED, BUFF_TICKS, frame.active() ? 1 : 0);
        if (citizen && frame.has(1)) frame.grant(who, MobEffects.MOVEMENT_SPEED, BUFF_TICKS, 0);
        if (frame.has(3) || frame.active()) frame.grant(who, MobEffects.FIRE_RESISTANCE, BUFF_TICKS, 0);
        if (!frame.active()) return;
        ItemStack held = who.getMainHandItem();
        boolean reinforced = citizen ? frame.has(2)
                : frame.has(4) && held.is(TinkerTags.Items.MELEE_WEAPON)
                        && held.getItem() instanceof IModifiable && ToolStack.isInitialized(held)
                        && !ToolStack.copyFrom(held).isBroken();
        if (reinforced) frame.grant(who, MobEffects.DAMAGE_RESISTANCE, BUFF_TICKS, 0);
    }
}
