package mcc.live;

import com.minecolonies.api.colony.IColonyManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import static mcc.live.Province.stack;

/** The ground workshops work without a portal. All production and ceremony fees go through Dominion. */
@EventBusSubscriber(modid = "mcc")
public final class EndProvince implements Province {
    private static final String LOOM = "shepherd|dyer";
    private static final String MIRROR = "shepherd|glassblower";
    private static final String HALL = "university";
    private static final int REFRESH = 32;

    private enum Weave {
        CLOTH("织星衬布"), DOWN("轻羽内衬"), GLASS("镜面纬片"), PLAN("回廊折图"),
        CHORUS("紫颂织纹"), SHUTTLE("折跃梭");

        final String title;
        Weave(String title) { this.title = title; }

        ItemStack of(int count) {
            ItemStack result = stack(Items.PAPER, count);
            result.set(DataComponents.ITEM_NAME, Component.literal(title));
            CustomData.update(DataComponents.CUSTOM_DATA, result, tag -> tag.putString("mcc_weave", name()));
            if (this == SHUTTLE) result.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("本领地内主手潜行右击同高地面，最远4格"),
                Component.literal("仅限畅通路线，成功消耗一枚，冷却5秒"))));
            return result;
        }
    }

    private static ItemStack boots(boolean chorus) {
        ItemStack boots = stack(Items.LEATHER_BOOTS, 1);
        boots.set(DataComponents.ITEM_NAME, Component.literal(chorus ? "紫颂踏星靴" : "轻羽行靴"));
        // Leather armor's intrinsic modifiers are a fallback when the stack has no explicit modifiers.
        var base = boots.getItem().getDefaultAttributeModifiers(boots);
        boots.set(DataComponents.ATTRIBUTE_MODIFIERS, base.withModifierAdded(Attributes.SAFE_FALL_DISTANCE,
            new AttributeModifier(ResourceLocation.fromNamespaceAndPath("mcc", "weave_landing"),
                chorus ? 6 : 3, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.FEET));
        return boots;
    }

    @Override public Charter charter() {
        return new Charter("终境·织星议会", "地面织衬，镜廊绘图，远征归来再添紫颂织纹", "minecraft:shulker_shell",
            List.of(
                new Tech("平纹织造", "牧羊人用普通羊毛与染料织衬，领地内高坠时缓降", stack(Items.STRING, 4)),
                new Tech("羽经", "缝制轻羽内衬，站稳潜行一秒可预先获得缓降", Weave.CLOTH.of(2)),
                new Tech("悬步", "按折图制行靴，安全摔落距离加3格，紫颂款加6格", Weave.DOWN.of(2)),
                new Tech("镜纬", "制镜面纬片，双镜对准时可提前看见校准光线", Weave.CLOTH.of(2)),
                new Tech("折跃", "制一次性折跃梭，主手潜行右击领地内同高地面", Weave.GLASS.of(2))),
            List.of(
                new Site("虚空织机", "牧羊人先织普通衬布，染坊和玻璃工坊可分担", "minecraft:loom"),
                new Site("莫比乌斯宫", "大学绘折图，校准双镜可强化活动", "minecraft:spyglass"),
                new Site("万界之匣", "六面开壳，内悬星海与微缩世界 · 荣誉地标", "minecraft:shulker_box")),
            List.of(
                new Order(0, 0, "地台织衬", "任意色普通羊毛可混用，染料不限色", LOOM, 12,
                    List.of(stack(Items.WHITE_WOOL, 4), stack(Items.RED_DYE, 1)), List.of(Weave.CLOTH.of(4))),
                new Order(0, 1, "缝羽入衬", "供悬步研习和行靴裁制", LOOM, 16,
                    List.of(Weave.CLOTH.of(2), stack(Items.FEATHER, 4)), List.of(Weave.DOWN.of(2))),
                new Order(0, 3, "织镜入纬", "供折跃研习和穿梭制备", MIRROR, 16,
                    List.of(Weave.CLOTH.of(2), stack(Items.GLASS, 2), stack(Items.COPPER_INGOT, 1)),
                    List.of(Weave.GLASS.of(2))),
                new Order(0, 1, "紫颂回线", "远征后为踏星靴追加空间织纹", LOOM, 25,
                    List.of(Weave.DOWN.of(1), stack(Items.ENDER_PEARL, 1), stack(Items.POPPED_CHORUS_FRUIT, 2)),
                    List.of(Weave.CHORUS.of(1))),
                new Order(1, 0, "镜廊绘图", "基础折图可供制靴、折跃和校准", HALL, 20,
                    List.of(stack(Items.PAPER, 4), stack(Items.GLASS, 1), stack(Items.REDSTONE, 2)),
                    List.of(Weave.PLAN.of(4))),
                new Order(1, 2, "轻羽行靴", "穿戴时安全摔落距离加3格", HALL, 25,
                    List.of(Weave.PLAN.of(1), Weave.DOWN.of(1), stack(Items.LEATHER, 4)), List.of(boots(false))),
                new Order(1, 4, "珍珠穿梭", "两枚折跃梭，单次平移至多4格", HALL, 25,
                    List.of(Weave.PLAN.of(1), Weave.GLASS.of(1), stack(Items.ENDER_PEARL, 1)),
                    List.of(Weave.SHUTTLE.of(2))),
                new Order(1, 2, "紫颂踏星靴", "穿戴时安全摔落距离加6格", HALL, 35,
                    List.of(Weave.PLAN.of(1), Weave.CHORUS.of(1), stack(Items.LEATHER, 4)), List.of(boots(true)))),
            "高坠时尝试缓降，鞘翅滑翔除外",
            "双镜校准", "缓降、抗性Ⅰ。下桶东西或南北各3格放紫水晶块，双镜对准再得迅捷Ⅰ",
            List.of(Weave.PLAN.of(2), stack(Items.AMETHYST_SHARD, 4)), 90, 600);
    }

    // Rebuild the exact payment from plain stacks only. Named or component-bearing textiles stay untouched.
    @Override public Order match(Order order, List<ItemStack> slots, int activeBits, boolean imperial) {
        if (order.site() != 0 || order.tech() != 0) return order;
        int wool = order.inputs().get(0).getCount();
        int dye = order.inputs().get(1).getCount();
        var payment = new ArrayList<ItemStack>();
        for (ItemStack slot : slots) {
            if (slot.isEmpty() || !ItemStack.isSameItemSameComponents(slot, slot.getItem().getDefaultInstance())) continue;
            if (wool > 0 && slot.is(ItemTags.WOOL)) {
                int take = Math.min(wool, slot.getCount());
                payment.add(slot.copyWithCount(take));
                wool -= take;
            } else if (dye > 0 && slot.getItem() instanceof DyeItem) {
                int take = Math.min(dye, slot.getCount());
                payment.add(slot.copyWithCount(take));
                dye -= take;
            }
            if (wool == 0 && dye == 0) return new Order(order.site(), order.tech(), order.title(), order.detail(),
                order.jobs(), order.seconds(), List.copyOf(payment), order.outputs());
        }
        return null;
    }

    @Override public void pulse(Frame frame) {
        if (!frame.has(0)) return;
        boolean preview = frame.has(3) && !frame.players().isEmpty() && frame.level().getGameTime() % 60 < 20;
        boolean aligned = (frame.active() || preview) && (pair(frame, Direction.EAST) || pair(frame, Direction.NORTH));
        if (frame.active() && frame.elapsed() == 0) {
            var message = Component.literal(aligned ? "双镜对准 · 缓降、抗性与迅捷" : "双镜未对准 · 缓降与抗性生效");
            for (var player : frame.players()) player.displayClientMessage(message, true);
        }
        for (var player : frame.players()) protect(frame, player, aligned);
        for (var citizen : frame.citizens()) protect(frame, citizen, aligned);
    }

    private static void protect(Frame frame, LivingEntity who, boolean aligned) {
        boolean brace = frame.has(1) && who.onGround() && who.isShiftKeyDown();
        if (!who.isFallFlying() && (frame.active() || brace || who.fallDistance >= 2))
            frame.grant(who, MobEffects.SLOW_FALLING, REFRESH, 0);
        if (frame.active()) frame.grant(who, MobEffects.DAMAGE_RESISTANCE, REFRESH, 0);
        if (frame.active() && aligned) frame.grant(who, MobEffects.MOVEMENT_SPEED, REFRESH, 0);
    }

    private static boolean pair(Frame frame, Direction axis) {
        var level = frame.level();
        var manager = IColonyManager.getInstance();
        var colony = manager.getColonyByPosFromWorld(level, frame.center());
        if (colony == null) return false;
        for (int offset : new int[]{-3, 3}) {
            BlockPos pos = frame.center().relative(axis, offset);
            if (!level.isLoaded(pos) || !level.getBlockState(pos).is(Blocks.AMETHYST_BLOCK)
                    || manager.getColonyByPosFromWorld(level, pos) != colony) return false;
        }
        if (frame.elapsed() % 3 == 0 && !frame.players().isEmpty()) {
            for (int i = -3; i <= 3; i++) {
                Vec3 p = Vec3.atCenterOf(frame.center().relative(axis, i));
                level.sendParticles(ParticleTypes.END_ROD, p.x, p.y + 1.8, p.z, 1, 0, 0, 0, 0);
            }
        }
        return true;
    }

    // A paid, single-use tool. No portal entities, remote chunk tickets or citizen teleports.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void useShuttle(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getUseItem() == TriState.FALSE || event.getHand() != InteractionHand.MAIN_HAND
                || !event.getEntity().isShiftKeyDown() || !event.getItemStack().is(Items.PAPER)
                || !ItemStack.isSameItemSameComponents(event.getItemStack(), Weave.SHUTTLE.of(1))) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer
                || !player.isAlive() || player.isSpectator()) return;
        var level = player.serverLevel();
        long now = level.getGameTime();
        if (Mcc.data(player).getLong("weaveNext") > now) {
            Mcc.tell(player, "折跃梭仍在冷却");
            return;
        }
        BlockPos target = event.getPos().above();
        Vec3 goal = Vec3.atBottomCenterOf(target);
        if (event.getFace() != Direction.UP || !clearRoute(player, target, goal)) {
            Mcc.tell(player, "请在本领地站稳，瞄准4格内同高、无遮挡的安全地面");
            return;
        }
        player.teleportTo(goal.x, goal.y, goal.z);
        if (player.level() != level || player.position().distanceToSqr(goal) > 0.01) return;
        Mcc.data(player).putLong("weaveNext", now + 100);
        event.getItemStack().shrink(1);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, goal.x, goal.y + 0.8, goal.z, 10, 0.2, 0.4, 0.2, 0.04);
    }

    private static boolean clearRoute(ServerPlayer player, BlockPos target, Vec3 goal) {
        if (!player.onGround() || player.isPassenger() || player.isVehicle() || player.isFallFlying()
                || player.getAbilities().flying || player.isSleeping() || player.isInWater()
                || Math.abs(goal.y - player.getY()) > 0.01) return false;
        Vec3 delta = goal.subtract(player.position());
        if (delta.lengthSqr() < 1 || delta.lengthSqr() > 16) return false;
        var level = player.serverLevel();
        AABB route = player.getBoundingBox().expandTowards(delta).expandTowards(0, 0.35, 0);
        // Check the entire reach before the ray cast, including the one-block collision margin.
        if (!level.getWorldBorder().isWithinBounds(route) || !player.canInteractWithBlock(target.below(), 0)) return false;
        for (int dx : new int[]{-6, 6}) for (int dz : new int[]{-6, 6})
            if (!level.isLoaded(player.blockPosition().offset(dx, 0, dz))) return false;
        if (!level.mayInteract(player, target.below()) || !player.mayInteract(level, target.below())) return false;
        var manager = IColonyManager.getInstance();
        var colony = manager.getColonyByPosFromWorld(level, player.blockPosition());
        if (!Town.allowed(colony, player) || manager.getColonyByPosFromWorld(level, target) != colony) return false;
        var hit = player.pick(5, 1f, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
            && block.getDirection() == Direction.UP && block.getBlockPos().above().equals(target)
            && Practice.safe(player, goal) && level.noCollision(player, route) && !level.containsAnyLiquid(route);
    }
}
