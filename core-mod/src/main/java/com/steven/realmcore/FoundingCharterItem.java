package com.steven.realmcore;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** A reusable guide/claim token. No client-side inventory or realm state is authoritative. */
public final class FoundingCharterItem extends Item {
    public FoundingCharterItem(Properties properties) { super(properties); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) ColonyBridge.issueStarterOrGuide(serverPlayer);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) ColonyBridge.issueStarterOrGuide(player);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() == null || !context.getPlayer().isShiftKeyDown()
                || !ColonyBridge.isTownHallBlock(context.getLevel(), context.getClickedPos())) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer player) {
            return ColonyBridge.tryBind(player, context.getClickedPos()) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(BuiltInRegistries.ITEM.containsKey(ColonyBridge.STARTER_FACTORY_BLUEPRINT)
                ? "item.realmcore.founding_charter.factory_help" : "item.realmcore.founding_charter.help"));
        tooltip.add(Component.translatable("item.realmcore.founding_charter.bind"));
    }
}
