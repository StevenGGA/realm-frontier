package com.steven.realmcore;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.ISchematicProvider;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.tileentities.AbstractTileEntityRack;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.modules.settings.BoolSetting;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.workorders.WorkOrderBuilding;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.fml.loading.FMLPaths;

/** Real upstream blueprints, zero citizens, survival item requests and asynchronous final feedback. */
@GameTestHolder("realmcoremanual")
@PrefixGameTestTemplate(false)
public final class ManualConstructionGameTests {
    private static final String PACK = "Medieval Oak";
    private static final String REJECTED = "验收未通过：";
    private static final String CHECKED = "检查完成：";
    private static final String FINISHED = "施工验收完成：";

    @GameTestGenerator
    public static Collection<TestFunction> tests() {
        String phase = System.getProperty("realmcore.manualPhase", "");
        if (phase.equals("seed") || phase.equals("verify")) {
            return List.of(new TestFunction("manual_restart", "manualconstructionrestart", "realmcoremanual:empty",
                    2400, 0, true, phase.equals("seed") ? ManualConstructionGameTests::restartSeed : ManualConstructionGameTests::restartVerify));
        }
        if (!phase.isEmpty() && !phase.equals("test")) return List.of();
        return List.of(
                new TestFunction("manual_construction", "zerocitizentownhall", "realmcoremanual:empty", 1600, 0, true, ManualConstructionGameTests::zeroCitizenTownHall),
                new TestFunction("manual_construction", "zerocitizenwarehouse", "realmcoremanual:empty", 1600, 0, true, ManualConstructionGameTests::zeroCitizenWarehouse),
                new TestFunction("manual_construction", "zerocitizenresidence", "realmcoremanual:empty", 1600, 0, true, ManualConstructionGameTests::zeroCitizenResidence));
    }

    public static void zeroCitizenTownHall(GameTestHelper h) {
        run(h, "fundamentals/townhall1.blueprint", Kind.TOWN_HALL);
    }

    public static void zeroCitizenWarehouse(GameTestHelper h) {
        run(h, "craftsmanship/storage/warehouse1.blueprint", Kind.WAREHOUSE);
    }

    public static void zeroCitizenResidence(GameTestHelper h) {
        run(h, "fundamentals/residence1.blueprint", Kind.RESIDENCE);
    }

