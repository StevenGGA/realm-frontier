package dev.realm.industry.client;

import dev.realm.industry.RealmIndustry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = RealmIndustry.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class IndustryClient {
    @SubscribeEvent public static void screens(RegisterMenuScreensEvent event) {
        event.register(RealmIndustry.PRESS_MENU.get(), PressScreen::new);
        event.register(dev.realm.industry.colony.ColonyRegistry.OPERATOR_MENU.get(), dev.realm.industry.colony.OperatorHutScreen::new);
    }
}
