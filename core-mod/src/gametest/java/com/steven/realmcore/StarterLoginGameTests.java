package com.steven.realmcore;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.steven.realmcore.domain.RealmRegistry.Snapshot;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Exercises the real player-list login event, including saved player inventory on reconnect. */
@GameTestHolder("realmcore")
@PrefixGameTestTemplate(false)
public final class StarterLoginGameTests {
    private StarterLoginGameTests() {}

    @GameTest(template = "empty", batch = "starter_login", timeoutTicks = 200)
    public static void firstLoginGrantsOnceEvenAfterDiscardAndReconnect(GameTestHelper helper) throws CommandSyntaxException {
        if (skipForRestart(helper)) return;
        UUID playerId = UUID.randomUUID();
        String name = "l" + playerId.toString().substring(0, 8);
        BlockPos loginPos = helper.getLevel().getSharedSpawnPos().above(2);
        RealmSavedData data = RealmSavedData.get(helper.getLevel().getServer());
        Snapshot before = data.snapshot();
        ServerPlayer player = null;
        try {
            helper.assertTrue(!data.charterGranted(playerId), "A new UUID must start with an unused login-charter entitlement");
            player = ColonyTestSupport.player(helper, name, playerId, loginPos);
            helper.assertTrue(countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 1,
                    "First real player-list login must deliver exactly one charter without a command");
            helper.assertTrue(data.charterGranted(playerId), "Successful login delivery must record the player's world entitlement");
            helper.assertTrue(!data.starterClaimed(playerId), "Receiving a charter must not claim or issue the separate supply camp");
            helper.assertTrue(data.snapshot().equals(before), "Login delivery must not create a kingdom, first town, or colony binding");

            // Removing the physical token distinguishes persistent entitlement from inventory-only deduplication.
            player.getInventory().clearContent();
            helper.assertTrue(countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 0, "The test must discard the first charter before logout");
            ColonyTestSupport.logout(player);
            player = null;
            helper.assertTrue(helper.getLevel().getServer().getPlayerList().getPlayer(playerId) == null,
                    "The first connection must leave the real player list before the reconnect");

            player = ColonyTestSupport.player(helper, name, playerId, loginPos);
            helper.assertTrue(data.charterGranted(playerId), "The UUID entitlement must survive logout and reconnect");
            helper.assertTrue(countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 0,
                    "Reconnecting after discarding the charter must not trigger a replacement grant");
            command(player, "realm charter");
            helper.assertTrue(countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 0,
                    "The recovery command must not replenish an already-consumed entitlement");
            helper.assertTrue(!data.starterClaimed(playerId) && data.snapshot().equals(before),
                    "Reconnect and duplicate claims must not create unrelated starter or realm state");
            RealmCore.LOGGER.info("REALMCORE_LOGIN_CHARTER_ONCE_OK player={} discardedBeforeReconnect=true charterAfterReconnect=0", playerId);
            helper.succeed();
        } finally {
            if (player != null) ColonyTestSupport.logout(player);
        }
    }