    private static void run(GameTestHelper h, String path, Kind kind) {
        if (kind == Kind.TOWN_HALL) assertLedgerRecipe(h);
        var future = StructurePacks.getBlueprintFuture(PACK, path, h.getLevel().registryAccess());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(future.isDone(), "Waiting for the real upstream blueprint"))
                .thenExecute(() -> {
                    Blueprint blueprint = future.join();
                    h.assertTrue(blueprint != null && blueprint.getEntities().length == 0,
                            "Expected the real entity-free Medieval Oak blueprint " + path);
                    new Scenario(h, blueprint, path, kind).start();
                });
    }

    private enum Kind { TOWN_HALL, WAREHOUSE, RESIDENCE }

    private static void assertLedgerRecipe(GameTestHelper h) {
        var input = CraftingInput.of(3, 1, List.of(new ItemStack(Items.PAPER), new ItemStack(Items.STICK), new ItemStack(Items.CHARCOAL)));
        var match = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, h.getLevel());
        h.assertTrue(match.isPresent() && match.get().id().equals(ResourceLocation.parse("realmcore:construction_ledger")), "Survival ledger recipe must match actual recipe manager");
        var output = match.get().value().assemble(input, h.getLevel().registryAccess());
        h.assertTrue(output.is(RealmItems.CONSTRUCTION_LEDGER.get()) && output.getCount() == 1, "Recipe must produce exactly one usable ledger");
        var missing = CraftingInput.of(2, 1, List.of(new ItemStack(Items.PAPER), new ItemStack(Items.STICK)));
        h.assertTrue(!match.get().value().matches(missing, h.getLevel()), "Missing charcoal cannot craft the ledger");
    }

    private static void restartSeed(GameTestHelper h) {
        h.assertTrue(Files.notExists(restartMarker()), "Restart seed requires a new isolated world");
        String[] paths = {"fundamentals/townhall1.blueprint", "craftsmanship/storage/warehouse1.blueprint", "fundamentals/residence1.blueprint"};
        var futures = java.util.Arrays.stream(paths).map(path -> StructurePacks.getBlueprintFuture(PACK, path, h.getLevel().registryAccess())).toList();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(futures.stream().allMatch(java.util.concurrent.CompletableFuture::isDone), "Waiting for real restart blueprints"))
                .thenExecute(() -> {
                    List<Scenario> scenes = new ArrayList<>();
                    for (int i = 0; i < paths.length; i++) {
                        Scenario s = new Scenario(h, futures.get(i).join(), paths[i], Kind.values()[i]);
                        scenes.add(s);
                        s.monitorZeroCitizens();
                    }
                    h.startSequence().thenIdle(10).thenExecute(() -> {
                        for (Scenario s : scenes) {
                            s.assertUnfinished();
                            s.inventoryBefore = s.inventories();
                            s.request(s.owner, s.ownerMessages, true);
                        }
                    }).thenWaitUntil(() -> {
                        for (Scenario s : scenes) h.assertTrue(s.ownerMessages.stream().anyMatch(m -> m.startsWith(FINISHED)),
                                "Waiting for native completion before restart: " + s.path + " messages=" + s.ownerMessages);
                    }).thenIdle(40).thenExecute(() -> {
                        Properties state = new Properties();
                        state.setProperty("phase", "seeded");
                        state.setProperty("run", System.getProperty("realmcore.manualRun"));
                        state.setProperty("pid", Long.toString(ProcessHandle.current().pid()));
                        state.setProperty("count", Integer.toString(scenes.size()));
                        for (int i = 0; i < scenes.size(); i++) {
                            Scenario s = scenes.get(i);
                            s.assertInventory(); s.assertNativeRegistrations();
                            h.assertTrue(s.building.getBuildingLevel() == 1 && s.building.isBuilt(), "Seed building must really be complete");
                            String prefix = "building." + i + ".";
                            state.setProperty(prefix + "colony", Integer.toString(s.colony.getID()));
                            state.setProperty(prefix + "hut", Long.toString(s.hut.asLong()));
                            state.setProperty(prefix + "origin", Long.toString(s.origin.asLong()));
                            state.setProperty(prefix + "sizeX", Integer.toString(s.blueprint.getSizeX()));
                            state.setProperty(prefix + "sizeY", Integer.toString(s.blueprint.getSizeY()));
                            state.setProperty(prefix + "sizeZ", Integer.toString(s.blueprint.getSizeZ()));
                            state.setProperty(prefix + "path", s.path);
                            state.setProperty(prefix + "rotation", s.rotation.name());
                            state.setProperty(prefix + "inventory", inventoryDigest(s.inventories()));
                            savePositions(state, prefix + "rack", s.racks);
                            savePositions(state, prefix + "bed", s.beds);
                            savePlayer(state, prefix + "owner", s.owner);
                            savePlayer(state, prefix + "visitor", s.visitor);
                            s.stopped = true;
                            ColonyTestSupport.logout(s.visitor); ColonyTestSupport.logout(s.owner);
                        }
                        writeMarker(state);
                        RealmCore.LOGGER.info("MANUAL_CONSTRUCTION_SEED_OK run={} pid={} buildings=3 citizens=0 racks=12 beds=1", state.getProperty("run"), state.getProperty("pid"));
                    }).thenSucceed();
                });
    }

    private static void restartVerify(GameTestHelper h) {
        Properties state = readMarker();
        h.assertTrue("seeded".equals(state.getProperty("phase")) && System.getProperty("realmcore.manualRun").equals(state.getProperty("run"))
                        && Long.parseLong(state.getProperty("pid")) != ProcessHandle.current().pid()
                        && "3".equals(state.getProperty("count")), "Verify must load original seed world in a different JVM");
        for (int i = 0; i < 3; i++) {
            String prefix = "building." + i + ".";
            BlockPos origin = savedPos(state, prefix + "origin");
            BlockPos end = origin.offset(number(state, prefix + "sizeX") - 1, 0, number(state, prefix + "sizeZ") - 1);
            for (int x = origin.getX() >> 4; x <= end.getX() >> 4; x++) for (int z = origin.getZ() >> 4; z <= end.getZ() >> 4; z++) {
                h.getLevel().setChunkForced(x, z, true);
                h.getLevel().getChunk(x, z);
            }
        }
        h.runAfterDelay(20, () -> {
            List<ServerPlayer> players = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                String prefix = "building." + i + ".";
                IColony colony = IColonyManager.getInstance().getColonyByWorld(number(state, prefix + "colony"), h.getLevel());
                h.assertTrue(colony != null && colony.getCitizenManager().getCitizens().isEmpty()
                        && !colony.getSettings().getSetting(BuildingTownHall.MOVE_IN).getValue(), "Original zero-citizen colony setting must survive");
                BlockPos hut = savedPos(state, prefix + "hut");
                IBuilding building = colony.getServerBuildingManager().getBuilding(hut);
                h.assertTrue(building != null && building.getBuildingLevel() == 1 && building.isBuilt()
                        && PACK.equals(building.getStructurePack()) && state.getProperty(prefix + "path").equals(building.getBlueprintPath()),
                        "Original completed building and blueprint identity must survive");
                h.assertTrue(building.getRotationMirror().name().equals(state.getProperty(prefix + "rotation")), "Original rotated or mirrored placement must survive");
                UUID ownerId = UUID.fromString(state.getProperty(prefix + "owner.id"));
                h.assertTrue(ownerId.equals(colony.getPermissions().getOwner()), "Original owner changed");
                for (BlockPos pos : loadPositions(state, prefix + "rack")) h.assertTrue(building.getContainers().contains(pos)
                        && h.getLevel().getBlockEntity(pos) instanceof AbstractTileEntityRack, "Original rack registration must persist");
                List<BlockPos> beds = loadPositions(state, prefix + "bed");
                if (!beds.isEmpty()) {
                    var registered = building.getModule(BuildingModules.BED).getRegisteredBlocks();
                    h.assertTrue(registered.size() == beds.size() && registered.containsAll(beds), "Original bed registration must persist exactly once");
                }
                h.assertTrue(colony.getWorkManager().getWorkOrders().values().stream().noneMatch(o -> hut.equals(o.getLocation())), "Completed native order must not reappear");
                ServerPlayer owner = loadPlayer(h, state, prefix + "owner");
                ServerPlayer visitor = loadPlayer(h, state, prefix + "visitor");
                players.add(owner); players.add(visitor);
                List<BlockPos> positions = new ArrayList<>();
                BlockPos origin = savedPos(state, prefix + "origin");
                for (int y = 0; y < number(state, prefix + "sizeY"); y++) for (int z = 0; z < number(state, prefix + "sizeZ"); z++)
                    for (int x = 0; x < number(state, prefix + "sizeX"); x++) positions.add(origin.offset(x, y, z));
                String digest = inventoryDigest(inventories(h, positions, List.of(owner, visitor)));
                h.assertTrue(state.getProperty(prefix + "inventory").equals(digest), "Building and player inventory changed over real JVM restart");
                List<String> messages = new ArrayList<>(); capture(owner, messages);
                h.assertTrue(!ManualConstruction.request(owner, hut, true) && messages.stream().anyMatch(m -> m.startsWith(REJECTED)),
                        "Original finished building must reject replay after restart");
                h.assertTrue(building.getBuildingLevel() == 1 && digest.equals(inventoryDigest(inventories(h, positions, List.of(owner, visitor)))),
                        "Replay rejection changed original level or stock");
            }
            for (ServerPlayer player : players) ColonyTestSupport.logout(player);
            state.setProperty("phase", "verified"); state.setProperty("verifyPid", Long.toString(ProcessHandle.current().pid()));
            writeMarker(state);
            RealmCore.LOGGER.info("MANUAL_CONSTRUCTION_VERIFY_OK run={} pid={} seedPid={} buildings=3 citizens=0 racks=12 beds=1 inventory=unchanged",
                    state.getProperty("run"), state.getProperty("verifyPid"), state.getProperty("pid"));
            h.succeed();
        });
    }

    private static void savePlayer(Properties p, String prefix, ServerPlayer player) {
        p.setProperty(prefix + ".id", player.getUUID().toString());
        p.setProperty(prefix + ".name", player.getGameProfile().getName());
        p.setProperty(prefix + ".position", Long.toString(player.blockPosition().asLong()));
    }
    private static ServerPlayer loadPlayer(GameTestHelper h, Properties p, String prefix) {
        return ColonyTestSupport.player(h, p.getProperty(prefix + ".name"), UUID.fromString(p.getProperty(prefix + ".id")), savedPos(p, prefix + ".position").west(2));
    }
    private static void savePositions(Properties p, String prefix, List<BlockPos> positions) {
        p.setProperty(prefix + ".count", Integer.toString(positions.size()));
        for (int i = 0; i < positions.size(); i++) p.setProperty(prefix + "." + i, Long.toString(positions.get(i).asLong()));
    }
    private static List<BlockPos> loadPositions(Properties p, String prefix) {
        List<BlockPos> positions = new ArrayList<>();
        for (int i = 0; i < number(p, prefix + ".count"); i++) positions.add(savedPos(p, prefix + "." + i));
        return positions;
    }
    private static int number(Properties p, String key) { return Integer.parseInt(p.getProperty(key)); }
    private static BlockPos savedPos(Properties p, String key) { return BlockPos.of(Long.parseLong(p.getProperty(key))); }
    private static String inventoryDigest(Map<String, String> inventory) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(inventory.toString().getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static Path restartMarker() { return FMLPaths.GAMEDIR.get().resolve("manual-construction-state.properties"); }
    private static Properties readMarker() {
        try (var in = Files.newInputStream(restartMarker())) { Properties p = new Properties(); p.load(in); return p; }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private static void writeMarker(Properties p) {
        try (var out = Files.newOutputStream(restartMarker())) { p.store(out, "Observed manual-construction expectations, never restoration data"); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static final class Scenario {
        final GameTestHelper h;
        final Blueprint blueprint;
        final String path;
        final Kind kind;
        final RotationMirror rotation;
        final BlockPos hut;
        final BlockPos origin;
        final IColony colony;
        final IBuilding building;
        final ServerPlayer owner;
        final ServerPlayer visitor;
        final List<String> ownerMessages = new ArrayList<>();
        final List<String> visitorMessages = new ArrayList<>();
        final List<BlockPos> racks = new ArrayList<>();
        final List<BlockPos> beds = new ArrayList<>();
        final List<BlockPos> positions = new ArrayList<>();
        final Map<BlockPos, BlockState> expected = new LinkedHashMap<>();
        final BlockPos missing;
        final BlockPos facing;
        final BlockPos materialEntity;
        CompoundTag materialData;
        WorkOrderBuilding conflictingOrder;
        BlockPos perimeterPlant;
        BlockState perimeterGroundBefore;
        Map<String, String> inventoryBefore;
        int messageStart;
        List<String> requestedMessages;
        boolean stopped;

        Scenario(GameTestHelper h, Blueprint blueprint, String path, Kind kind) {
            this.h = h;
            this.blueprint = blueprint;
            this.path = path;
            this.kind = kind;
            rotation = switch (kind) { case TOWN_HALL -> RotationMirror.NONE; case WAREHOUSE -> RotationMirror.R90; case RESIDENCE -> RotationMirror.MIR_R90; };
            BlockPos hall = ColonyTestSupport.freeHall(h);
            owner = ColonyTestSupport.player(h, "mc" + UUID.randomUUID().toString().substring(0, 8), UUID.randomUUID(), hall);
            colony = ColonyTestSupport.createNativeColony(h, owner, hall);
            // Native owner setting prevents migration; no worker is created or silently deleted by this fixture.
            colony.getSettings().updateSetting(BuildingTownHall.MOVE_IN, new BoolSetting(false), owner);
            h.assertTrue(!colony.getSettings().getSetting(BuildingTownHall.MOVE_IN).getValue(), "Native move-in setting must be disabled");
            hut = kind == Kind.TOWN_HALL ? hall : hall.east(32);
            blueprint.setRotationMirror(rotation, h.getLevel());
            origin = hut.subtract(blueprint.getPrimaryBlockOffset());
            BlockState hutState = blueprint.getBlockState(blueprint.getPrimaryBlockOffset());
            h.assertTrue(hutState.getBlock() instanceof AbstractBlockHut<?>, "Blueprint anchor must be a real native hut");
            h.getLevel().getChunkAt(hut);
            h.getLevel().setBlock(hut, hutState, 2);
            var tile = (AbstractTileEntityColonyBuilding) h.getLevel().getBlockEntity(hut);
            tile.setPackName(PACK);
            tile.setBlueprintPath(path);
            tile.setRotationMirror(rotation);
            if (kind != Kind.TOWN_HALL) {
                ((AbstractBlockHut<?>) hutState.getBlock()).setPlacedBy(h.getLevel(), hut, hutState, owner, new ItemStack(hutState.getBlock()));
            }
            building = colony.getServerBuildingManager().getBuilding(hut);
            h.assertTrue(building != null, "Native hut placement must register the requested building");
            var schematic = (ISchematicProvider) building;
            schematic.setStructurePack(PACK);
            schematic.setBlueprintPath(path);
            schematic.setRotationMirror(rotation);
            prepareBlocks();
            assertUnfinished();
            h.assertTrue(expected.values().stream().anyMatch(s -> BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("domum_ornamentum")),
                    "Fixture must contain real Domum Ornamentum blocks");
            missing = expected.entrySet().stream().filter(e -> !e.getKey().equals(hut) && e.getValue().is(Blocks.OAK_PLANKS))
                    .map(Map.Entry::getKey).findFirst().orElseThrow(() -> new IllegalStateException("Expected a real oak plank in " + path));
            facing = expected.entrySet().stream().filter(e -> !e.getKey().equals(hut)
                            && e.getValue().hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                            && e.getValue().getBlock() instanceof net.minecraft.world.level.block.StairBlock)
                    .map(Map.Entry::getKey).findFirst().orElseThrow(() -> new IllegalStateException("Expected directional stairs in " + path));
            materialEntity = expected.entrySet().stream().filter(e -> BuiltInRegistries.BLOCK.getKey(e.getValue().getBlock()).getNamespace().equals("domum_ornamentum")
                    && h.getLevel().getBlockEntity(e.getKey()) != null).map(Map.Entry::getKey).findFirst().orElseThrow();
            visitor = ColonyTestSupport.player(h, "mv" + UUID.randomUUID().toString().substring(0, 8), UUID.randomUUID(), hut);
            standNearHut(owner);
            standNearHut(visitor);
            capture(owner, ownerMessages);
            capture(visitor, visitorMessages);
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RealmItems.CONSTRUCTION_LEDGER.get()));
            visitor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RealmItems.CONSTRUCTION_LEDGER.get()));
            h.assertTrue(owner.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !owner.hasPermissions(2)
                            && !visitor.hasPermissions(2), "Construction must use real registered non-OP survival players");
            // Existing stock belongs to the building; neither check nor completion may consume or replace it.
            h.assertTrue(tile.getInventory().insertItem(0, new ItemStack(Items.IRON_INGOT, 11), false).isEmpty(), "Could not place inventory conservation sentinel");
            inventoryBefore = inventories();
        }

        void prepareBlocks() {
            int tagged = 0;
            BlockPos end = origin.offset(blueprint.getSizeX() - 1, blueprint.getSizeY() - 1, blueprint.getSizeZ() - 1);
            for (int cx = origin.getX() >> 4; cx <= end.getX() >> 4; cx++) for (int cz = origin.getZ() >> 4; cz <= end.getZ() >> 4; cz++) {
                h.getLevel().setChunkForced(cx, cz, true);
                h.getLevel().getChunk(cx, cz);
            }
            for (int y = 0; y < blueprint.getSizeY(); y++) for (int z = 0; z < blueprint.getSizeZ(); z++) for (int x = 0; x < blueprint.getSizeX(); x++) {
                BlockPos local = new BlockPos(x, y, z);
                BlockPos pos = origin.offset(local);
                positions.add(pos);
                BlockState state = blueprint.getBlockState(local);
                String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
                if (id.equals("blocksolidsubstitution")) state = Blocks.STONE.defaultBlockState();
                else if (id.equals("blocksubstitution")) state = Blocks.AIR.defaultBlockState();
                expected.put(pos, state);
                if (pos.equals(hut)) continue; // Never load the hut blueprintDataProvider tag: it would upgrade the fixture.
                h.getLevel().setBlock(pos, state, 2);
                CompoundTag tag = blueprint.getTileEntityData(origin, local);
                var entity = h.getLevel().getBlockEntity(pos);
                if (tag != null && entity != null) {
                    entity.loadWithComponents(tag.copy(), h.getLevel().registryAccess());
                    entity.setChanged();
                    tagged++;
                }
                if (entity instanceof AbstractTileEntityRack) racks.add(pos);
                if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD) beds.add(pos);
            }
            h.assertTrue(tagged > 0, "Real blueprint block entities and DO materials must be loaded");
            if (kind == Kind.WAREHOUSE) h.assertTrue(racks.size() == 12, "Pinned warehouse blueprint must contain twelve native racks");
            if (kind == Kind.RESIDENCE) h.assertTrue(!beds.isEmpty(), "Pinned residence must contain an actual bed");
        }

        void start() {
            monitorZeroCitizens();
            GameTestSequence seq = h.startSequence().thenIdle(10).thenExecute(() -> {
                assertUnfinished();
                inventoryBefore = inventories();
                h.getLevel().setBlock(missing, Blocks.AIR.defaultBlockState(), 2);
                request(owner, ownerMessages, true);
            });
            await(seq, ownerMessages, REJECTED).thenExecute(() -> {
                assertUnfinished(); assertInventory();
                h.assertTrue(h.getLevel().getBlockState(missing).isAir(), "Rejected finish must not fill the missing block");
                h.getLevel().setBlock(missing, expected.get(missing), 2);
                h.getLevel().setBlock(facing, expected.get(facing).rotate(Rotation.CLOCKWISE_90), 2);
                request(owner, ownerMessages, true);
            });
            await(seq, ownerMessages, REJECTED).thenExecute(() -> {
                assertUnfinished(); assertInventory();
                h.assertTrue(h.getLevel().getBlockState(facing).getValue(BlockStateProperties.HORIZONTAL_FACING)
                                == expected.get(facing).rotate(Rotation.CLOCKWISE_90).getValue(BlockStateProperties.HORIZONTAL_FACING),
                        "Rejected finish must not repair a wrong orientation");
                h.getLevel().setBlock(facing, expected.get(facing), 2);
                materialData = h.getLevel().getBlockEntity(materialEntity).saveWithFullMetadata(h.getLevel().registryAccess());
                h.getLevel().removeBlockEntity(materialEntity);
                request(owner, ownerMessages, true);
            });
            await(seq, ownerMessages, REJECTED).thenExecute(() -> {
                assertUnfinished(); assertInventory();
                h.assertTrue(h.getLevel().getChunkAt(materialEntity).getBlockEntity(materialEntity,
                        net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK) == null, "Inspection must not repair missing material data");
                h.getLevel().setBlock(materialEntity, Blocks.AIR.defaultBlockState(), 2);
                h.getLevel().setBlock(materialEntity, expected.get(materialEntity), 2);
                h.getLevel().getBlockEntity(materialEntity).loadWithComponents(materialData, h.getLevel().registryAccess());
                h.getLevel().getBlockEntity(materialEntity).setChanged();
                request(visitor, visitorMessages, true);
            });
            await(seq, visitorMessages, REJECTED).thenExecute(() -> {
                assertUnfinished(); assertInventory();
                conflictingOrder = WorkOrderBuilding.create(WorkOrderType.BUILD, building);
                conflictingOrder.setColony(colony);
                conflictingOrder.setBlueprint(blueprint, h.getLevel());
                colony.getWorkManager().addWorkOrder(conflictingOrder, false);
                h.assertTrue(colony.getWorkManager().getWorkOrders().get(conflictingOrder.getID()) == conflictingOrder, "Conflict fixture must register a real native order");
                request(owner, ownerMessages, true);
            });
            await(seq, ownerMessages, REJECTED).thenExecute(() -> {
                assertUnfinished(); assertInventory();
                h.assertTrue(ownerMessages.subList(messageStart, ownerMessages.size()).stream().anyMatch(m -> m.contains("已有原生施工订单")), "Existing native order must be the explicit rejection reason");
                h.assertTrue(colony.getWorkManager().getWorkOrders().get(conflictingOrder.getID()) == conflictingOrder, "Manual rejection must not remove the original construction order");
                colony.getWorkManager().removeWorkOrder(conflictingOrder);
                var corners = building.getCorners();
                perimeterPlant = new BlockPos(Math.min(corners.getA().getX() - 1, corners.getB().getX() + 1), Math.max(corners.getA().getY(), corners.getB().getY()),
                        Math.min(corners.getA().getZ() - 1, corners.getB().getZ() + 1));
                h.assertTrue(h.getLevel().getBlockState(perimeterPlant).isAir(), "Perimeter fixture requires free space outside the blueprint");
                perimeterGroundBefore = h.getLevel().getBlockState(perimeterPlant.below());
                h.getLevel().setBlock(perimeterPlant.below(), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                h.getLevel().setBlock(perimeterPlant, Blocks.SHORT_GRASS.defaultBlockState(), 2);
                h.assertTrue(perimeterPlant.equals(com.minecolonies.core.entity.ai.workers.util.ConstructionTapeHelper.firstValidPosition(
                        perimeterPlant, h.getLevel(), Math.abs(corners.getA().getY() - corners.getB().getY()))), "Grass must occupy an actual native construction tape target");
                request(owner, ownerMessages, true);
            });
            await(seq, ownerMessages, REJECTED).thenExecute(() -> {
                assertUnfinished(); assertInventory();
                h.assertTrue(ownerMessages.subList(messageStart, ownerMessages.size()).stream().anyMatch(m -> m.contains("外圈植物"))
                        && h.getLevel().getBlockState(perimeterPlant).is(Blocks.SHORT_GRASS), "Native tape must not silently replace the perimeter grass");
                h.getLevel().setBlock(perimeterPlant, com.minecolonies.api.blocks.ModBlocks.blockConstructionTape.defaultBlockState(), 2);
                request(owner, ownerMessages, true);
            });
            await(seq, ownerMessages, REJECTED).thenExecute(() -> {
                assertUnfinished(); assertInventory();
                h.assertTrue(ownerMessages.subList(messageStart, ownerMessages.size()).stream().anyMatch(m -> m.contains("外圈已有胶带"))
                        && h.getLevel().getBlockState(perimeterPlant).is(com.minecolonies.api.blocks.ModBlocks.blockConstructionTape), "Another site's tape must not be silently removed");
                h.getLevel().setBlock(perimeterPlant, Blocks.AIR.defaultBlockState(), 2);
                h.getLevel().setBlock(perimeterPlant.below(), perimeterGroundBefore, 2);
                request(owner, ownerMessages, false);
            });
            await(seq, ownerMessages, CHECKED).thenExecute(() -> {
                assertUnfinished(); assertInventory();
                request(owner, ownerMessages, true);
            });
            await(seq, ownerMessages, FINISHED).thenExecute(() -> {
                h.assertTrue(building.getBuildingLevel() == 1 && building.isBuilt(), "Production completion must finish native level 1");
                assertInventory(); assertNativeRegistrations();
                request(owner, ownerMessages, true);
            });
            await(seq, ownerMessages, REJECTED).thenIdle(20).thenExecute(() -> {
                h.assertTrue(building.getBuildingLevel() == 1 && building.isBuilt(), "Duplicate finish must not upgrade again");
                assertInventory(); assertNativeRegistrations();
                h.assertTrue(colony.getCitizenManager().getCitizens().isEmpty(), "Completion must require zero native citizens");
                stopped = true;
                RealmCore.LOGGER.info("MANUAL_CONSTRUCTION_ZERO_NPC_OK path={} colony={} hut={} rotation={} level={} racks={} beds={}",
                        path, colony.getID(), hut, rotation, building.getBuildingLevel(), racks.size(), beds.size());
                ColonyTestSupport.logout(visitor);
                ColonyTestSupport.logout(owner);
            }).thenSucceed();
        }

        GameTestSequence await(GameTestSequence seq, List<String> messages, String prefix) {
            return seq.thenWaitUntil(() -> {
                        h.assertTrue(requestedMessages == messages && messageStart <= messages.size(), "Construction feedback request/list mismatch");
                        h.assertTrue(messages.subList(messageStart, messages.size()).stream().anyMatch(s ->
                                s.startsWith(REJECTED) || s.startsWith(CHECKED) || s.startsWith(FINISHED)), "Waiting for final construction feedback " + prefix + " messages=" + messages);
                    }).thenExecute(() -> h.assertTrue(messages.subList(messageStart, messages.size()).stream().anyMatch(s -> s.startsWith(prefix)),
                            "Unexpected construction feedback, expected=" + prefix + " path=" + path + " messages=" + messages.subList(messageStart, messages.size())))
                    .thenIdle(21); // Respect the real service's per-player request cooldown.
        }

        void request(ServerPlayer player, List<String> messages, boolean finish) {
            standNearHut(player);
            player.setShiftKeyDown(finish);
            h.assertTrue(player.getMainHandItem().is(RealmItems.CONSTRUCTION_LEDGER.get()) && player.getMainHandItem().getCount() == 1,
                    "The reusable ledger must not be consumed by an earlier request");
            messageStart = messages.size();
            requestedMessages = messages;
            if (player == visitor) {
                // The command reaches the same authorization gate even if upstream land protection
                // intercepts a visitor's block click before item-first dispatch.
                player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(),
                        "realm construction finish " + hut.getX() + " " + hut.getY() + " " + hut.getZ());
            } else {
                player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(hut), Direction.UP, hut, false));
            }
            player.setShiftKeyDown(false);
        }

        void standNearHut(ServerPlayer player) {
            for (int dy = -2; dy <= 3; dy++) for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
                BlockPos feet = hut.offset(dx, dy, dz);
                if (feet.distSqr(hut) > 36) continue;
                if (h.getLevel().getBlockState(feet).getCollisionShape(h.getLevel(), feet).isEmpty()
                        && h.getLevel().getBlockState(feet.above()).getCollisionShape(h.getLevel(), feet.above()).isEmpty()
                        && h.getLevel().getBlockState(feet.below()).isFaceSturdy(h.getLevel(), feet.below(), Direction.UP)) {
                    player.setPos(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
                    return;
                }
            }
            h.fail("Real completed blueprint has no safe player standing space within inspection reach");
        }

        void assertUnfinished() {
            h.assertTrue(building.getBuildingLevel() == 0 && !building.isBuilt(), "Fixture/check/rejection must leave the native building unfinished");
            h.assertTrue(colony.getCitizenManager().getCitizens().isEmpty(), "No native citizens may perform this construction");
        }

        void monitorZeroCitizens() {
            if (stopped) return;
            h.assertTrue(colony.getCitizenManager().getCitizens().isEmpty(), "A citizen appeared during zero-NPC construction");
            h.runAfterDelay(1, this::monitorZeroCitizens);
        }

        void assertNativeRegistrations() {
            for (BlockPos pos : racks) h.assertTrue(building.getContainers().contains(pos), "Completed warehouse must register its original rack " + pos);
            if (kind == Kind.RESIDENCE) {
                var registered = building.getModule(BuildingModules.BED).getRegisteredBlocks();
                h.assertTrue(registered.size() == beds.size() && registered.containsAll(beds), "Completed home must register its actual native beds exactly once");
            }
        }

        Map<String, String> inventories() {
            return ManualConstructionGameTests.inventories(h, positions, List.of(owner, visitor));
        }

        void assertInventory() { h.assertTrue(inventoryBefore.equals(inventories()), "Manual check/finish changed original building inventory"); }
    }

    private static Map<String, String> inventories(GameTestHelper h, List<BlockPos> positions, List<ServerPlayer> players) {
            Map<String, String> result = new LinkedHashMap<>();
            for (BlockPos pos : positions) {
                var entity = h.getLevel().getChunkAt(pos).getBlockEntity(pos, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK);
                if (entity instanceof AbstractTileEntityRack rack) {
                    var inv = rack.getInventory();
                    for (int slot = 0; slot < inv.getSlots(); slot++) result.put(pos + ":" + slot, stack(h, inv.getStackInSlot(slot)));
                } else if (entity instanceof Container inv) {
                    for (int slot = 0; slot < inv.getContainerSize(); slot++) result.put(pos + ":" + slot, stack(h, inv.getItem(slot)));
                }
            }
            for (ServerPlayer player : players) {
                for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++)
                    result.put(player.getUUID() + ":" + slot, stack(h, player.getInventory().getItem(slot)));
            }
            return result;
    }

    private static String stack(GameTestHelper h, ItemStack stack) { return stack.isEmpty() ? "empty" : stack.save(h.getLevel().registryAccess()).toString(); }

    private static void capture(ServerPlayer player, List<String> messages) {
        player.connection = new ServerGamePacketListenerImpl(player.server, player.connection.getConnection(), player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) { record(packet); }
            @Override public void send(Packet<?> packet, PacketSendListener listener) { record(packet); }
            private void record(Packet<?> packet) {
                if (packet instanceof ClientboundSystemChatPacket chat) messages.add(chat.content().getString());
            }
        };
    }
}
