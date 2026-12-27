package dev.realm.frontier.magic;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

final class FlowWand extends Item {
    FlowWand() { super(new Item.Properties().stacksTo(1)); }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return 72000; }

    @Override public void onCraftedBy(ItemStack stack, Level level, Player user) {
        super.onCraftedBy(stack, level, user);
        if (user instanceof ServerPlayer p && !Practice.of(p).hasGripped()) {
            p.sendSystemMessage(Component.literal("引气杖 · 丢下一块圆石，对准它按住右键，抬头让它悬空。滚轮调距，甩动时松手。"));
        }
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        if (user.isSpectator() || !user.mayBuild() || user.isFakePlayer()) {
            return InteractionResultHolder.fail(user.getItemInHand(hand));
        }
        // A miss still starts the held gesture so repeated right-click cannot fire extra arrows.
        user.startUsingItem(hand);
        if (user instanceof ServerPlayer p) {
            Magic.Session s = Magic.session(p);
            if (p.tickCount >= s.nextGrab) {
                s.nextGrab = p.tickCount + 5;
                s.channel = Channel.begin(p);
            }
        }
        return InteractionResultHolder.consume(user.getItemInHand(hand));
    }

    @Override public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (user instanceof ServerPlayer p) {
            Magic.Session s = Magic.session(p);
            if (s.channel != null && !s.channel.step(p)) s.channel = null;
        }
    }

    @Override public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
        if (user instanceof ServerPlayer p) Magic.session(p).channel = null;
        // Never zero velocity. Vanilla motion, collisions and damage continue after release.
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("对准掉落物或敌怪按住右键，滚轮调距，松手甩出"));
        lines.add(Component.literal("潜行起手驾驭一支普通箭。术式见手册的悟道页。"));
    }
}