    @GameTest(template = "empty", batch = "starter_login", timeoutTicks = 200)
    public static void fullInventoryKeepsEntitlementUntilCommandCanDeliver(GameTestHelper helper) throws CommandSyntaxException {
        if (skipForRestart(helper)) return;
        UUID playerId = UUID.randomUUID();
        String name = "f" + playerId.toString().substring(0, 8);
        BlockPos loginPos = helper.getLevel().getSharedSpawnPos().above(2);
        RealmSavedData data = RealmSavedData.get(helper.getLevel().getServer());
        Snapshot before = data.snapshot();
        ServerPlayer player = null;
        try {
            helper.assertTrue(!data.charterGranted(playerId), "The full-inventory fixture must use a new player UUID");
            player = ColonyTestSupport.playerWithFullInventory(helper, name, playerId, loginPos);
            helper.assertTrue(player.getInventory().getFreeSlot() == -1 && countItem(player, Items.STONE) == 36 * 64,
                    "The player's 36 ordinary inventory slots must already be full during first login");
            helper.assertTrue(countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 0,
                    "A full inventory must not receive or replace an item with the login charter");
            helper.assertTrue(!data.charterGranted(playerId), "A failed full-inventory delivery must preserve entitlement");

            command(player, "realm charter");
            helper.assertTrue(!data.charterGranted(playerId) && countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 0,
                    "The command must also preserve entitlement while the inventory remains full");
            helper.assertTrue(countItem(player, Items.STONE) == 36 * 64, "Failed delivery must leave the existing inventory untouched");

            player.getInventory().setItem(8, ItemStack.EMPTY);
            helper.assertTrue(player.getInventory().getFreeSlot() >= 0, "One ordinary inventory slot must now be available");
            command(player, "realm charter");
            helper.assertTrue(countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 1,
                    "A non-OP player must recover exactly one charter after making room");
            helper.assertTrue(data.charterGranted(playerId), "Successful deferred delivery must consume entitlement");
            helper.assertTrue(countItem(player, Items.STONE) == 35 * 64, "Deferred delivery must not displace the remaining inventory");

            command(player, "realm charter");
            helper.assertTrue(countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 1 && data.charterGranted(playerId),
                    "Repeating the recovery command cannot grant a second charter");
            helper.assertTrue(!data.starterClaimed(playerId) && data.snapshot().equals(before),
                    "Deferred charter delivery must not claim a camp or create realm records");
            RealmCore.LOGGER.info("REALMCORE_LOGIN_FULL_INVENTORY_RECOVERY_OK player={} loginCharter=0 commandCharter=1", playerId);
            helper.succeed();
        } finally {
            if (player != null) ColonyTestSupport.logout(player);
        }
    }

    @GameTest(template = "empty", batch = "starter_login", timeoutTicks = 200)
    public static void existingRenamedCharterIsAdoptedWithoutAnotherGrant(GameTestHelper helper) throws CommandSyntaxException {
        if (skipForRestart(helper)) return;
        UUID playerId = UUID.randomUUID();
        String name = "r" + playerId.toString().substring(0, 8);
        BlockPos loginPos = helper.getLevel().getSharedSpawnPos().above(2);
        RealmSavedData data = RealmSavedData.get(helper.getLevel().getServer());
        Snapshot before = data.snapshot();
        Component customName = Component.literal("Inherited Founding Charter");
        ItemStack inherited = new ItemStack(RealmItems.FOUNDING_CHARTER.get());
        inherited.set(DataComponents.CUSTOM_NAME, customName);
        ServerPlayer player = null;
        try {
            helper.assertTrue(!data.charterGranted(playerId), "The legacy-item fixture must begin without a recorded grant");
            player = ColonyTestSupport.playerWithInventoryItem(helper, name, playerId, loginPos, inherited);
            helper.assertTrue(countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 1,
                    "First login must recognize a renamed charter by item type instead of issuing a duplicate");
            ItemStack retained = player.getInventory().getItem(8);
            helper.assertTrue(retained.is(RealmItems.FOUNDING_CHARTER.get()) && retained.getCount() == 1
                            && customName.equals(retained.get(DataComponents.CUSTOM_NAME)),
                    "Adopting the existing charter must preserve its original inventory slot and custom name");
            helper.assertTrue(data.charterGranted(playerId), "The existing renamed charter must count as the player's granted entitlement");

            command(player, "realm charter");
            helper.assertTrue(countItem(player, RealmItems.FOUNDING_CHARTER.get()) == 1,
                    "The recovery command must not add another charter after adopting a renamed one");
            helper.assertTrue(customName.equals(player.getInventory().getItem(8).get(DataComponents.CUSTOM_NAME)),
                    "The recovery command must preserve the inherited custom name");
            helper.assertTrue(data.charterGranted(playerId) && !data.starterClaimed(playerId) && data.snapshot().equals(before),
                    "Adopting a renamed charter changes only its delivery entitlement, not supply-camp or realm state");
            RealmCore.LOGGER.info("REALMCORE_LOGIN_RENAMED_CHARTER_ADOPTED_OK player={} charterCount=1 customNamePreserved=true", playerId);
            helper.succeed();
        } finally {
            if (player != null) ColonyTestSupport.logout(player);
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

    private static int command(ServerPlayer player, String command) throws CommandSyntaxException {
        return player.server.getCommands().getDispatcher().execute(command, player.createCommandSourceStack().withPermission(0));
    }

    private static boolean skipForRestart(GameTestHelper helper) {
        if (System.getProperty("realmcore.restartPhase", "").isEmpty()) return false;
        helper.succeed();
        return true;
    }
}
