package com.steven.realmcore;

import com.steven.realmcore.domain.NightPlan;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;

/** Isolated global-time suite: actual beds and registered players trigger native deep sleep. */
@GameTestHolder("realmcorenight")
@EventBusSubscriber(modid = RealmCore.MOD_ID)
public final class NightSimulationGameTests {
    private static final BlockPos BASE = new BlockPos(320, 80, 320);
    private static final BlockPos FURNACE = BASE.offset(8, 0, 8);
    private static Controller active;
    private static boolean seedReady;
    private static boolean bootVerified;
    private static long shutdownStopTime = -1;

    private static String phase() { return System.getProperty("realmcore.nightPhase", ""); }
    private static String restartControl() {
        String control = System.getProperty("realmcore.restartControl", "external");
        require(List.of("external", "automatic", "stop-on-shutdown").contains(control), "Unknown restart control");
        return control;
    }
    private static boolean automaticRestart() { return restartControl().equals("automatic"); }
    private static Path marker() {
        String configured = System.getProperty("realmcore.nightMarker", "");
        return configured.isBlank() ? FMLPaths.GAMEDIR.get().resolve("night-state.properties") : Path.of(configured);
    }

    @GameTestGenerator
    public static Collection<TestFunction> tests() {
        if (phase().isEmpty()) return List.of();
        if (!List.of("test", "seed", "verify").contains(phase())) throw new IllegalStateException("Unknown night phase");
        return List.of(new TestFunction("real_night", "nightsimulation" + phase(), "realmcorenight:empty",
                15_000, 0, true, h -> active = new Controller(h, phase())));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ServerTickEvent.Post event) {
        Controller current = active;
        if (current == null || current.server != event.getServer()) return;
        try {
            current.tickFixtureConnections();
            current.tick();
        }
        catch (Exception error) {
            active = null;
            current.server.tickRateManager().stopSprinting();
            current.server.tickRateManager().setFrozen(false);
            RealmCore.LOGGER.error("Night simulation GameTest failed at {}", current.stage, error);
            current.h.runAfterDelay(1, () -> current.h.fail(error.toString()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void verifyBoot(ServerStartedEvent event) throws Exception {
        if (!phase().equals("verify")) return;
        MinecraftServer server = event.getServer();
        Properties p = readMarker();
        require(restartControl().equals(p.getProperty("restartControl")), "Restart control marker mismatch");
        require(ProcessHandle.current().pid() != Long.parseLong(p.getProperty("pid")), "Verify requires another JVM");
        require(server.overworld().getGameTime() == Long.parseLong(p.getProperty("game")), "Offline duration must not add ticks");
        require(server.overworld().getDayTime() == Long.parseLong(p.getProperty("day")), "Native sky checkpoint must survive restart");
        NightPlan plan = NightSimulationSavedData.get(server).plan().orElseThrow();
        require(plan.id().toString().equals(p.getProperty("plan")) && plan.automatic() == automaticRestart(), "Original speed ownership must persist");
        require(plan.targetGameTime() == Long.parseLong(p.getProperty("target")), "Restart must preserve the original target");
        require(furnace(server).saveWithoutMetadata(server.registryAccess()).equals(TagParser.parseTag(p.getProperty("furnace"))),
                "Native furnace inventory and progress must reload unchanged");
        require(!server.tickRateManager().isSprinting(), "No simulation sprint should run before first tick");
        bootVerified = true;
        RealmCore.LOGGER.info("REALMNIGHT_RESTART_BOOT_OK seedPid={} verifyPid={} game={} plan={}",
                p.getProperty("pid"), ProcessHandle.current().pid(), p.getProperty("game"), plan.id());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stopAtShutdownBoundary(ServerStoppingEvent event) {
        if (!phase().equals("seed") || !seedReady || !restartControl().equals("stop-on-shutdown")) return;
        MinecraftServer server = event.getServer();
        require(NightSimulationSavedData.get(server).plan().orElseThrow().automatic(), "Boundary probe must start automatic");
        shutdownStopTime = server.overworld().getGameTime();
        server.tickRateManager().stopSprinting();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void stopping(ServerStoppingEvent event) throws Exception {
        if (!phase().equals("seed") || !seedReady) return;
        MinecraftServer server = event.getServer();
        NightPlan plan = NightSimulationSavedData.get(server).plan().orElseThrow();
        require(plan.automatic() == automaticRestart() && plan.remaining(server.overworld().getGameTime()) > 0,
                "Seed must stop with pending night and expected control ownership");
        if (restartControl().equals("stop-on-shutdown")) {
            require(shutdownStopTime == server.overworld().getGameTime() && !plan.automatic(),
                    "Stopping must settle external stop without another world tick");
            RealmCore.LOGGER.info("REALMNIGHT_SHUTDOWN_STOP_HANDOFF_OK game={}", shutdownStopTime);
        }
        Properties p = new Properties();
        p.setProperty("restartControl", restartControl());
        p.setProperty("automatic", Boolean.toString(plan.automatic()));
        p.setProperty("pid", Long.toString(ProcessHandle.current().pid()));
        p.setProperty("game", Long.toString(server.overworld().getGameTime()));
        p.setProperty("day", Long.toString(server.overworld().getDayTime()));
        p.setProperty("target", Long.toString(plan.targetGameTime()));
        p.setProperty("plan", plan.id().toString());
        p.setProperty("furnace", furnace(server).saveWithoutMetadata(server.registryAccess()).toString());
        Files.createDirectories(marker().toAbsolutePath().getParent());
        try (var output = Files.newOutputStream(marker())) { p.store(output, "Observed original night; never restoration input"); }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void stopped(ServerStoppedEvent event) throws Exception {
        if (!phase().equals("seed") || !seedReady) return;
        IOUtilities.waitUntilIOWorkerComplete();
        Properties p = readMarker();
        Path world = event.getServer().getWorldPath(LevelResource.ROOT);
        CompoundTag night = NbtIo.readCompressed(world.resolve("data/realmnight.dat"), NbtAccounter.unlimitedHeap()).getCompound("data");
        CompoundTag level = NbtIo.readCompressed(world.resolve("level.dat"), NbtAccounter.unlimitedHeap()).getCompound("Data");
        require(night.getBoolean("has_plan") && night.getCompound("plan").getUUID("id").toString().equals(p.getProperty("plan")), "Native shutdown must persist pending plan");
        require(night.getCompound("plan").getBoolean("automatic") == automaticRestart(), "Native shutdown must retain expected ownership");
        require(level.getLong("Time") == Long.parseLong(p.getProperty("game")), "Shutdown marker must match saved world");
        RealmCore.LOGGER.info("REALMNIGHT_SEED_SAVED_OK plan={} game={}", p.getProperty("plan"), p.getProperty("game"));
    }

    private static final class Controller {
        final GameTestHelper h;
        final MinecraftServer server;
        final String mode;
        ServerPlayer first;
        ServerPlayer second;
        String stage;
        int ticks;
        long previousGame = -1;
        long previousDay;
        int previousWork;
        long target;
        long frozenGame;
        int frozenWork;
        boolean verifySprinted;
        int lastConnectionTick = -1;
        int previousRain = -1;
        int previousThunder = -1;

        Controller(GameTestHelper h, String mode) {
            this.h = h; this.server = h.getLevel().getServer(); this.mode = mode;
            if (mode.equals("verify")) {
                require(bootVerified, "Original restart state must be verified before test ticking");
                target = NightSimulationSavedData.get(server).plan().orElseThrow().targetGameTime();
                stage = "VERIFY";
                return;
            }
            if (mode.equals("seed")) require(Files.notExists(marker()), "Seed marker must not already exist");
            ServerLevel level = server.overworld();
            level.setChunkForced(BASE.getX() >> 4, BASE.getZ() >> 4, true);
            level.getChunkAt(BASE);
            for (int x = -2; x <= 12; x++) for (int z = -2; z <= 12; z++) {
                level.setBlock(BASE.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 3);
                for (int y = 0; y < 3; y++) level.setBlock(BASE.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(BASE.offset(x, 4, z), Blocks.STONE.defaultBlockState(), 3);
            }
            bed(level, BASE);
            bed(level, BASE.east(4));
            level.setBlock(FURNACE, Blocks.FURNACE.defaultBlockState(), 3);
            furnace(server).setItem(0, new ItemStack(Items.RAW_IRON, 64));
            furnace(server).setItem(1, new ItemStack(Items.COAL, 8));
            furnace(server).setChanged();
            level.getGameRules().getRule(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE).set(100, server);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(true, server);
            level.setWeatherParameters(0, 10_000, true, true);
            level.setDayTime(22_000);
            level.updateSkyBrightness();
            first = ColonyTestSupport.player(h, "NightA", UUID.randomUUID(), BASE);
            second = ColonyTestSupport.player(h, "NightB", UUID.randomUUID(), BASE.east(4));
            ServerLevel nether = server.getLevel(Level.NETHER);
            require(nether != null, "Native Nether dimension must exist");
            nether.getChunkAt(BASE);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                nether.setBlock(BASE.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 3);
                for (int y = 0; y < 3; y++) nether.setBlock(BASE.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
            }
            second.teleportTo(nether, BASE.getX() + .5, BASE.getY(), BASE.getZ() + .5, 0, 0);
            require(second.serverLevel() == nether, "Second registered player must really move to the Nether");
            sleep(first, BASE);
            stage = "QUORUM";
        }

        void tickFixtureConnections() {
            // Embedded fixture connections are not in ServerConnectionListener.connections.
            // Invoke the CURRENT packet sink listener, which calls native ServerPlayer.doTick
            // and Player.tick (including its real sleep timer). Do not touch sleepCounter.
            // Test-only Post timing is after the production controller, unlike real network
            // ticking just before it; reaching deep sleep can therefore be observed one tick later.
            int tick = server.getTickCount();
            require(lastConnectionTick != tick, "Fixture listener must not tick twice per server tick");
            lastConnectionTick = tick;
            for (ServerPlayer player : new ServerPlayer[]{first, second}) {
                if (player == null || server.getPlayerList().getPlayer(player.getUUID()) != player) continue;
                require(!server.getConnection().getConnections().contains(player.connection.getConnection()),
                        "Fixture connection entered native listener list; remove manual tick to prevent duplication");
                player.connection.tick();
            }
        }

        void tick() throws Exception {
            long game = server.overworld().getGameTime();
            long day = server.overworld().getDayTime();
            int work = work(server);
            var inventory = furnace(server);
            require(inventory.getItem(0).is(Items.RAW_IRON) && inventory.getItem(0).getCount()
                    + inventory.getItem(2).getCount() == 64
                    && (inventory.getItem(2).isEmpty() || inventory.getItem(2).is(Items.IRON_INGOT)),
                    "Exactly 64 original iron units must remain in furnace input plus output");
            int rain = server.getWorldData().overworldData().getRainTime();
            int thunder = server.getWorldData().overworldData().getThunderTime();
            if (previousGame >= 0) {
                long delta = game - previousGame;
                require(delta == 0 || delta == 1, "Real server callback may advance at most one physical tick");
                require(day - previousDay == delta, "Sleep must never jump sky time instantly");
                require(work - previousWork == delta, "Each actual tick must execute exactly one furnace work tick");
                // GameTestServer.initServer resets weather on every boot. The deliberate
                // storm belongs to fresh test/seed fixtures, not the restart weather oracle.
                if (!mode.equals("verify")) require(previousRain - rain == delta && previousThunder - thunder == delta,
                        "Weather must count actual ticks, never clear early on sleep or advance while frozen");
            }
            // A newly forced fixture chunk first has to become block-ticking. Establish
            // the strict physical-work baseline only after real furnace work has begun.
            if (work >= 5 || previousGame >= 0) {
                previousGame = game; previousDay = day; previousWork = work;
                previousRain = rain; previousThunder = thunder;
            }
            require(RealmClockSavedData.get(server).snapshot().elapsedTicks() == game, "Calendar must follow actual world ticks");
            ticks++;
            var pending = NightSimulationSavedData.get(server).plan();
            switch (stage) {
                case "QUORUM" -> {
                    require(pending.isEmpty(), "One of two players cannot start global night simulation");
                    require(first.isSleeping(), "First player must remain in the actual bed while quorum is missing");
                    if (ticks < 180) break;
                    require(first.isSleepingLongEnough(), "Native player sleep timer must reach deep sleep");
                    require(second.serverLevel() == server.getLevel(Level.NETHER), "Awake Nether player must still count toward quorum");
                    RealmCore.LOGGER.info("REALMNIGHT_CROSS_DIMENSION_QUORUM_OK overworldDeep=1 netherAwake=1 game={}", game);
                    second.teleportTo(server.overworld(), BASE.getX() + 4.5, BASE.getY(), BASE.getZ() + .5, 0, 0);
                    sleep(second, BASE.east(4));
                    stage = "WAIT_PLAN"; ticks = 0;
                }
                case "WAIT_PLAN", "WAIT_CANCEL_PLAN", "WAIT_EXTERNAL_PLAN" -> {
                    if (pending.isEmpty()) { require(ticks < 160, "Native deep sleep did not establish a plan"); break; }
                    NightPlan plan = pending.get();
                    require(plan.participants().containsAll(List.of(first.getUUID(), second.getUUID())) && plan.participants().size() == 2,
                            "Plan must record both real sleepers");
                    require(first.isSleeping() && second.isSleeping(), "Taking over native sleep must not wake either player");
                    target = plan.targetGameTime();
                    if (mode.equals("seed")) {
                        if (restartControl().equals("external")) {
                            server.tickRateManager().setTickRate(20);
                            require(!NightSimulationSavedData.get(server).plan().orElseThrow().automatic(), "External API must transfer ownership");
                        } else require(plan.automatic(), "Automatic seed must preserve controller ownership");
                        ColonyTestSupport.logout(first); ColonyTestSupport.logout(second);
                        seedReady = true; active = null; h.succeed();
                    } else if (stage.equals("WAIT_CANCEL_PLAN")) {
                        long before = game;
                        require(server.getCommands().getDispatcher().execute("realm sleep cancel", first.createCommandSourceStack()) == 1,
                                "Actual participant must be able to cancel");
                        require(NightSimulationSavedData.get(server).plan().isEmpty() && server.overworld().getGameTime() == before,
                                "Cancel must clear intent without refunding time");
                        require(!first.isSleeping() && !second.isSleeping(), "Cancel must release sleepers");
                        RealmCore.LOGGER.info("REALMNIGHT_CANCEL_TEST_OK game={}", game);
                        newNight("WAIT_EXTERNAL_PLAN");
                    } else if (stage.equals("WAIT_EXTERNAL_PLAN")) {
                        server.tickRateManager().setTickRate(10);
                        require(!NightSimulationSavedData.get(server).plan().orElseThrow().automatic(), "External rate API must yield automatic control");
                        server.tickRateManager().requestGameToSprint(30);
                        stage = "EXTERNAL"; ticks = 0;
                    } else {
                        server.getCommands().getDispatcher().execute("tick freeze", server.createCommandSourceStack());
                        frozenGame = game; frozenWork = work; stage = "FROZEN"; ticks = 0;
                    }
                }
                case "FROZEN" -> {
                    require(game == frozenGame && work == frozenWork, "Freeze must preserve world and furnace");
                    require(pending.orElseThrow().automatic() && first.isSleeping() && second.isSleeping(), "Freeze must preserve automatic night and beds");
                    if (ticks < 40) break;
                    require(server.tickRateManager().stepGameIfPaused(17), "Frozen step request must succeed");
                    stage = "STEPS"; ticks = 0;
                }
                case "STEPS" -> {
                    require(first.isSleeping() && second.isSleeping(), "Stepped physical night must retain beds");
                    if (ticks < 17) break;
                    require(game - frozenGame == 17 && work - frozenWork == 17, "Step must execute exactly 17 real ticks");
                    frozenGame = game; frozenWork = work; stage = "REFROZEN"; ticks = 0;
                }
                case "REFROZEN" -> {
                    require(game == frozenGame && work == frozenWork, "Step budget must return to freeze");
                    if (ticks < 20) break;
                    server.tickRateManager().setFrozen(false);
                    stage = "DAWN";
                    RealmCore.LOGGER.info("REALMNIGHT_FREEZE_STEP_TEST_OK game={} stepped=17", game);
                }
                case "DAWN", "VERIFY" -> {
                    require(game <= target, "Night completion must be observed at exact target");
                    if (game < target) {
                        require(pending.isPresent(), "Plan must survive until target");
                        if (stage.equals("DAWN")) require(first.isSleeping() && second.isSleeping(), "Players must stay in bed until exact dawn");
                        else {
                            if (automaticRestart()) {
                                require(pending.orElseThrow().automatic() && server.tickRateManager().isSprinting(),
                                        "Offline automatic plan must resume remaining real simulation");
                                break;
                            }
                            require(!pending.orElseThrow().automatic(), "Restart must preserve surrendered speed ownership");
                            if (!verifySprinted) {
                                require(!server.tickRateManager().isSprinting(), "Restart must not automatically reclaim speed");
                                if (ticks >= 20) {
                                    server.tickRateManager().requestGameToSprint(Math.toIntExact(target - game + 31));
                                    verifySprinted = true;
                                }
                            } else require(server.tickRateManager().isSprinting(), "External sprint must continue to its own budget");
                        }
                        break;
                    }
                    require(pending.isEmpty() && day % 24_000 == 0, "Exact target must complete and clear night intent");
                    if (stage.equals("VERIFY")) {
                        if (automaticRestart()) {
                            require(!server.tickRateManager().isSprinting(), "Automatic resumed night must stop at original target");
                            RealmCore.LOGGER.info("REALMNIGHT_RESTART_VERIFY_OK game={} day={} furnaceWork={} control=automatic", game, day, work);
                            active = null; h.succeed();
                            break;
                        }
                        require(verifySprinted && server.tickRateManager().isSprinting(), "Night completion must not stop external excess sprint budget");
                        stage = "VERIFY_TAIL"; ticks = 0;
                    } else {
                        require(!first.isSleeping() && !second.isSleeping(), "Dawn must wake actual sleepers");
                        require(!server.tickRateManager().isSprinting(), "Owned sprint must stop without an extra tick");
                        require(server.overworld().isRaining() && rain > 0 && thunder > 0, "Finishing sleep must preserve the still-running storm");
                        RealmCore.LOGGER.info("REALMNIGHT_WEATHER_REAL_TICKS_OK rain={} thunder={}", rain, thunder);
                        RealmCore.LOGGER.info("REALMNIGHT_EXACT_DAWN_TEST_OK game={} day={} furnaceWork={}", game, day, work);
                        newNight("WAIT_CANCEL_PLAN");
                    }
                }
                case "VERIFY_TAIL" -> {
                    require(pending.isEmpty(), "Completed night must not replay or recreate its plan");
                    require(server.tickRateManager().isSprinting(), "External extra budget must survive night completion");
                    if (ticks < 20) break;
                    require(game == target + 20, "External sprint must physically execute the additional ticks");
                    RealmCore.LOGGER.info("REALMNIGHT_RESTART_VERIFY_OK game={} day={} furnaceWork={} externalExtraTicks=20", game, day, work);
                    active = null; h.succeed();
                }
                case "EXTERNAL" -> {
                    require(pending.isPresent() && !pending.orElseThrow().automatic(), "External API ownership must remain durable");
                    if (ticks == 5) server.tickRateManager().stopSprinting();
                    if (ticks <= 5) break;
                    require(!server.tickRateManager().isSprinting(), "Controller must not replace an externally stopped sprint");
                    if (ticks < 40) break;
                    server.getCommands().getDispatcher().execute("realm sleep cancel", first.createCommandSourceStack());
                    require(NightSimulationSavedData.get(server).plan().isEmpty(), "Final cancellation must clear night");
                    server.tickRateManager().setTickRate(20);
                    ColonyTestSupport.logout(first); ColonyTestSupport.logout(second);
                    RealmCore.LOGGER.info("REALMNIGHT_TEST_OK game={} furnaceWork={} actualBeds=2", game, work);
                    active = null; h.succeed();
                }
                default -> throw new IllegalStateException(stage);
            }
        }

        void newNight(String nextStage) {
            server.overworld().setDayTime(22_000);
            server.overworld().updateSkyBrightness();
            previousDay = 22_000; // Explicit fixture setup, never part of a simulated night.
            sleep(first, BASE); sleep(second, BASE.east(4));
            stage = nextStage; ticks = 0;
        }
    }

    private static void bed(ServerLevel level, BlockPos foot) {
        var state = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        level.setBlock(foot, state.setValue(BedBlock.PART, BedPart.FOOT), 2);
        level.setBlock(foot.south(), state.setValue(BedBlock.PART, BedPart.HEAD), 3);
    }
    private static void sleep(ServerPlayer player, BlockPos foot) {
        player.setPos(foot.getX() + .5, foot.getY(), foot.getZ() + .5);
        var result = player.startSleepInBed(foot);
        require(result.left().isEmpty() && player.isSleeping(), "Native bed entry rejected: " + result);
    }
    private static AbstractFurnaceBlockEntity furnace(MinecraftServer server) {
        server.overworld().getChunkAt(FURNACE);
        require(server.overworld().getBlockEntity(FURNACE) instanceof AbstractFurnaceBlockEntity, "Original furnace missing");
        return (AbstractFurnaceBlockEntity) server.overworld().getBlockEntity(FURNACE);
    }
    private static int work(MinecraftServer server) {
        var furnace = furnace(server);
        return furnace.getItem(2).getCount() * 200 + furnace.saveWithoutMetadata(server.registryAccess()).getInt("CookTime");
    }
    private static Properties readMarker() throws Exception {
        Properties result = new Properties();
        try (var input = Files.newInputStream(marker())) { result.load(input); }
        return result;
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
