package dev.realm.industry;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Player mining and Create sneak-wrench removal must not bypass the same station permissions as its UI. */
@EventBusSubscriber(modid = RealmIndustry.MOD_ID)
public final class IndustryProtection {
    @SubscribeEvent public static void beforeBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level
            && level.getBlockEntity(event.getPos()) instanceof StampingPressBlockEntity
            && !WorkerBinding.canManage(level, event.getPos(), event.getPlayer())) event.setCanceled(true);
    }
}
