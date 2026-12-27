package com.steven.realmcore;

import com.steven.realmcore.domain.NightPlan;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** A sleeping vote starts real server ticks; no clock, machine or inventory is fast-forwarded. */
public final class NightSimulation {
    private static final Map<MinecraftServer, RuntimeState> STATES = new ConcurrentHashMap<>();
    private NightSimulation() {}

    static void start(MinecraftServer server) {
        RealmSavedData.requireThread(server);
        RuntimeState state = new RuntimeState(server, NightSimulationSavedData.get(server));
        if (STATES.putIfAbsent(server, state) != null) throw new IllegalStateException("Night controller already installed");
        state.data.plan().ifPresent(plan -> RealmCore.LOGGER.info("REALMNIGHT_RESTORE id={} current={} target={} automatic={}",
                plan.id(), server.overworld().getGameTime(), plan.targetGameTime(), plan.automatic()));
    }

    /** Called only after the actual native deep-sleep threshold succeeds, from the narrow vanilla hook. */
    public static boolean handleSleepReady(ServerLevel level) {
        MinecraftServer server = level.getServer();
        RealmSavedData.requireThread(server);
        if (level != server.overworld()) return false;
        RuntimeState state = required(server);
        if (state.stopping) return true;
        if (state.data.plan().isPresent()) return true;
        if (!level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)) return false;
        if (!normalDaylight(level)) {
            wakeSleepers(server);
            announce(server, "当前自定义昼夜速度尚不支持睡眠推进，已保留世界原有速度。");
            return true;
        }
        if (level.isDay() && !level.isThundering()) {
            wakeSleepers(server);
            return true;
        }
        // Speed belongs to the whole server. Count awake players in other dimensions too.
        if (!enoughSleeping(server, true)) {
            long now = level.getGameTime();
            if (state.lastWaitingMessage < 0 || now - state.lastWaitingMessage >= 100) {
                announce(server, "等待达到全服睡眠人数要求；其他维度仍在活动的玩家也计入人数。");
                state.lastWaitingMessage = now;
            }
            return true;
        }
        Set<UUID> participants = server.getPlayerList().getPlayers().stream()
                .filter(p -> !p.isSpectator() && p.serverLevel() == level && p.isSleepingLongEnough())
                .map(ServerPlayer::getUUID).collect(Collectors.toSet());
        NightPlan plan = NightPlan.begin(level.getGameTime(), level.getDayTime(), participants)
                .withAutomatic(!server.tickRateManager().isSprinting());
        if (!state.data.begin(plan)) throw new IllegalStateException("Night plan changed on the server thread");
        announce(server, server.tickRateManager().isFrozen()
                ? "夜间推进已就绪，等待世界恢复。"
                : "已达到全服睡眠人数要求，世界将实际模拟到清晨；起床导致人数不足时会中止。");
        RealmCore.LOGGER.info("REALMNIGHT_BEGIN id={} game={} day={} targetGame={} targetDay={} participants={} automatic={}",
                plan.id(), plan.startGameTime(), plan.startDayTime(), plan.targetGameTime(), plan.targetDayTime(), participants.size(), plan.automatic());
        return true;
    }

    /** Runs after the shared completed-tick clock, before native autosave. */
    static void afterWorldTick(MinecraftServer server) {
        RuntimeState state = required(server);
        if (state.stopping) return;
        var pending = state.data.plan();
        if (pending.isEmpty()) return;
        NightPlan plan = pending.get();
        if (state.externalStopPending) {
            // Vanilla /tick freeze first calls stopSprinting(), then sets frozen. Observe
            // the final state rather than misclassifying that stop as a permanent handoff.
            settleExternalStop(state);
            plan = state.data.plan().orElseThrow();
        }
        long now = server.overworld().getGameTime();
        if (now < plan.startGameTime()) throw new IllegalStateException("Night plan starts after the saved world checkpoint");
        if (now > plan.targetGameTime()) {
            stopOwnedSprint(state);
            state.data.clear(plan.id());
            RealmCore.LOGGER.info("REALMNIGHT_EXPIRED id={} target={} current={}; no replay", plan.id(), plan.targetGameTime(), now);
            return;
        }
        if (!normalDaylight(server.overworld()) || server.overworld().getDayTime() != plan.expectedDayTime(now)) {
            cancelPlan(state, plan, "昼夜设置或天空时间已改变，本次夜间推进停止；已经经过的世界时间保留。");
            return;
        }
        if (now == plan.targetGameTime()) {
            stopOwnedSprint(state);
            state.data.clear(plan.id());
            wakeSleepers(server);
            // Weather follows its real simulation. Sleeping never clears a storm early.
            announce(server, "已到清晨，夜间世界模拟完成。");
            RealmCore.LOGGER.info("REALMNIGHT_COMPLETE id={} game={} day={} elapsed={}", plan.id(), now,
                    server.overworld().getDayTime(), now - plan.startGameTime());
            return;
        }
        // A committed night may resume while everybody is offline. A connected awake
        // participant/new arrival still gets the usual opportunity to break the quorum.
        if (server.getPlayerList().getPlayers().stream().anyMatch(p -> !p.isSpectator()) && !enoughSleeping(server, false)) {
            cancelPlan(state, plan, "睡眠人数不足，夜间推进已中止；已经经过的世界时间保留。");
            return;
        }
        if (server.tickRateManager().isFrozen()) {
            stopOwnedSprint(state);
            return;
        }
        if (!plan.automatic()) {
            stopOwnedSprint(state);
            return;
        }
        if (server.tickRateManager().isSprinting()) return;
        state.ownsSprint = false;
        int ticks = Math.toIntExact(plan.remaining(now) + 1);
        state.ownControl = true;
        try {
            // Keep one unexecuted sentinel tick. At the exact target we can synchronously
            // stop the native sprint, avoiding its scheduled-but-zero-remaining state.
            server.tickRateManager().requestGameToSprint(ticks);
            state.ownsSprint = true;
        } finally { state.ownControl = false; }
    }

    public static void onContinueSleeping(CanContinueSleepingEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || event.getProblem() != Player.BedSleepingProblem.NOT_POSSIBLE_NOW) return;
        RuntimeState state = STATES.get(player.server);
        if (state == null || state.stopping || player.serverLevel() != player.server.overworld()) return;
        var pending = state.data.plan();
        if (pending.isPresent() && player.server.overworld().getGameTime() < pending.get().targetGameTime())
            event.setContinueSleeping(true); // Only dawn's day-check; missing beds and damage still wake normally.
    }

    /** Notifications from public native speed APIs, including callers which bypass commands. */
    public static void onExternalSprint(ServerTickRateManager manager) {
        RuntimeState state = find(manager);
        if (state == null || state.ownControl || state.stopping) return;
        handOff(state);
    }

    public static void onExternalRate(ServerTickRateManager manager) {
        RuntimeState state = find(manager);
        if (state == null || state.ownControl || state.stopping) return;
        handOff(state);
    }

    public static void onExternalStop(ServerTickRateManager manager) {
        RuntimeState state = find(manager);
        if (state == null || state.ownControl || state.stopping || state.data.plan().isEmpty()) return;
        state.ownsSprint = false;
        state.externalStopPending = true;
    }

    private static void handOff(RuntimeState state) {
        var pending = state.data.plan();
        if (pending.isEmpty()) return;
        stopOwnedSprint(state);
        state.externalStopPending = false;
        state.data.setAutomatic(pending.get().id(), false);
        RealmCore.LOGGER.info("REALMNIGHT_CONTROL_HANDOFF id={}", pending.get().id());
    }

    private static void settleExternalStop(RuntimeState state) {
        if (!state.externalStopPending) return;
        if (!state.server.tickRateManager().isFrozen())
            state.data.plan().ifPresent(plan -> state.data.setAutomatic(plan.id(), false));
        state.externalStopPending = false;
    }

    private static void stopOwnedSprint(RuntimeState state) {
        if (!state.ownsSprint) return;
        var manager = state.server.tickRateManager();
        boolean frozen = manager.isFrozen();
        state.ownControl = true;
        try {
            if (!manager.stopSprinting() && manager.isSprinting()) {
                // Native stop ignores a just-exhausted sprint. Flush only our stale budget;
                // these calls execute no world tick and preserve the caller's frozen state.
                manager.requestGameToSprint(1);
                manager.stopSprinting();
            }
            if (manager.isFrozen() != frozen) manager.setFrozen(frozen);
        } finally { state.ownControl = false; state.ownsSprint = false; }
    }

    private static boolean enoughSleeping(MinecraftServer server, boolean deep) {
        var players = server.getPlayerList().getPlayers().stream().filter(p -> !p.isSpectator()).toList();
        int percent = server.overworld().getGameRules().getInt(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE);
        long required = Math.max(1L, ((long) players.size() * percent + 99L) / 100L);
        long sleeping = players.stream().filter(p -> p.serverLevel() == server.overworld()
                && (deep ? p.isSleepingLongEnough() : p.isSleeping())).count();
        return sleeping >= required;
    }

    private static boolean normalDaylight(ServerLevel level) {
        float rate = level.getDayTimePerTick();
        return level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT) && (rate < 0 || rate == 1F);
    }

    private static void wakeSleepers(MinecraftServer server) {
        for (ServerPlayer player : java.util.List.copyOf(server.overworld().players())) {
            if (player.isSleeping()) player.stopSleepInBed(false, true);
        }
    }

    private static void cancelPlan(RuntimeState state, NightPlan plan, String message) {
        stopOwnedSprint(state);
        state.externalStopPending = false;
        state.data.clear(plan.id());
        wakeSleepers(state.server);
        announce(state.server, message);
        RealmCore.LOGGER.info("REALMNIGHT_CANCEL id={} current={} target={}", plan.id(), state.server.overworld().getGameTime(), plan.targetGameTime());
    }

    public static int status(CommandSourceStack source) {
        RuntimeState state = required(source.getServer());
        var plan = state.data.plan();
        String message = plan.isEmpty() ? "当前没有夜间推进。" : source.getServer().tickRateManager().isFrozen()
                ? "夜间模拟已暂停，等待世界恢复。" : plan.get().automatic()
                ? "夜间模拟正在推进到清晨。" : "本次夜间模拟按当前外部速度继续，不再自动加速。";
        source.sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    public static int cancel(CommandSourceStack source) {
        RuntimeState state = required(source.getServer());
        var pending = state.data.plan();
        if (pending.isEmpty()) return status(source);
        NightPlan plan = pending.get();
        if (!source.hasPermission(2) && (!(source.getEntity() instanceof ServerPlayer player) || !plan.participants().contains(player.getUUID()))) {
            source.sendFailure(Component.literal("只有本次睡眠参与者或服主可以中止夜间推进。"));
            return 0;
        }
        cancelPlan(state, plan, "夜间推进已由参与者或服主中止；已经经过的世界时间保留。");
        return 1;
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        RuntimeState state = STATES.get(event.getServer());
        if (state != null) {
            // External stop followed by halt may have no further completed-tick callback.
            // Persist that handoff before native shutdown saves the pending night.
            settleExternalStop(state);
            state.stopping = true;
            stopOwnedSprint(state);
        }
    }
    public static void onServerStopped(ServerStoppedEvent event) { STATES.remove(event.getServer()); }
    private static RuntimeState required(MinecraftServer server) {
        RealmSavedData.requireThread(server);
        RuntimeState state = STATES.get(server);
        if (state == null) throw new IllegalStateException("Night controller is not initialized");
        return state;
    }
    private static RuntimeState find(ServerTickRateManager manager) {
        for (RuntimeState state : STATES.values()) if (state.server.tickRateManager() == manager) {
            RealmSavedData.requireThread(state.server);
            return state;
        }
        return null;
    }
    private static void announce(MinecraftServer server, String text) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) player.sendSystemMessage(Component.literal(text));
    }
    private static final class RuntimeState {
        final MinecraftServer server;
        final NightSimulationSavedData data;
        boolean ownControl;
        boolean ownsSprint;
        boolean stopping;
        boolean externalStopPending;
        long lastWaitingMessage = -1;
        RuntimeState(MinecraftServer server, NightSimulationSavedData data) { this.server = server; this.data = data; }
    }
}
