package mcc.live;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import static mcc.live.Province.stack;

/** The two workshops supply real feed. Animals still use their own breeding goals and cooldowns. */
@EventBusSubscriber(modid = "mcc")
public final class ForestProvince implements Province {
    private static final String HERD = "shepherd|cowboy";
    private static final String SESSION = "mcc_forest_service";
    private static final String PAIR = "mcc_forest_pair";
    private static final String BOND = "mcc_forest_bond";
    private static final String NURSED = "mcc_forest_nursed";
    private static final int REFRESH = 35;

    @Override
    public Charter charter() {
        return new Charter("林海·翠庭", "养蜂育花 · 配对缔约", "minecraft:flowering_azalea",
            List.of(
                new Tech("花圃", "育花、分蜜制糖，空瓶回用", stack(Items.WHEAT_SEEDS, 4)),
                new Tech("蜜果", "以瓶装蜂蜜浸苹果", stack(Items.POPPY, 4)),
                new Tech("哺幼", "蜜果幼粮缩短幼年两分钟", stack("create:honeyed_apple", 2)),
                new Tech("凝蜜", "压蜜成块，供圣庭制绳", stack(Items.HONEYCOMB, 3)),
                new Tech("守契", "制拴绳，契兽在侧时彼此抗性Ⅰ", stack(Items.HONEY_BLOCK, 1))
            ),
            List.of(
                new Site("萤火花冠", "花匠育花，养蜂人供蜜后加工", "minecraft:beehive"),
                new Site("万兽圣庭", "草束配对，羽毛查契，礼中潜行缔约", "minecraft:lead"),
                new Site("世界树", "万枝神鹿与树梢之月 · 荣誉地标", "minecraft:oak_sapling")
            ),
            List.of(
                new Order(0, 0, "花圃育种", "留种花各一，消耗骨粉育花", "florist|beekeeper", 18,
                    List.of(stack(Items.POPPY, 1), stack(Items.DANDELION, 1), stack(Items.BONE_MEAL, 4)),
                    List.of(stack(Items.POPPY, 2), stack(Items.DANDELION, 2))),
                new Order(0, 1, "花冠浸果", "瓶装蜜浸果，空瓶退回", "beekeeper", 14,
                    List.of(stack(Items.HONEY_BOTTLE, 1), stack(Items.APPLE, 1)),
                    List.of(stack("create:honeyed_apple", 1), stack(Items.GLASS_BOTTLE, 1))),
                new Order(0, 3, "凝蜜脱瓶", "四瓶压为一块，回收四空瓶", "beekeeper", 18,
                    List.of(stack(Items.HONEY_BOTTLE, 4)),
                    List.of(stack(Items.HONEY_BLOCK, 1), stack(Items.GLASS_BOTTLE, 4))),
                new Order(1, 0, "合饲草束", "右击六格内同种成年牛、羊、鹿或大角羊", HERD, 16,
                    List.of(stack(Items.WHEAT, 2), stack(Items.APPLE, 1), stack(Items.PAPER, 1)),
                    List.of(feed(false))),
                new Order(1, 2, "蜜果幼粮", "右击幼兽加速成长，每只限一次", HERD, 20,
                    List.of(stack("create:honeyed_apple", 1), stack(Items.WHEAT, 2), stack(Items.PAPER, 1)),
                    List.of(feed(true))),
                new Order(1, 4, "蜜胶牵绳", "用蜂蜜块黏合绳结，引兽入栏", HERD, 20,
                    List.of(stack(Items.HONEY_BLOCK, 1), stack(Items.STRING, 4)),
                    List.of(stack(Items.LEAD, 2))),
                new Order(0, 0, "蜂房分糖", "取养蜂人交回的蜜瓶制糖", "beekeeper", 10,
                    List.of(stack(Items.HONEY_BOTTLE, 1)),
                    List.of(stack(Items.SUGAR, 3), stack(Items.GLASS_BOTTLE, 1)))
            ),
            "领民迅捷Ⅰ。契兽在身边12格内时，契主获得缓降。",
            "万兽缔约", "领民迅捷Ⅱ。领主潜行持合饲草束右击成年兽缔约，潜行持羽毛放归。",
            List.of(stack(Items.HONEYCOMB, 2), stack(Items.POPPY, 4), stack(Items.DANDELION, 4)),
            90, 600);
    }

