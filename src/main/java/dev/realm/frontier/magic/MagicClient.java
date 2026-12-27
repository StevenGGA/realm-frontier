package dev.realm.frontier.magic;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = Magic.MOD, value = Dist.CLIENT)
public final class MagicClient {
    private MagicClient() {}

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.isUsingItem() || !player.getUseItem().is(Magic.WAND.get())) return;
        if (event.getScrollDeltaY() == 0) return;
        event.setCanceled(true);
        PacketDistributor.sendToServer(new Scroll(event.getScrollDeltaY() > 0));
    }
}
