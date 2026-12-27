package com.steven.realmcore;

import java.util.List;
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

/** Reusable survival tool; the server checks the actual native building before completion. */
public final class ConstructionLedgerItem extends Item {
    public ConstructionLedgerItem(Properties properties) { super(properties); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.sendSystemMessage(Component.translatable("item.realmcore.construction_ledger.help"));
            serverPlayer.sendSystemMessage(Component.translatable("item.realmcore.construction_ledger.finish"));
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return inspect(context);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) { return inspect(context); }

    private static InteractionResult inspect(UseOnContext context) {
        if (context.getPlayer() == null) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer player) {
            return ManualConstruction.request(player, context.getClickedPos(), player.isShiftKeyDown())
                    ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.realmcore.construction_ledger.help"));
        tooltip.add(Component.translatable("item.realmcore.construction_ledger.finish"));
    }
}