    // Anvil text alone cannot produce a valid package. No normal animal food is intercepted.
    private static ItemStack feed(boolean young) {
        ItemStack pack = stack(Items.PAPER, 1);
        CompoundTag tag = new CompoundTag();
        tag.putString("mcc_forest_feed", young ? "young" : "pair");
        pack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        pack.set(DataComponents.ITEM_NAME, Component.literal(young ? "蜜果幼粮" : "合饲草束"));
        return pack;
    }

    @Override
    public void pulse(Frame f) {
        if (!f.has(0)) return;
        for (LivingEntity citizen : f.citizens()) grantService(f, citizen);
        if (f.players().isEmpty()) return;
        IColony colony = at(f.level(), f.center());
        if (colony == null) return;
        String land = Town.key(colony);
        for (ServerPlayer p : f.players()) {
            grantService(f, p);
            // Only a fresh server pulse can authorize a click between two workshop checks.
            CompoundTag service = new CompoundTag();
            service.putString("land", land);
            service.putLong("tick", f.level().getGameTime());
            service.putLong("center", f.center().asLong());
            service.putBoolean("active", f.active());
            p.getPersistentData().put(SESSION, service);
            if (p.getUUID().equals(colony.getPermissions().getOwner())) guard(f, p, land, colony);
        }
        if (f.active() && f.elapsed() % 3 == 0) {
            f.level().sendParticles(ParticleTypes.CHERRY_LEAVES, f.center().getX() + 0.5,
                f.center().getY() + 3, f.center().getZ() + 0.5, 18, 2.5, 0.8, 2.5, 0.01);
        }
    }

    private static void grantService(Frame f, LivingEntity e) {
        f.grant(e, MobEffects.MOVEMENT_SPEED, REFRESH, f.active() ? 1 : 0);
    }

    private static void guard(Frame f, ServerPlayer p, String land, IColony colony) {
        boolean near = false;
        for (Animal a : f.level().getEntitiesOfClass(Animal.class, p.getBoundingBox().inflate(12),
                a -> a.isAlive() && a.distanceToSqr(p) <= 144 && a.getPersistentData().contains(BOND))) {
            CompoundTag bond = a.getPersistentData().getCompound(BOND);
            if (!owned(bond, p) || !land.equals(bond.getString("land")) || at(f.level(), a.blockPosition()) != colony) continue;
            near = true;
            if (f.has(4)) f.grant(a, MobEffects.DAMAGE_RESISTANCE, REFRESH, 0);
        }
        if (near) {
            if (!p.isFallFlying()) f.grant(p, MobEffects.SLOW_FALLING, REFRESH, 0);
            if (f.has(4)) f.grant(p, MobEffects.DAMAGE_RESISTANCE, REFRESH, 0);
        }
    }

    private static IColony at(ServerLevel level, BlockPos pos) {
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return null;
        return IColonyManager.getInstance().getColonyByPosFromWorld(level, pos);
    }

    private static boolean owned(CompoundTag bond, ServerPlayer p) {
        return bond.hasUUID("keeper") && p.getUUID().equals(bond.getUUID("keeper"));
    }

