package dev.realm.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

/** An actual two-process persistence probe for manual attendance, separate from the existing real-NPC probe. */
@GameTestHolder(RealmIndustry.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ManualRestartGameTests {
    @GameTest(template = "empty", batch = "manual_restart", timeoutTicks = 1200)
    public static void optionalManualFullJvmRestart(GameTestHelper helper) {
        String phase = System.getProperty("realmindustry.restartPhase", "");
        if ("seed".equals(phase)) seed(helper);
        else if ("verify".equals(phase)) verify(helper);
        else helper.succeed(); // Not counted as restart evidence in ordinary suite runs.
    }

    private static void seed(GameTestHelper helper) {
        var f = ManualStaffingGameTests.fixture(helper, 1536);
        ServerPlayer owner = IndustryTestPlayers.survival(helper, f.absolute().east(2), "manual-restart-owner");
        StampingPressBlockEntity press = ManualStaffingGameTests.placePress(helper, f, owner);
        ManualStaffingGameTests.power(helper, f);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_INGOT, 3));
        PressMenu menu = ManualStaffingGameTests.open(helper, press, owner);
        helper.assertTrue(menu.clickMenuButton(owner, PressMenu.DEPOSIT_IRON)
            && menu.clickMenuButton(owner, PressMenu.START_MANUAL), "Manual restart fixture could not start through normal UI");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(press.outputCount() == 1 && press.progress() >= 20,
            "Waiting for one actual manually produced blank"))
            .thenExecute(() -> {
                helper.assertTrue(menu.clickMenuButton(owner, PressMenu.TOGGLE_PAUSE), "Manual seed pause rejected");
                owner.closeContainer();
                IndustryTestPlayers.logout(owner);
            }).thenIdle(130).thenExecute(() -> {
                helper.assertTrue(press.isPaused() && press.isManualMode() && press.manualOperatorId() == null
                    && press.inputCount() == 2 && press.outputCount() == 1 && press.progress() == 0,
                    "Manual seed did not release transient attendance without replay");
                Properties marker = new Properties();
                marker.setProperty("press", Long.toString(f.absolute().asLong()));
                marker.setProperty("owner", owner.getUUID().toString());
                marker.setProperty("phase", "seeded");
                store(marker);
                RealmIndustry.LOGGER.info("MANUAL_RESTART_SEED PASSED press={} owner={} iron=2 blanks=1 progress=0 paused=true lease=null",
                    f.absolute(), owner.getUUID());
            }).thenSucceed();
    }

    private static void verify(GameTestHelper helper) {
        Properties marker = new Properties();
        try (var stream = Files.newInputStream(Path.of("industry-manual-restart.properties"))) { marker.load(stream); }
        catch (IOException exception) { throw new UncheckedIOException(exception); }
        helper.assertTrue("seeded".equals(marker.getProperty("phase")), "Manual seed must complete in a previous JVM");
        BlockPos pos = BlockPos.of(Long.parseLong(marker.getProperty("press")));
        UUID ownerId = UUID.fromString(marker.getProperty("owner"));
        int chunkX = pos.getX() >> 4, chunkZ = pos.getZ() >> 4;
        for (int x = chunkX - 1; x <= chunkX + 1; x++) for (int z = chunkZ - 1; z <= chunkZ + 1; z++) {
            helper.getLevel().setChunkForced(x, z, true);
            helper.getLevel().getChunk(x, z);
        }
        helper.assertTrue(helper.getLevel().getBlockEntity(pos) instanceof StampingPressBlockEntity,
            "Saved manual press missing; verify never recreates it");
        StampingPressBlockEntity press = (StampingPressBlockEntity) helper.getLevel().getBlockEntity(pos);
        ServerPlayer[] owner = new ServerPlayer[1];
        helper.startSequence().thenIdle(160).thenExecute(() -> {
            helper.assertTrue(ownerId.equals(press.ownerId()) && press.isManualMode() && press.isPaused()
                && press.manualOperatorId() == null && press.inputCount() == 2 && press.outputCount() == 1,
                "Manual ownership/mode/inventory or transient lease changed across JVM restart");
            helper.assertTrue(Math.abs(press.getSpeed()) >= 16, "Restart fixture has no actual kinetic power");
            owner[0] = IndustryTestPlayers.survival(helper, pos.east(2), "manual-restart-owner", ownerId);
            PressMenu opened = ManualStaffingGameTests.open(helper, press, owner[0]);
            helper.assertTrue(opened.clickMenuButton(owner[0], PressMenu.TOGGLE_PAUSE), "Reconnect could not unpause owned press");
        }).thenIdle(130).thenExecute(() -> {
            ManualStaffingGameTests.noProduction(helper, press, 2, 1, "reconnected owner without fresh Start action");
            helper.assertTrue(((PressMenu) owner[0].containerMenu).clickMenuButton(owner[0], PressMenu.START_MANUAL),
                "Fresh connected attendance could not restart persisted manual press");
        }).thenWaitUntil(() -> helper.assertTrue(press.inputCount() == 0 && press.outputCount() == 3,
            "Waiting for saved manual stock to produce exactly three blanks total"))
            .thenIdle(130).thenExecute(() -> {
                helper.assertTrue(press.inputCount() == 0 && press.outputCount() == 3, "Manual JVM restart duplicated output");
                owner[0].closeContainer();
                IndustryTestPlayers.logout(owner[0]);
                marker.setProperty("phase", "verified");
                marker.setProperty("observedIron", "0");
                marker.setProperty("observedBlanks", "3");
                store(marker);
                for (int x = chunkX - 1; x <= chunkX + 1; x++) for (int z = chunkZ - 1; z <= chunkZ + 1; z++)
                    helper.getLevel().setChunkForced(x, z, false);
                RealmIndustry.LOGGER.info("MANUAL_RESTART_VERIFY PASSED owner={} saved2/1 -> final0/3; no unattended or implicit reconnect production", ownerId);
            }).thenSucceed();
    }

    private static void store(Properties marker) {
        try (var stream = Files.newOutputStream(Path.of("industry-manual-restart.properties"))) {
            marker.store(stream, "Realm Industry actual manual-mode JVM restart fixture");
        } catch (IOException exception) { throw new UncheckedIOException(exception); }
    }
}
