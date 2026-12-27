package com.steven.realmcore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** One isolated global-time scenario: no concurrent tests may freeze this server. */
@GameTestHolder("realmcoreclock")
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = RealmCore.MOD_ID)
public final class WorldClockGameTests {
    private static final BlockPos FURNACE = new BlockPos(256, 80, 256);
    private static Controller active;
    private static boolean seedReady;
    private static boolean verifiedBoot;

    private static String phase() { return System.getProperty("realmcore.clockPhase", ""); }
    private static Path marker() { return FMLPaths.GAMEDIR.get().resolve("world-clock-state.properties"); }

    @GameTestGenerator
    public static Collection<TestFunction> tests() {
        if (phase().isEmpty()) return List.of();
        return List.of(new TestFunction("world_clock", "worldclock" + phase(), "realmcoreclock:empty", 32_000, 0, true,
                h -> active = new Controller(h, phase())));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ServerTickEvent.Post event) {
        if (active == null || active.server != event.getServer()) return;
        try { active.tick(); }
        catch (Exception error) {
            Controller failed = active;
            active = null;
            event.getServer().tickRateManager().stopSprinting();
            event.getServer().tickRateManager().setFrozen(false);
            RealmCore.LOGGER.error("World clock GameTest failed", error);
            failed.h.runAfterDelay(1, () -> failed.h.fail(error.toString()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void midTickSave(LevelTickEvent.Post event) {
        if (active == null || !active.stage.equals("MID_SAVE") || event.getLevel() != active.server.overworld()) return;
        try {
            var clock = RealmClockSavedData.get(active.server);
            long before = clock.snapshot().elapsedTicks();
            check(!clock.isDirty(), "Mid-tick probe must start from a clean SavedData");
            check(active.server.overworld().getGameTime() == before + 1, "Probe must be before common completed-tick observer");
            active.server.saveEverything(true, false, false);
            IOUtilities.waitUntilIOWorkerComplete();
            checkDiskCheckpoint(active.server, before + 1);
            check(clock.snapshot().elapsedTicks() == before && !clock.isDirty(), "Save projection must not publish the incomplete tick");
            active.midTickSaved = true;
            RealmCore.LOGGER.info("REALMCLOCK_CLEAN_MID_TICK_SAVE_OK prior={} persisted={}", before, before + 1);
        } catch (Exception error) {
            active.h.runAfterDelay(1, () -> active.h.fail(error.toString()));
            throw new IllegalStateException("Mid-tick save verification failed", error);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void verifyBeforeFirstTick(ServerStartedEvent event) {
        if (!phase().equals("verify")) return;
        Properties p = readMarker();
        MinecraftServer server = event.getServer();
        check(System.getProperty("realmcore.clockRun").equals(p.getProperty("run")), "Restart run identity mismatch");
        check(ProcessHandle.current().pid() != Long.parseLong(p.getProperty("seedPid")), "Restart requires another JVM");
        long checkpoint = Long.parseLong(p.getProperty("savedTime"));
        check(server.overworld().getGameTime() == checkpoint && RealmClockSavedData.get(server).snapshot().elapsedTicks() == checkpoint,
                "Stopped time must not be added before the first resumed tick");
        var furnace = furnace(server.overworld());
        check(furnace.saveWithoutMetadata(server.registryAccess()).equals(parseFurnace(p)), "Original furnace state must survive normal restart exactly");
        verifiedBoot = true;
        RealmCore.LOGGER.info("REALMCLOCK_RESTART_BOOT_OK seedPid={} verifyPid={} checkpoint={} elapsedWallMillis={}",
                p.getProperty("seedPid"), ProcessHandle.current().pid(), checkpoint,
                System.currentTimeMillis() - Long.parseLong(p.getProperty("savedWallMillis")));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void captureStopping(ServerStoppingEvent event) {
        if (!phase().equals("seed") || !seedReady) return;
        MinecraftServer server = event.getServer();
        long checkpoint = RealmClockSavedData.get(server).snapshot().elapsedTicks();
        check(checkpoint == server.overworld().getGameTime(), "Final completed tick must be recorded before native shutdown save");
        Properties p = new Properties();
        p.setProperty("run", System.getProperty("realmcore.clockRun"));
        p.setProperty("seedPid", Long.toString(ProcessHandle.current().pid()));
        p.setProperty("savedTime", Long.toString(checkpoint));
        p.setProperty("savedWallMillis", Long.toString(System.currentTimeMillis()));
        p.setProperty("furnace", furnace(server.overworld()).saveWithoutMetadata(server.registryAccess()).toString());
        writeMarker(p);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void verifyStoppedSave(ServerStoppedEvent event) {
        if (!phase().equals("seed") || !seedReady) return;
        try {
            long expected = Long.parseLong(readMarker().getProperty("savedTime"));
            checkDiskCheckpoint(event.getServer(), expected);
            RealmCore.LOGGER.info("REALMCLOCK_SEED_SAVED_OK pid={} checkpoint={}", ProcessHandle.current().pid(), expected);
        } catch (IOException error) { throw new UncheckedIOException(error); }
    }

    private static final class Controller {
        final GameTestHelper h;
        final MinecraftServer server;
        final String mode;
        String stage = "START";
        int ticks;
        long startTime;
        long dayStart;
        long previousTime = -1;
        int startWork;
        boolean midTickSaved;

        Controller(GameTestHelper h, String mode) {
            this.h = h; this.server = h.getLevel().getServer(); this.mode = mode;
            if (mode.equals("verify")) check(verifiedBoot, "Verify must inspect original data before ticking");
            else {
                if (mode.equals("seed")) check(Files.notExists(marker()), "Seed requires a new isolated world");
                ServerLevel level = server.overworld();
                level.setChunkForced(FURNACE.getX() >> 4, FURNACE.getZ() >> 4, true);
                level.getChunkAt(FURNACE);
                level.setBlock(FURNACE, Blocks.FURNACE.defaultBlockState(), 3);
                var furnace = furnace(level);
                furnace.setItem(0, new ItemStack(Items.RAW_IRON, 64));
                furnace.setItem(1, new ItemStack(Items.COAL, 8));
                furnace.setChanged();
            }
        }

        void tick() throws Exception {
            long now = RealmClockSavedData.get(server).snapshot().elapsedTicks();
            check(now == server.overworld().getGameTime(), "One completed clock tick must match one native overworld tick");
            if (previousTime >= 0) check(now == previousTime || now == previousTime + 1, "No callback may multiply or jump time");
            previousTime = now;
            check(server.getPlayerCount() == 0, "Clock control scenario must have no connected players");
            check(server.getLevel(Level.NETHER) != null && server.getLevel(Level.END) != null, "All three native dimensions must remain present");
            ticks++;
            switch (stage) {
                case "START" -> {
                    if (work(server) < 5) {
                        check(ticks < 1000, "Forced test furnace did not become physically ticking; work=" + work(server));
                        break;
                    }
                    startTime = now; startWork = work(server); ticks = 0;
                    stage = mode.equals("test") ? "EMPTY" : "RESTART_PROGRESS";
                }
                case "EMPTY" -> {
                    if (ticks < 700) break;
                    check(now - startTime == 700 && work(server) - startWork == 700,
                            "Empty server must continue calendar and loaded furnace beyond native 300-tick idle threshold; clock="
                                    + (now - startTime) + " furnace=" + (work(server) - startWork));
                    RealmCore.LOGGER.info("REALMCLOCK_EMPTY_SERVER_OK ticks=700 native={} furnaceWork={}", now, work(server));
                    startTime = now; startWork = work(server); ticks = 0; stage = "FROZEN";
                    server.tickRateManager().setFrozen(true);
                }
                case "FROZEN" -> {
                    check(now == startTime && work(server) == startWork, "Frozen server must not advance calendar or furnace");
                    if (ticks < 80) break;
                    check(server.tickRateManager().stepGameIfPaused(17), "Native paused single-step request was refused");
                    ticks = 0; stage = "STEPS";
                }
                case "STEPS" -> {
                    if (ticks < 17) break;
                    check(now - startTime == 17 && work(server) - startWork == 17, "17 real step ticks must produce exactly 17 clock and furnace ticks");
                    startTime = now; startWork = work(server); ticks = 0; stage = "FROZEN_AGAIN";
                }
                case "FROZEN_AGAIN" -> {
                    check(now == startTime && work(server) == startWork, "Simulation must remain frozen after stepping budget ends");
                    if (ticks < 20) break;
                    RealmCore.LOGGER.info("REALMCLOCK_FREEZE_STEP_OK pausedTicks=100 stepped=17 native={}", now);
                    server.tickRateManager().setFrozen(false);
                    ticks = 0; stage = "NORMAL";
                }
                case "NORMAL" -> {
                    if (ticks < 200) break;
                    check(now - startTime == 200 && work(server) - startWork == 200, "Resume must advance physical furnace and calendar together");
                    verifyCommandsAndGuards(h, now);
                    startTime = now; startWork = work(server); ticks = 0; stage = "SPRINT";
                    check(!server.tickRateManager().isSprinting(), "No unrelated sprint may be overwritten");
                    server.tickRateManager().requestGameToSprint(300);
                }
                case "SPRINT" -> {
                    if (ticks < 300) break;
                    check(now - startTime == 300 && work(server) - startWork == 300, "Sprint must run actual furnace ticks, never just increment a date");
                    RealmCore.LOGGER.info("REALMCLOCK_REAL_SPRINT_OK ticks=300 native={} furnaceWork={}", now, work(server));
                    dayStart = now; ticks = 0; stage = "DAY";
                }
                case "DAY" -> {
                    if (now - dayStart < 24_000) break;
                    check(now - dayStart == 24_000 && now / 24_000 == dayStart / 24_000 + 1 && now % 24_000 == dayStart % 24_000,
                            "An entire calendar day must comprise exactly 24000 actual simulation ticks");
                    check(furnace(server.overworld()).getItem(2).is(Items.IRON_INGOT)
                            && furnace(server.overworld()).getItem(2).getCount() == 64, "Full-day loaded physical furnace must finish original 64 inputs");
                    RealmCore.LOGGER.info("REALMCLOCK_FULL_DAY_OK elapsed=24000 start={} end={} furnaceIron=64", dayStart, now);
                    server.saveEverything(true, false, false);
                    IOUtilities.waitUntilIOWorkerComplete();
                    checkDiskCheckpoint(server, now);
                    check(!RealmClockSavedData.get(server).isDirty(), "Native save must leave clock clean for the next mid-tick probe");
                    stage = "MID_SAVE";
                }
                case "MID_SAVE" -> {
                    check(midTickSaved && RealmClockSavedData.get(server).isDirty(), "Observer must publish and dirty the tick after mid-tick save projection");
                    verifyCorruptData(h);
                    RealmCore.LOGGER.info("REALMCLOCK_FOUNDATION_OK native={} dimensions=3 emptyPlayers=0", now);
                    active = null; h.succeed();
                }
                case "RESTART_PROGRESS" -> {
                    int duration = mode.equals("seed") ? 403 : 227;
                    if (ticks < duration) break;
                    check(now - startTime == duration && work(server) - startWork == duration, "Restart segment must advance original furnace and clock equally");
                    if (mode.equals("seed")) seedReady = true;
                    else RealmCore.LOGGER.info("REALMCLOCK_RESTART_VERIFY_OK pid={} resumedTicks={} native={} furnaceWork={}", ProcessHandle.current().pid(), duration, now, work(server));
                    active = null; h.succeed();
                }
                default -> throw new IllegalStateException(stage);
            }
        }
    }

    private static void verifyCommandsAndGuards(GameTestHelper h, long now) throws Exception {
        MinecraftServer server = h.getLevel().getServer();
        RealmClockSavedData data = RealmClockSavedData.get(server);
        data.observeGameTime(now);
        try { data.observeGameTime(now + 1); throw new IllegalStateException("Clock accepted a fabricated single tick"); }
        catch (IllegalArgumentException expected) { check(data.snapshot().elapsedTicks() == now, "Rejected fabricated tick changed calendar"); }
        try { data.observeGameTime(now + 2); throw new IllegalStateException("Clock accepted a synthetic time jump"); }
        catch (IllegalArgumentException expected) { check(data.snapshot().elapsedTicks() == now, "Rejected jump changed calendar"); }
        boolean threadRejected = CompletableFuture.supplyAsync(() -> {
            try { data.observeGameTime(now); return false; }
            catch (IllegalStateException expected) { return expected.getMessage().contains("server thread"); }
        }).get(2, TimeUnit.SECONDS);
        check(threadRejected, "Off-thread calendar mutation must be rejected");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time add 48000");
        check(data.snapshot().elapsedTicks() == now, "Sky time command cannot fabricate elapsed simulation time");
        var player = ColonyTestSupport.player(h, "Clock" + UUID.randomUUID().toString().substring(0, 6), UUID.randomUUID(), FURNACE);
        try {
            check(!player.hasPermissions(2), "Calendar query must use a non-OP player");
            var dispatcher = server.getCommands().getDispatcher();
            check(dispatcher.execute("realm time", player.createCommandSourceStack()) == 1, "Ordinary player calendar query must execute");
        } finally { ColonyTestSupport.logout(player); }
    }

    private static void verifyCorruptData(GameTestHelper h) throws IOException {
        MinecraftServer server = h.getLevel().getServer();
        CompoundTag good = RealmClockSavedData.get(server).save(new CompoundTag(), server.registryAccess());
        for (int variant = 0; variant < 5; variant++) {
            CompoundTag bad = good.copy();
            switch (variant) {
                case 0 -> bad.putInt("schema", 999);
                case 1 -> bad.remove("elapsed_ticks");
                case 2 -> bad.putInt("elapsed_ticks", 1);
                case 3 -> bad.putLong("elapsed_ticks", -1);
                case 4 -> bad.putLong("source_game_time", good.getLong("elapsed_ticks") + 1);
            }
            try { RealmClockSavedData.load(bad, server.registryAccess()); throw new IllegalStateException("Malformed calendar accepted: " + variant); }
            catch (IllegalArgumentException expected) { /* Must reject, not repair. */ }
        }
        Path directory = server.getWorldPath(LevelResource.ROOT).resolve("clock-recovery-probe");
        Files.createDirectories(directory);
        Path file = directory.resolve("broken.dat");
        byte[] corrupt = "Deliberately invalid clock NBT; preserve for recovery".getBytes(StandardCharsets.UTF_8);
        Files.write(file, corrupt);
        var storage = new DimensionDataStorage(directory.toFile(), server.getFixerUpper(), server.registryAccess());
        try { storage.computeIfAbsent(RealmClockSavedData.factory(file, 0), "broken"); throw new IllegalStateException("Corrupt clock silently replaced"); }
        catch (IllegalStateException expected) { check(expected.getMessage().contains("refusing an empty replacement"), "Wrong corrupt-file failure"); }
        storage.save(); IOUtilities.waitUntilIOWorkerComplete();
        check(Arrays.equals(corrupt, Files.readAllBytes(file)), "Corrupt calendar file was overwritten");
        RealmCore.LOGGER.info("REALMCLOCK_CORRUPTION_REJECTED variants=5 originalBytes=preserved");
    }

    private static AbstractFurnaceBlockEntity furnace(ServerLevel level) {
        level.getChunkAt(FURNACE);
        check(level.getBlockEntity(FURNACE) instanceof AbstractFurnaceBlockEntity, "Original physical furnace is missing");
        return (AbstractFurnaceBlockEntity) level.getBlockEntity(FURNACE);
    }
    private static int work(MinecraftServer server) {
        var furnace = furnace(server.overworld());
        return furnace.getItem(2).getCount() * 200 + furnace.saveWithoutMetadata(server.registryAccess()).getInt("CookTime");
    }
    private static void check(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
    private static void checkDiskCheckpoint(MinecraftServer server, long expected) throws IOException {
        Path world = server.getWorldPath(LevelResource.ROOT);
        CompoundTag clock = NbtIo.readCompressed(world.resolve("data/realmclock.dat"), NbtAccounter.unlimitedHeap()).getCompound("data");
        CompoundTag level = NbtIo.readCompressed(world.resolve("level.dat"), NbtAccounter.unlimitedHeap()).getCompound("Data");
        check(clock.getLong("elapsed_ticks") == expected && clock.getLong("source_game_time") == expected && level.getLong("Time") == expected,
                "World and calendar checkpoints on disk disagree: expected=" + expected + " clock=" + clock + " world=" + level.getLong("Time"));
    }
    private static CompoundTag parseFurnace(Properties p) {
        try { return net.minecraft.nbt.TagParser.parseTag(p.getProperty("furnace")); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) { throw new IllegalStateException(error); }
    }
    private static Properties readMarker() {
        try (var input = Files.newInputStream(marker())) { Properties p = new Properties(); p.load(input); return p; }
        catch (IOException error) { throw new UncheckedIOException(error); }
    }
    private static void writeMarker(Properties p) {
        try (var output = Files.newOutputStream(marker())) { p.store(output, "Observed original state, never restoration data"); }
        catch (IOException error) { throw new UncheckedIOException(error); }
    }
}
