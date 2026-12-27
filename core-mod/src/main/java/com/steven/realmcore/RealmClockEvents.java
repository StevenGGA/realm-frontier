package com.steven.realmcore;

import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** One world-wide completed-simulation clock; never integrates wall-clock downtime. */
public final class RealmClockEvents {
    private RealmClockEvents() {}

    public static void onServerStarted(ServerStartedEvent event) {
        var server = event.getServer();
        var clock = RealmClockSavedData.get(server);
        NightSimulation.start(server);
        // In pinned Minecraft 1.21.1, native tickables run after all worlds and players,
        // but BEFORE autosave. ServerTick.Post would publish one tick too late to save.
        server.addTickable(() -> {
            clock.observeGameTime(server.overworld().getGameTime());
            NightSimulation.afterWorldTick(server);
        });
    }
}
