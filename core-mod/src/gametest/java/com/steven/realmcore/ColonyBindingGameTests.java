package com.steven.realmcore;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.steven.realmcore.domain.RealmRegistry.Anchor;
import com.steven.realmcore.domain.RealmRegistry.ColonyBinding;
import com.steven.realmcore.domain.RealmRegistry.Kingdom;
import com.steven.realmcore.domain.RealmRegistry.Role;
import com.steven.realmcore.domain.RealmRegistry.Snapshot;
import com.steven.realmcore.domain.RealmRegistry.Town;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Real upstream colony/permission objects and production item/command entry points. */
@GameTestHolder("realmcore")
@PrefixGameTestTemplate(false)
public final class ColonyBindingGameTests {
    private ColonyBindingGameTests() {}

    @GameTest(template = "empty", batch = "colony_integration", timeoutTicks = 200)
    public static void starterRecipeAndNativeFounding(GameTestHelper helper) throws IOException {
        if (skipForRestart(helper)) return;
        BlockPos hall = ColonyTestSupport.freeHall(helper);
        ServerPlayer owner = ColonyTestSupport.player(helper, "s" + suffix(), UUID.randomUUID(), hall.offset(1, 0, 0));
        try {
            owner.setGameMode(GameType.SURVIVAL);
            RealmSavedData data = RealmSavedData.get(helper.getLevel().getServer());
            Snapshot before = data.snapshot();
            CraftingInput input = CraftingInput.of(2, 1, List.of(new ItemStack(Items.PAPER), new ItemStack(Items.CHEST)));
            var recipe = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel());
            helper.assertTrue(recipe.isPresent(), "The live RecipeManager must match paper + chest");
            helper.assertTrue(recipe.orElseThrow().id().equals(ResourceLocation.fromNamespaceAndPath("realmcore", "founding_charter")),
                    "Paper + chest must resolve to the founding charter recipe");
            ItemStack charter = recipe.orElseThrow().value().assemble(input, helper.getLevel().registryAccess());
            helper.assertTrue(charter.is(RealmItems.FOUNDING_CHARTER.get()) && charter.getCount() == 1,
                    "The real recipe must assemble one founding charter");
            owner.setItemInHand(InteractionHand.MAIN_HAND, charter);

            Item camp = BuiltInRegistries.ITEM.get(ColonyBridge.SUPPLY_CAMP);
            helper.assertTrue(camp != Items.AIR, "The pinned upstream supply camp item must exist");
            int campsBefore = countItem(owner, camp);
            helper.assertTrue(useCharter(owner).consumesAction(), "A survival player can use the charter");
            helper.assertTrue(countItem(owner, camp) == campsBefore + 1, "First use grants exactly one official supply camp");
            helper.assertTrue(data.starterClaimed(owner.getUUID()), "The starter grant must be recorded by player UUID");
            var savedFile = owner.server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(RealmSavedData.FILE_NAME + ".dat");
            RealmSavedData fromDisk = RealmSavedData.load(
                    NbtIo.readCompressed(savedFile, NbtAccounter.unlimitedHeap()).getCompound("data"), helper.getLevel().registryAccess());
            helper.assertTrue(fromDisk.starterClaimed(owner.getUUID()),
                    "The claim must already be durable on disk when the official camp is delivered");
            helper.assertTrue(owner.getMainHandItem().is(RealmItems.FOUNDING_CHARTER.get()) && owner.getMainHandItem().getCount() == 1,
                    "Issuing the starter must retain the charter");
            useCharter(owner);
            helper.assertTrue(countItem(owner, camp) == campsBefore + 1, "Repeated charter use cannot duplicate the camp");
            helper.assertTrue(owner.getMainHandItem().getCount() == 1, "Repeated guidance must not consume the charter");
            helper.assertTrue(data.snapshot().equals(before), "A starter grant alone must not create realm or town records");

            // A real hut block entity without a created colony is deliberately insufficient.
            helper.getLevel().getChunkAt(hall);
            helper.getLevel().setBlockAndUpdate(hall.below(), Blocks.STONE.defaultBlockState());
            helper.getLevel().setBlockAndUpdate(hall, BuiltInRegistries.BLOCK.get(ColonyBridge.TOWN_HALL).defaultBlockState());
            helper.assertTrue(helper.getLevel().getBlockEntity(hall) != null, "The uncreated town hall must have a real block entity");
            helper.assertTrue(IColonyManager.getInstance().getBuilding(helper.getLevel(), hall) == null,
                    "Placing a town hall block alone must not register a colony building");
            helper.assertTrue(useCharterOnHall(owner, hall) == InteractionResult.FAIL,
                    "The production item-first route must reject an uncreated town hall");
            helper.assertTrue(data.snapshot().equals(before), "Rejected binding must leave all realm records unchanged");
            helper.assertTrue(owner.getMainHandItem().getCount() == 1, "Failed binding must retain the charter");

            IColony colony = ColonyTestSupport.createNativeColony(helper, owner, hall);
            Kingdom kingdom = data.kingdom(data.membership(owner.getUUID()).orElseThrow().kingdomId()).orElseThrow();
            Town town = data.town(kingdom.firstTownId()).orElseThrow();
            ColonyBinding binding = data.colonyBinding(town.id()).orElseThrow();
            helper.assertTrue(data.snapshot().kingdoms().size() == before.kingdoms().size() + 1,
                    "The native created event must create exactly one kingdom for a new starter owner");
            assertNativeBinding(helper, owner, colony, town, binding, hall);
            helper.assertTrue(owner.getMainHandItem().is(RealmItems.FOUNDING_CHARTER.get()) && owner.getMainHandItem().getCount() == 1,
                    "Automatic event binding must not consume inventory items");
            RealmCore.LOGGER.info("REALMCORE_STARTER_NATIVE_FOUNDING_OK player={} colony={} realm={} town={}",
                    owner.getUUID(), colony.getID(), kingdom.id(), town.id());
            helper.succeed();
        } finally {
            ColonyTestSupport.logout(owner);
        }
    }

    @GameTest(template = "empty", batch = "colony_integration", timeoutTicks = 200)
    public static void realOwnerRequiredAndRealmMembershipGrantsNoLandRights(GameTestHelper helper) throws CommandSyntaxException {
        if (skipForRestart(helper)) return;
        BlockPos hall = ColonyTestSupport.freeHall(helper);
        String suffix = suffix();
        ServerPlayer owner = ColonyTestSupport.player(helper, "o" + suffix, UUID.randomUUID(), hall.offset(1, 0, 0));
        ServerPlayer guest = null;
        try {
            guest = ColonyTestSupport.player(helper, "g" + suffix, UUID.randomUUID(), hall.offset(2, 0, 0));
            owner.setGameMode(GameType.SURVIVAL);
            guest.setGameMode(GameType.SURVIVAL);
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RealmItems.FOUNDING_CHARTER.get()));
            guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RealmItems.FOUNDING_CHARTER.get()));
            RealmSavedData data = RealmSavedData.get(helper.getLevel().getServer());
            IColony colony = ColonyTestSupport.createNativeColony(helper, owner, hall);
            helper.assertTrue(data.membership(owner.getUUID()).isEmpty(),
                    "A native colony owner without a starter claim is not automatically registered");

            IPermissions permissions = colony.getPermissions();
            permissions.addPlayer(guest.getUUID(), guest.getGameProfile().getName(), permissions.getRankOfficer());
            helper.assertTrue(permissions.hasPermission(guest, Action.PLACE_BLOCKS)
                            && permissions.hasPermission(guest, Action.ACCESS_HUTS),
                    "The non-owner fixture must have real native officer construction and hut access permissions");
            Snapshot beforeGuestAttempt = data.snapshot();
            helper.assertTrue(useCharterOnHall(guest, hall) == InteractionResult.FAIL,
                    "Native officer permissions cannot substitute for ownership before binding");
            helper.assertTrue(data.snapshot().equals(beforeGuestAttempt), "An officer's rejected attempt must create no realm data");

            helper.assertTrue(useCharterOnHall(owner, hall).consumesAction(), "The real owner can bind through the item-first route");
            Kingdom kingdom = data.kingdom(data.membership(owner.getUUID()).orElseThrow().kingdomId()).orElseThrow();
            Snapshot bound = data.snapshot();
            helper.assertTrue(useCharterOnHall(guest, hall) == InteractionResult.FAIL,
                    "Native officer permissions cannot take over an already bound first town");
            helper.assertTrue(data.snapshot().equals(bound), "The existing binding must survive an officer's rejected attempt");
            helper.assertTrue(permissions.getOwner().equals(owner.getUUID()), "Binding must not transfer native ownership");

            // Clear only the explicit test-fixture grant. Realm membership must grant nothing back.
            permissions.removePlayer(guest.getUUID());
            int rankBefore = permissions.getRank(guest.getUUID()).getId();
            long rankPermissionsBefore = permissions.getRank(guest.getUUID()).getPermissions();
            boolean placeBefore = permissions.hasPermission(guest, Action.PLACE_BLOCKS);
            boolean accessBefore = permissions.hasPermission(guest, Action.ACCESS_HUTS);
            Map<UUID, Integer> nativePlayersBefore = nativePlayerRanks(permissions);
            helper.assertTrue(!placeBefore && !accessBefore, "The neutral fixture must initially lack native building and hut permissions");
            helper.assertTrue(command(owner, "realm invite " + guest.getGameProfile().getName()) == 1, "Realm founder can invite this online player");
            helper.assertTrue(command(guest, "realm accept " + kingdom.id()) == 1, "The invited player can accept realm membership");
            helper.assertTrue(data.membership(guest.getUUID()).orElseThrow().role() == Role.MEMBER, "The guest is now a realm MEMBER");
            helper.assertTrue(permissions.getRank(guest.getUUID()).getId() == rankBefore
                            && permissions.getRank(guest.getUUID()).getPermissions() == rankPermissionsBefore,
                    "Realm invite/accept must not alter the native rank or its permission bits");
            helper.assertTrue(permissions.hasPermission(guest, Action.PLACE_BLOCKS) == placeBefore
                            && permissions.hasPermission(guest, Action.ACCESS_HUTS) == accessBefore,
                    "Realm membership must not grant native PLACE_BLOCKS or ACCESS_HUTS");
            helper.assertTrue(nativePlayerRanks(permissions).equals(nativePlayersBefore),
                    "Realm invite/accept must not insert or alter MineColonies permission members");
            helper.assertTrue(command(guest, bindCommand(hall)) == 0, "A realm member still cannot bind the owner's colony");
            helper.assertTrue(permissions.getOwner().equals(owner.getUUID()), "The native owner remains unchanged after realm membership");
            RealmCore.LOGGER.info("REALMCORE_OWNER_PERMISSION_ISOLATION_OK owner={} guest={} colony={}",
                    owner.getUUID(), guest.getUUID(), colony.getID());
            helper.succeed();
        } finally {
            if (guest != null) ColonyTestSupport.logout(guest);
            ColonyTestSupport.logout(owner);
        }
    }

    @GameTest(template = "empty", batch = "colony_integration", timeoutTicks = 200)
    public static void nativeCreatedEventMigratesLegacyAnchorWithoutChangingIds(GameTestHelper helper) throws CommandSyntaxException {
        if (skipForRestart(helper)) return;
        BlockPos hall = ColonyTestSupport.freeHall(helper);
        BlockPos oldAnchor = hall.offset(48, 0, 0);
        String suffix = suffix();
        ServerPlayer owner = ColonyTestSupport.player(helper, "m" + suffix, UUID.randomUUID(), oldAnchor);
        try {
            owner.setGameMode(GameType.SURVIVAL);
            RealmSavedData data = RealmSavedData.get(helper.getLevel().getServer());
            helper.assertTrue(command(owner, "realm found Legacy" + suffix + " FirstTown" + suffix) == 1,
                    "The existing production founding command must create an unbound legacy anchor");
            UUID kingdomId = data.membership(owner.getUUID()).orElseThrow().kingdomId();
            Kingdom original = data.kingdom(kingdomId).orElseThrow();
            UUID townId = original.firstTownId();
            Town originalTown = data.town(townId).orElseThrow();
            helper.assertTrue(data.colonyBinding(townId).isEmpty(), "Legacy records start unbound");
            helper.assertTrue(!originalTown.anchor().equals(anchor(helper, hall)), "The migration fixture must start at a different anchor");
            int kingdomCount = data.snapshot().kingdoms().size();
            int townCount = data.snapshot().towns().size();
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RealmItems.FOUNDING_CHARTER.get()));
            useCharter(owner);
            helper.assertTrue(data.starterClaimed(owner.getUUID()), "The existing founder can claim the native starting kit");
            owner.setPos(hall.getX() + 1.5, hall.getY(), hall.getZ() + 0.5);

            IColony colony = ColonyTestSupport.createNativeColony(helper, owner, hall);
            Kingdom migrated = data.kingdom(kingdomId).orElseThrow();
            Town migratedTown = data.town(townId).orElseThrow();
            ColonyBinding binding = data.colonyBinding(townId).orElseThrow();
            helper.assertTrue(migrated.id().equals(original.id()) && migrated.firstTownId().equals(townId),
                    "Automatic migration must retain the original kingdom and first-town UUIDs");
            helper.assertTrue(migrated.name().equals(original.name()) && migratedTown.name().equals(originalTown.name()),
                    "Automatic migration must retain player-chosen names");
            helper.assertTrue(data.membership(owner.getUUID()).orElseThrow().kingdomId().equals(kingdomId),
                    "The founder's original realm membership must survive migration");
            helper.assertTrue(data.snapshot().kingdoms().size() == kingdomCount && data.snapshot().towns().size() == townCount,
                    "Binding a legacy anchor must not create another kingdom or town");
            assertNativeBinding(helper, owner, colony, migratedTown, binding, hall);

            Snapshot once = data.snapshot();
            helper.assertTrue(command(owner, bindCommand(hall)) == 1, "The explicit recovery command accepts the same verified binding");
            helper.assertTrue(useCharterOnHall(owner, hall).consumesAction(), "Repeated item binding accepts the same verified owner and hall");
            helper.assertTrue(data.snapshot().equals(once), "Repeated binding through either entry point must be idempotent");
            helper.assertTrue(owner.getMainHandItem().is(RealmItems.FOUNDING_CHARTER.get()) && owner.getMainHandItem().getCount() == 1,
                    "Migration and repeated binding must retain the reusable charter");
            RealmCore.LOGGER.info("REALMCORE_LEGACY_NATIVE_MIGRATION_OK realm={} town={} colony={} oldAnchor={} newHall={}",
                    kingdomId, townId, colony.getID(), originalTown.anchor(), hall);
            helper.succeed();
        } finally {
            ColonyTestSupport.logout(owner);
        }
    }

    private static void assertNativeBinding(GameTestHelper helper, ServerPlayer owner, IColony colony,
                                            Town town, ColonyBinding binding, BlockPos hall) {
        helper.assertTrue(colony.getPermissions().getOwner().equals(owner.getUUID()), "The real colony owner must match the bound founder");
        helper.assertTrue(colony.getServerBuildingManager().getTownHall() != null
                        && colony.getServerBuildingManager().getTownHall().getPosition().equals(hall),
                "The native manager must hold the real town hall at the expected position");
        helper.assertTrue(colony.getServerBuildingManager().getTownHall().getBuildingLevel() == 0,
                "A real unbuilt level-zero town hall must be sufficient for initial binding");
        helper.assertTrue(binding.townId().equals(town.id()) && binding.colony().colonyId() == colony.getID()
                        && binding.colony().dimension().equals(colony.getDimension().location().toString()) && !binding.retired(),
                "The persisted binding must identify this exact live colony and dimension");
        helper.assertTrue(binding.townHall().equals(anchor(helper, hall)) && town.anchor().equals(anchor(helper, hall)),
                "The first-town anchor must become the actual town hall coordinate");
    }

    private static InteractionResult useCharter(ServerPlayer player) {
        player.setShiftKeyDown(false);
        return player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static InteractionResult useCharterOnHall(ServerPlayer player, BlockPos hall) {
        player.setShiftKeyDown(true);
        try {
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(hall), Direction.UP, hall, false);
            return player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        } finally {
            player.setShiftKeyDown(false);
        }
    }

    private static int countItem(ServerPlayer player, Item item) {
        int count = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static Map<UUID, Integer> nativePlayerRanks(IPermissions permissions) {
        Map<UUID, Integer> result = new LinkedHashMap<>();
        permissions.getPlayers().forEach((id, player) -> result.put(id, player.getRank().getId()));
        return result;
    }

    private static int command(ServerPlayer player, String command) throws CommandSyntaxException {
        return player.server.getCommands().getDispatcher().execute(command, player.createCommandSourceStack().withPermission(0));
    }

    private static String bindCommand(BlockPos pos) {
        return "realm bind " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static Anchor anchor(GameTestHelper helper, BlockPos pos) {
        return new Anchor(helper.getLevel().dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
    }

    private static boolean skipForRestart(GameTestHelper helper) {
        if (System.getProperty("realmcore.restartPhase", "").isEmpty()) return false;
        helper.succeed();
        return true;
    }

    private static String suffix() { return UUID.randomUUID().toString().substring(0, 8); }
}
