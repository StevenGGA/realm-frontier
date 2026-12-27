package com.steven.realmcore;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** World-wide first-login entitlement; never retries on an idle timer or drops an item on the ground. */
public final class StarterCharterEvents {
    private StarterCharterEvents() {}

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) grantOrExplain(player, false);
    }

    public static int grantOrExplain(ServerPlayer player, boolean explicit) {
        try {
            RealmSavedData data = RealmSavedData.get(player.server);
            if (data.charterGranted(player.getUUID())) {
                if (explicit) tell(player, "这个世界的首登建城凭证已发放。遗失后可用 1 张纸和 1 个箱子重新合成。开局包每人只领一次。");
                return 0;
            }
            // Adopt an already-held charter when upgrading an earlier world, without duplicating it.
            boolean alreadyHasCharter = false;
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                if (player.getInventory().getItem(slot).is(RealmItems.FOUNDING_CHARTER.get())) {
                    alreadyHasCharter = true;
                    break;
                }
            }
            if (alreadyHasCharter) {
                data.recordCharterGrantBeforeDelivery(player.getUUID());
                tell(player, "已登记现有建城凭证。持凭证右键领取开局包，开始建城。");
                return 1;
            }
            if (player.getInventory().getFreeSlot() < 0) {
                tell(player, "首登建城凭证待领取：背包已满，资格保留。空出一格后执行 /realm charter，或下次登录自动补发。");
                return 0;
            }
            if (!data.recordCharterGrantBeforeDelivery(player.getUUID())) return 0;
            if (!player.getInventory().add(new ItemStack(RealmItems.FOUNDING_CHARTER.get()))) {
                tell(player, "凭证领取已登记但背包交付失败；可用纸+箱子合成补救，服务端日志保留记录。");
                RealmCore.LOGGER.error("First-login charter delivery failed after durable entitlement for {}", player.getUUID());
                return 0;
            }
            player.containerMenu.broadcastChanges();
            tell(player, "已发放建城凭证。手持右键领取开局包。输入 /realm help 查看中文建城指引。");
            return 1;
        } catch (IllegalStateException ex) {
            RealmCore.LOGGER.error("First-login charter grant unavailable for {}", player.getUUID(), ex);
            tell(player, "首登凭证暂未发放：王国存档未能可靠保存。请让服主检查日志；物品没有丢到地面。");
            return 0;
        }
    }

    private static void tell(ServerPlayer player, String text) { player.sendSystemMessage(Component.literal(text)); }
}