    private static boolean supported(Animal a) {
        return switch (BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).toString()) {
            case "minecraft:cow", "minecraft:sheep", "twilightforest:deer", "twilightforest:bighorn_sheep" -> true;
            default -> false;
        };
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tend(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND
                || !p.isAlive() || p.isSpectator() || !(event.getTarget() instanceof Animal a)
                || !a.isAlive() || !supported(a)) return;
        ItemStack held = p.getMainHandItem();
        boolean feather = held.is(Items.FEATHER) && a.getPersistentData().contains(BOND);
        if (!feather && !held.is(Items.PAPER)) return;
        boolean young = !feather && ItemStack.isSameItemSameComponents(held, feed(true));
        if (!feather && !young && !ItemStack.isSameItemSameComponents(held, feed(false))) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (p.distanceToSqr(a) > 16 || !p.hasLineOfSight(a) || a.level() != p.level()) return;
        Mcc.tell(p, interact(p, a, held, young, feather));
    }

    private static String interact(ServerPlayer p, Animal a, ItemStack held, boolean young, boolean feather) {
        ServerLevel level = p.serverLevel();
        CompoundTag animal = a.getPersistentData();
        if (feather) {
            CompoundTag bond = animal.getCompound(BOND);
            if (!p.isShiftKeyDown()) return "万兽圣庭 · 契主 " + bond.getString("name")
                + (owned(bond, p) ? " · 潜行持羽毛放归" : "");
            if (!owned(bond, p)) return "只有原契主可放归";
            animal.remove(BOND);
            celebrate(level, a);
            return "已放归，解除守契";
        }
        CompoundTag service = p.getPersistentData().getCompound(SESSION);
        IColony c = at(level, p.blockPosition());
        long delta = level.getGameTime() - service.getLong("tick");
        if (c == null || !Town.allowed(c, p) || !Town.key(c).equals(service.getString("land"))
                || delta < 0 || delta >= 20 || !BlockPos.of(service.getLong("center")).closerToCenterThan(p.position(), 96)
                || at(level, a.blockPosition()) != c) return "请在本领已运转的翠庭工位附近照料";
        if (!freeToTend(p, a)) return "请勿干预他人的契兽或牵绳";
        if (young) {
            if (!a.isBaby() || animal.getBoolean(NURSED)) return "仅限尚未吃过幼粮的幼兽";
            animal.putBoolean(NURSED, true);
            held.shrink(1);
            a.ageUp(120, false);
            celebrate(level, a);
            return "幼兽已喂养，最多缩短两分钟幼年期";
        }
        if (p.isShiftKeyDown()) {
            if (!p.getUUID().equals(c.getPermissions().getOwner()) || !service.getBoolean("active"))
                return "需由领主在万兽缔约期间主持";
            if (a.isBaby() || animal.contains(BOND)) return "请选择尚未缔约的成年兽";
            CompoundTag bond = new CompoundTag();
            bond.putUUID("keeper", p.getUUID());
            bond.putString("name", p.getGameProfile().getName());
            bond.putString("land", Town.key(c));
            animal.put(BOND, bond);
            held.shrink(1);
            p.getPersistentData().remove(PAIR);
            celebrate(level, a);
            return "缔约成功 · 相距十二格内守契，潜行持羽毛右击放归";
        }
        return pair(p, a, held, c);
    }

    private static boolean freeToTend(ServerPlayer p, Animal a) {
        CompoundTag data = a.getPersistentData();
        return (!data.contains(BOND) || owned(data.getCompound(BOND), p))
            && (!a.isLeashed() || a.getLeashHolder() == p);
    }

    private static boolean ready(Animal a) {
        return a.isAlive() && a.getAge() == 0 && a.canFallInLove();
    }

    private static String pair(ServerPlayer p, Animal a, ItemStack held, IColony c) {
        if (!ready(a)) return "需成年、未求偶且已过繁殖冷却";
        ServerLevel level = p.serverLevel();
        CompoundTag data = p.getPersistentData();
        CompoundTag pending = data.getCompound(PAIR);
        long age = level.getGameTime() - pending.getLong("tick");
        if (!pending.hasUUID("first") || !Town.key(c).equals(pending.getString("land")) || age < 0 || age >= 400) {
            CompoundTag choice = new CompoundTag();
            choice.putUUID("first", a.getUUID());
            choice.putLong("tick", level.getGameTime());
            choice.putString("land", Town.key(c));
            data.put(PAIR, choice);
            return "已选首只 · 20秒内点击六格内的同种成年兽，再点原兽取消";
        }
        data.remove(PAIR);
        if (pending.getUUID("first").equals(a.getUUID())) return "已取消配对，草束保留";
        if (!(level.getEntity(pending.getUUID("first")) instanceof Animal first)
                || first.getType() != a.getType() || !ready(first) || !freeToTend(p, first)
                || first.distanceToSqr(a) > 36 || !first.hasLineOfSight(a) || at(level, first.blockPosition()) != c)
            return "配对条件已变化，未扣草束，请重选";
        first.setInLove(p);
        a.setInLove(p);
        held.shrink(1);
        return "已合饲，两兽进入求偶期。请保持通道畅通，由动物自行繁殖";
    }

    private static void celebrate(ServerLevel level, Animal a) {
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, a.getX(), a.getY() + a.getBbHeight(),
            a.getZ(), 10, 0.4, 0.25, 0.4, 0.01);
    }
}
