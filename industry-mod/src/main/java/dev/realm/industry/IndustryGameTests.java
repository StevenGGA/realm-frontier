package dev.realm.industry;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.Services;
import net.minecraft.server.players.GameProfileCache;
import dev.realm.industry.colony.ColonyRegistry;
import dev.realm.industry.colony.ColonyWorkshop;
import dev.realm.industry.colony.OperatorWorkshop;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.GameType;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import java.util.Properties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

/** Integration tests use Create's genuine source/network; no worker is mocked or fabricated. */
@GameTestHolder(RealmIndustry.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = RealmIndustry.MOD_ID)
public final class IndustryGameTests {
    private static final BlockPos PRESS = new BlockPos(3, 2, 3);

    /** Vanilla's GameTestServer has no profile cache; MineColonies requires one to load saved permissions. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void initializeOfflineTestProfileCache(ServerAboutToStartEvent event) {
        if (!(event.getServer() instanceof GameTestServer server) || server.getProfileCache() != null) return;
        try {
            var field = MinecraftServer.class.getDeclaredField("services");
            field.setAccessible(true);
            Services old = (Services) field.get(server);
            GameProfileCache cache = new GameProfileCache((names, callback) -> {},
                Path.of("industry-test-usercache.json").toFile());
            cache.setExecutor(server);
            field.set(server, new Services(old.sessionService(), old.servicesKeySet(), old.profileRepository(), cache));
            RealmIndustry.LOGGER.info("RESTART_HARNESS initialized offline profile cache for GameTestServer only");
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot initialize GameTestServer profile cache", exception);
        }
    }

    @GameTest(template = "empty", batch = "real_citizen", timeoutTicks = 1600)
    public static void realAssignedCitizenWalksWorksPausesAndReloads(GameTestHelper helper) {
        if (!System.getProperty("realmindustry.restartPhase", "").isEmpty()) { helper.succeed(); return; }
        runCitizenFixture(helper, false);
    }

    @GameTest(template = "empty", batch = "restart_probe", timeoutTicks = 2000)
    public static void optionalFullProcessRestartProbe(GameTestHelper helper) {
        String phase = System.getProperty("realmindustry.restartPhase", "");
        if ("seed".equals(phase)) runCitizenFixture(helper, true);
        else if ("verify".equals(phase)) verifyRestart(helper);
        else helper.succeed(); // Explicit opt-in; this no-op is not restart acceptance evidence.
    }

    private static void runCitizenFixture(GameTestHelper helper, boolean restartSeed) {
        // GameTestInfo.succeed discards entities inside its template; the restart fixture must survive outside it.
        BlockPos offset = restartSeed ? new BlockPos(64, 0, 64) : BlockPos.ZERO;
        BlockPos station = PRESS.offset(offset);
        if (restartSeed) {
            BlockPos absolute = helper.absolutePos(station);
            for (int x = (absolute.getX() >> 4) - 1; x <= (absolute.getX() >> 4) + 1; x++)
                for (int z = (absolute.getZ() >> 4) - 1; z <= (absolute.getZ() >> 4) + 1; z++) {
                    helper.getLevel().setChunkForced(x, z, true);
                    helper.getLevel().getChunk(x, z);
                }
        }
        helper.setDayTime(6000);
        helper.getLevel().setWeatherParameters(6000, 0, false, false);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++)
            helper.setBlock(new BlockPos(x, 1, z).offset(offset), Blocks.SMOOTH_STONE);
        StampingPressBlockEntity press = setup(helper, true, station);
        // A test client owns the colony. The worker itself is a genuine MineColonies EntityCitizen.
        ServerPlayer owner = testOwner(helper);
        BlockPos ownerPos = helper.absolutePos(station.east());
        owner.setPos(ownerPos.getX() + .5, ownerPos.getY(), ownerPos.getZ() + .5);
        BlockPos hutPos = new BlockPos(8, 2, 6).offset(offset);
        IColony colony = IColonyManager.getInstance().createColony(helper.getLevel(), helper.absolutePos(hutPos),
            owner, "Industry integration test", "Medieval Oak");
        helper.assertTrue(colony != null, "MineColonies did not create test colony");
        helper.setBlock(hutPos, ColonyRegistry.WORKSHOP_HUT.get());
        OperatorWorkshop workshop = ColonyWorkshop.initialize(helper.getLevel(), helper.absolutePos(hutPos), colony);
        ICitizenData citizen = colony.getCitizenManager().createAndRegisterCivilianData();
        colony.getCitizenManager().spawnOrCreateCitizen(citizen, helper.getLevel(), helper.absolutePos(new BlockPos(12, 2, 12).offset(offset)));
        helper.assertTrue(citizen.getEntity().isPresent(), "Real MineColonies citizen did not spawn");
        helper.assertTrue(citizen.getEntity().get().distanceToSqr(helper.absolutePos(station).getCenter()) > 6.25,
            "Worker must begin away from the workstation");
        ColonyWorkshop.assign(workshop, citizen, press);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 3));
        press.insertIron(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(press.inputCount() == 3, "Colony owner could not insert material");
        int[] pausedProgress = new int[1];
        helper.onEachTick(() -> {
            if (helper.getTick() % 100 == 0) {
                StampingPressBlockEntity current = (StampingPressBlockEntity) helper.getBlockEntity(station);
                RealmIndustry.LOGGER.info("REAL_CITIZEN_TEST tick={} colony={} citizen={} pos={} press={}",
                    helper.getTick(), colony.getState(), citizen.getId(),
                    citizen.getEntity().map(e -> e.position().toString()).orElse("unloaded"), current.summary().getString());
            }
        });
        var sequence = helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue("working".equals(WorkerBinding.status(helper.getLevel(),
                helper.absolutePos(station), colony.getID(), citizen.getId())), "Waiting for genuine worker arrival"))
            .thenExecute(() -> helper.setBlock(station.west(), Blocks.AIR))
            .thenIdle(130)
            .thenExecute(() -> {
                helper.assertTrue(press.getSpeed() == 0 && press.inputCount() == 3 && press.outputCount() == 0,
                    "Assigned live worker produced without power");
                helper.assertTrue("working".equals(WorkerBinding.status(helper.getLevel(), helper.absolutePos(station),
                    colony.getID(), citizen.getId())), "No-power check lost its active worker");
                helper.setBlock(station.west(), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(CreativeMotorBlock.FACING, Direction.EAST));
            })
            .thenWaitUntil(() -> {
                StampingPressBlockEntity current = (StampingPressBlockEntity) helper.getBlockEntity(station);
                helper.assertTrue(current.outputCount() == 1 && current.progress() >= 20,
                    "Waiting for real assigned citizen to reach station and complete first batch: " + current.status());
                helper.assertTrue(Math.abs(current.getSpeed()) >= 16, "First batch lacked real power");
                helper.assertTrue("working".equals(WorkerBinding.status(helper.getLevel(), helper.absolutePos(station),
                    colony.getID(), citizen.getId())), "First batch lacked active real worker");
            })
            .thenExecute(() -> {
                press.setPaused(true);
                pausedProgress[0] = press.progress();
            })
            .thenIdle(110);
        if (restartSeed) {
            sequence.thenExecute(() -> {
                helper.assertTrue(press.inputCount() == 2 && press.outputCount() == 1 && press.progress() == pausedProgress[0],
                    "Seed changed during pause");
                Properties marker = new Properties();
                marker.setProperty("press", Long.toString(press.getBlockPos().asLong()));
                marker.setProperty("hut", Long.toString(workshop.getID().asLong()));
                marker.setProperty("colony", Integer.toString(colony.getID()));
                marker.setProperty("citizen", Integer.toString(citizen.getId()));
                marker.setProperty("progress", Integer.toString(press.progress()));
                marker.setProperty("owner", owner.getUUID().toString());
                marker.setProperty("phase", "seeded");
                storeMarker(marker);
                RealmIndustry.LOGGER.info("RESTART_SEED PASSED colony={} citizen={} press={} iron=2 blanks=1 progress={}; awaiting normal save and JVM exit",
                    colony.getID(), citizen.getId(), press.getBlockPos(), press.progress());
                cleanupOwner(colony, owner);
            }).thenSucceed();
            return;
        }
        sequence.thenExecute(() -> {
                helper.assertTrue(press.inputCount() == 2 && press.outputCount() == 1 && press.progress() == pausedProgress[0],
                    "Paused live-worker press changed inventory");
                CompoundTag saved = press.saveWithFullMetadata(helper.getLevel().registryAccess());
                BlockPos absolute = helper.absolutePos(station);
                BlockEntity loaded = BlockEntity.loadStatic(absolute, press.getBlockState(), saved,
                    helper.getLevel().registryAccess());
                helper.assertTrue(loaded instanceof StampingPressBlockEntity, "Reload failed");
                helper.getLevel().removeBlockEntity(absolute);
                helper.getLevel().setBlockEntity(loaded);
            })
            .thenIdle(110)
            .thenExecute(() -> {
                StampingPressBlockEntity reloaded = (StampingPressBlockEntity) helper.getBlockEntity(station);
                helper.assertTrue(reloaded.isPaused() && reloaded.inputCount() == 2 && reloaded.outputCount() == 1
                    && reloaded.progress() == pausedProgress[0], "Reload replayed a batch");
                helper.assertTrue(reloaded.colonyId() == colony.getID() && reloaded.citizenId() == citizen.getId(),
                    "Reload lost assignment");
                reloaded.setPaused(false);
            })
            .thenWaitUntil(() -> {
                StampingPressBlockEntity reloaded = (StampingPressBlockEntity) helper.getBlockEntity(station);
                helper.assertTrue(reloaded.inputCount() == 0 && reloaded.outputCount() == 3,
                    "Waiting for exactly three blanks after resume: " + reloaded.summary().getString());
            })
            .thenIdle(120)
            .thenExecute(() -> {
                StampingPressBlockEntity reloaded = (StampingPressBlockEntity) helper.getBlockEntity(station);
                helper.assertTrue(reloaded.inputCount() == 0 && reloaded.outputCount() == 3,
                    "Completion replay duplicated output");
                helper.destroyBlock(station);
                helper.assertTrue(citizen.getJob() == null && !workshop.getModule(ColonyRegistry.OPERATOR_WORK).hasAssignedCitizen(citizen),
                    "Breaking press left its real worker assigned");
                RealmIndustry.LOGGER.info("REAL_CITIZEN_TEST PASSED colony={} citizen={} three iron -> exactly three blanks; pause, NBT reload and worker release stable",
                    colony.getID(), citizen.getId());
                cleanupOwner(colony, owner);
            })
            .thenSucceed();
    }

    private static void verifyRestart(GameTestHelper helper) {
        Properties marker = new Properties();
        try (var stream = Files.newInputStream(Path.of("industry-restart.properties"))) { marker.load(stream); }
        catch (IOException exception) { throw new UncheckedIOException(exception); }
        helper.assertTrue("seeded".equals(marker.getProperty("phase")), "Run restart seed in a separate JVM first");
        BlockPos pressPos = BlockPos.of(Long.parseLong(marker.getProperty("press")));
        BlockPos hutPos = BlockPos.of(Long.parseLong(marker.getProperty("hut")));
        int colonyId = Integer.parseInt(marker.getProperty("colony"));
        int citizenId = Integer.parseInt(marker.getProperty("citizen"));
        int progress = Integer.parseInt(marker.getProperty("progress"));
        helper.setDayTime(6000);
        helper.getLevel().setWeatherParameters(6000, 0, false, false);
        // Load persisted chunks; never create a replacement job, citizen, hut or inventory in this phase.
        int chunkX = pressPos.getX() >> 4, chunkZ = pressPos.getZ() >> 4;
        for (int x = chunkX - 1; x <= chunkX + 1; x++) for (int z = chunkZ - 1; z <= chunkZ + 1; z++) {
            helper.getLevel().setChunkForced(x, z, true);
            helper.getLevel().getChunk(x, z);
        }
        IColony colony = IColonyManager.getInstance().getColonyByWorld(colonyId, helper.getLevel());
        helper.assertTrue(colony != null, "Saved colony missing after JVM restart");
        ICitizenData citizen = colony.getCitizenManager().getCivilian(citizenId);
        helper.assertTrue(citizen != null, "Saved citizen missing after JVM restart");
        helper.assertTrue(helper.getLevel().getBlockEntity(pressPos) instanceof StampingPressBlockEntity,
            "Saved press missing after JVM restart");
        StampingPressBlockEntity press = (StampingPressBlockEntity) helper.getLevel().getBlockEntity(pressPos);
        ServerPlayer owner = testOwner(helper, UUID.fromString(marker.getProperty("owner")));
        owner.setPos(pressPos.getX() + 1.5, pressPos.getY(), pressPos.getZ() + .5);
        colony.getPackageManager().addImportantColonyPlayer(owner);
        colony.getPackageManager().addCloseSubscriber(owner);
        helper.onEachTick(() -> {
            if (helper.getTick() % 100 == 0) RealmIndustry.LOGGER.info("RESTART_VERIFY tick={} colony={} job={} entity={} press={}",
                helper.getTick(), colony.getState(), citizen.getJob(), citizen.getEntity().isPresent(), press.summary().getString());
        });
        helper.startSequence().thenIdle(160).thenExecute(() -> {
            helper.assertTrue(press.isPaused() && press.inputCount() == 2 && press.outputCount() == 1 && press.progress() == progress,
                "Saved paused inventory/progress changed across JVM restart");
            helper.assertTrue(press.colonyId() == colonyId && press.citizenId() == citizenId, "Saved press binding missing");
            helper.assertTrue(colony.getServerBuildingManager().getBuilding(hutPos) instanceof OperatorWorkshop,
                "Real workshop did not reload");
            helper.assertTrue(citizen.getJob() instanceof dev.realm.industry.colony.PressOperatorJob,
                "Real job did not survive MineColonies building-load lifecycle");
            press.setPaused(false);
        }).thenWaitUntil(() -> {
            helper.assertTrue(press.inputCount() == 0 && press.outputCount() == 3,
                "Waiting for saved real citizen to finish after JVM restart: " + press.summary().getString());
        }).thenIdle(120).thenExecute(() -> {
            helper.assertTrue(press.inputCount() == 0 && press.outputCount() == 3, "Restart duplicated completed output");
            helper.assertTrue(citizen.getEntity().isPresent(), "Reloaded worker entity absent");
            marker.setProperty("phase", "verified");
            marker.setProperty("observedIron", "0");
            marker.setProperty("observedBlanks", "3");
            storeMarker(marker);
            RealmIndustry.LOGGER.info("RESTART_VERIFY PASSED colony={} citizen={} persisted real job resumed; total exactly three blanks from three iron",
                colonyId, citizenId);
            cleanupOwner(colony, owner);
            for (int x = chunkX - 1; x <= chunkX + 1; x++) for (int z = chunkZ - 1; z <= chunkZ + 1; z++)
                helper.getLevel().setChunkForced(x, z, false);
        }).thenSucceed();
    }

    private static void storeMarker(Properties marker) {
        try (var stream = Files.newOutputStream(Path.of("industry-restart.properties"))) {
            marker.store(stream, "Realm Industry full JVM restart integration fixture");
        } catch (IOException exception) { throw new UncheckedIOException(exception); }
    }

    private static void cleanupOwner(IColony colony, ServerPlayer owner) {
        colony.getPackageManager().removeCloseSubscriber(owner);
        colony.getPackageManager().removeImportantColonyPlayer(owner);
        owner.discard();
    }

    private static ServerPlayer testOwner(GameTestHelper helper) {
        return testOwner(helper, UUID.randomUUID());
    }

    private static ServerPlayer testOwner(GameTestHelper helper, UUID ownerId) {
        GameProfile profile = new GameProfile(ownerId, "industry-test-owner");
        if (helper.getLevel().getServer().getProfileCache() != null)
            helper.getLevel().getServer().getProfileCache().add(profile);
        ServerPlayer owner = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile,
            ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        // Only the test client's packet sink is stubbed. No real socket or unnegotiated mod packets are sent.
        owner.connection = new ServerGamePacketListenerImpl(helper.getLevel().getServer(), connection, owner,
            CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        owner.setGameMode(GameType.CREATIVE);
        helper.getLevel().addNewPlayer(owner);
        return owner;
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void poweredWithoutWorkerProducesNothing(GameTestHelper helper) {
        StampingPressBlockEntity press = setup(helper, true);
        seedInventory(helper, press, 2, 0, 0, false);
        helper.runAtTickTime(40, () -> helper.assertTrue(Math.abs(press.getSpeed()) >= 16,
            "Actual Create motor must supply power before negative worker test"));
        helper.runAtTickTime(250, () -> {
            helper.assertTrue(Math.abs(press.getSpeed()) >= 16, "Kinetic network lost power");
            helper.assertTrue(press.inputCount() == 2 && press.outputCount() == 0 && press.progress() == 0,
                "Powered press consumed material or produced without a worker");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 250)
    public static void unpoweredPressProducesNothing(GameTestHelper helper) {
        StampingPressBlockEntity press = setup(helper, false);
        seedInventory(helper, press, 2, 0, 0, false);
        helper.runAtTickTime(210, () -> {
            helper.assertTrue(press.getSpeed() == 0, "Unpowered press unexpectedly rotates");
            helper.assertTrue(press.inputCount() == 2 && press.outputCount() == 0,
                "Unpowered press changed inventory");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void pausedInventorySurvivesBlockEntityReloadWithoutReplay(GameTestHelper helper) {
        StampingPressBlockEntity original = setup(helper, true);
        // Seed a persisted partial batch and previously completed output, not a fictitious worker.
        seedInventory(helper, original, 2, 3, 99, true);
        helper.runAtTickTime(40, () -> {
            helper.assertTrue(Math.abs(original.getSpeed()) >= 16, "Reload fixture needs real power");
            helper.assertTrue(original.inputCount() == 2 && original.outputCount() == 3 && original.progress() == 99,
                "Pause changed inventory or partial progress");
            CompoundTag saved = original.saveWithFullMetadata(helper.getLevel().registryAccess());
            BlockPos absolute = helper.absolutePos(PRESS);
            BlockEntity loaded = BlockEntity.loadStatic(absolute, original.getBlockState(), saved,
                helper.getLevel().registryAccess());
            helper.assertTrue(loaded instanceof StampingPressBlockEntity, "Reload lost press type");
            helper.getLevel().removeBlockEntity(absolute);
            helper.getLevel().setBlockEntity(loaded);
        });
        helper.runAtTickTime(160, () -> {
            StampingPressBlockEntity reloaded = (StampingPressBlockEntity) helper.getBlockEntity(PRESS);
            helper.assertTrue(reloaded.isPaused() && reloaded.inputCount() == 2 && reloaded.outputCount() == 3
                && reloaded.progress() == 99, "Paused NBT reload duplicated or lost inventory/progress");
            reloaded.setPaused(false);
        });
        helper.runAtTickTime(270, () -> {
            StampingPressBlockEntity reloaded = (StampingPressBlockEntity) helper.getBlockEntity(PRESS);
            helper.assertTrue(reloaded.inputCount() == 2 && reloaded.outputCount() == 3 && reloaded.progress() == 0,
                "Unassigned resumed press replayed a batch");
            helper.succeed();
        });
    }

    private static StampingPressBlockEntity setup(GameTestHelper helper, boolean powered) {
        return setup(helper, powered, PRESS);
    }

    private static StampingPressBlockEntity setup(GameTestHelper helper, boolean powered, BlockPos station) {
        helper.setBlock(station, RealmIndustry.STAMPING_PRESS.get().defaultBlockState()
            .setValue(HorizontalKineticBlock.HORIZONTAL_FACING, Direction.EAST));
        if (powered) helper.setBlock(station.west(), AllBlocks.CREATIVE_MOTOR.getDefaultState()
            .setValue(CreativeMotorBlock.FACING, Direction.EAST));
        return (StampingPressBlockEntity) helper.getBlockEntity(station);
    }

    private static void seedInventory(GameTestHelper helper, StampingPressBlockEntity press,
                                       int iron, int blanks, int progress, boolean paused) {
        CompoundTag tag = press.saveWithFullMetadata(helper.getLevel().registryAccess());
        tag.putInt("Iron", iron);
        tag.putInt("Blanks", blanks);
        tag.putInt("Progress", progress);
        tag.putBoolean("Paused", paused);
        press.loadWithComponents(tag, helper.getLevel().registryAccess());
        press.setChanged();
    }
}
