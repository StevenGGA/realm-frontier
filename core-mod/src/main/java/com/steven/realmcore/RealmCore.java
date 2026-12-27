package com.steven.realmcore;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.slf4j.Logger;

@Mod(RealmCore.MOD_ID)
public final class RealmCore {
    public static final String MOD_ID = "realmcore";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RealmCore(IEventBus modBus) {
        RealmItems.ITEMS.register(modBus);
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(ColonyBridge::registerEvents));
        NeoForge.EVENT_BUS.addListener(RealmCommands::onRegister);
        NeoForge.EVENT_BUS.addListener(StarterCharterEvents::onLogin);
        NeoForge.EVENT_BUS.addListener(ManualConstruction::onServerStopped);
        NeoForge.EVENT_BUS.addListener(RealmClockEvents::onServerStarted);
        NeoForge.EVENT_BUS.addListener(NightSimulation::onContinueSleeping);
        NeoForge.EVENT_BUS.addListener(NightSimulation::onServerStopping);
        NeoForge.EVENT_BUS.addListener(NightSimulation::onServerStopped);
    }
}
