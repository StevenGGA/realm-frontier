package com.steven.realmcore;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.steven.realmcore.domain.RealmRegistry.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("realmcore")
@PrefixGameTestTemplate(false)
public final class ColonyRestartGameTests {
    private static final Path MARKER = Path.of("realmcore-restart.properties");

    @GameTest(template = "empty", batch = "restart_probe", timeoutTicks = 400)
    public static void optionalSeparateJvmRestart(GameTestHelper helper) {
        switch (System.getProperty("realmcore.restartPhase", "")) {
            case "seed" -> seed(helper);
            case "verify" -> verify(helper);
            default -> helper.succeed(); // Explicit opt-in only; this is not restart evidence.
        }
    }

    private static void seed(GameTestHelper helper) {
        BlockPos hall = ColonyTestSupport.freeHall(helper);
        UUID ownerId = UUID.randomUUID(), memberId = UUID.randomUUID();
        String suffix = ownerId.toString().substring(0, 8);
        ServerPlayer owner = ColonyTestSupport.player(helper, "R" + suffix, ownerId, hall);
        ServerPlayer member = ColonyTestSupport.player(helper, "M" + suffix, memberId, hall);
        try {
            ColonyBridge.issueStarterOrGuide(owner);
            IColony colony = ColonyTestSupport.createNativeColony(helper, owner, hall);
            RealmSavedData data = RealmSavedData.get(owner.server);
            Membership membership = data.membership(ownerId).orElseThrow();
            Kingdom kingdom = data.kingdom(membership.kingdomId()).orElseThrow();
            data.invite(ownerId, memberId);
            data.accept(memberId, kingdom.id());
            ColonyBinding binding = data.colonyBinding(kingdom.firstTownId()).orElseThrow();
            helper.assertTrue(binding.colony().colonyId() == colony.getID(), "Seed did not bind native colony");
            helper.assertTrue(!colony.getPermissions().hasPermission(member, Action.PLACE_BLOCKS), "Realm membership must not expand native land permissions");
            Properties marker = new Properties();
            marker.setProperty("phase", "seeded");
            marker.setProperty("owner", ownerId.toString());
            marker.setProperty("member", memberId.toString());
            marker.setProperty("ownerName", owner.getGameProfile().getName());
            marker.setProperty("memberName", member.getGameProfile().getName());
            marker.setProperty("kingdom", kingdom.id().toString());
            marker.setProperty("town", kingdom.firstTownId().toString());
            marker.setProperty("colony", Integer.toString(colony.getID()));
            marker.setProperty("hall", Long.toString(hall.asLong()));
            marker.setProperty("seedPid", Long.toString(ProcessHandle.current().pid()));
            store(marker);
            RealmCore.LOGGER.info("REALMCORE_RESTART_SEED_PASS pid={} colony={} kingdom={} town={} owner={} member={} hall={}",
                    ProcessHandle.current().pid(), colony.getID(), kingdom.id(), kingdom.firstTownId(), ownerId, memberId, hall);
        } finally {
            ColonyTestSupport.logout(member);
            ColonyTestSupport.logout(owner);
        }
        // Test world shuts down normally after the run, flushing both MineColonies and RealmCore.
        helper.succeed();
    }

    private static void verify(GameTestHelper helper) {
        Properties marker = load();
        helper.assertTrue("seeded".equals(marker.getProperty("phase")), "Run seed in a separate JVM before verify");
        helper.assertTrue(Long.parseLong(marker.getProperty("seedPid")) != ProcessHandle.current().pid(), "Verify must run in a different JVM");
        BlockPos hall = BlockPos.of(Long.parseLong(marker.getProperty("hall")));
        helper.getLevel().getChunk(hall);
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            UUID ownerId = UUID.fromString(marker.getProperty("owner"));
            UUID memberId = UUID.fromString(marker.getProperty("member"));
            UUID kingdomId = UUID.fromString(marker.getProperty("kingdom"));
            UUID townId = UUID.fromString(marker.getProperty("town"));
            int colonyId = Integer.parseInt(marker.getProperty("colony"));
            RealmSavedData data = RealmSavedData.get(helper.getLevel().getServer());
            Kingdom kingdom = data.kingdom(kingdomId).orElseThrow();
            Town town = data.town(townId).orElseThrow();
            ColonyBinding binding = data.colonyBinding(townId).orElseThrow();
            IColony colony = IColonyManager.getInstance().getColonyByWorld(colonyId, helper.getLevel());
            helper.assertTrue(colony != null && colony.getPermissions().getOwner().equals(ownerId), "Native colony owner must survive JVM restart");
            helper.assertTrue(colony.getServerBuildingManager().getTownHall() != null
                    && colony.getServerBuildingManager().getTownHall().getPosition().equals(hall), "Native town hall registration must survive JVM restart");
            helper.assertTrue(ColonyBridge.isTownHallBlock(helper.getLevel(), hall), "Town hall block must survive JVM restart");
            helper.assertTrue(binding.colony().colonyId() == colonyId && !binding.retired()
                    && kingdom.firstTownId().equals(town.id()), "Stable kingdom/town/colony binding must survive JVM restart");
            helper.assertTrue(data.starterClaimed(ownerId), "Once-only starter claim must survive JVM restart");
            helper.assertTrue(data.charterGranted(ownerId) && data.charterGranted(memberId), "First-login charter entitlements must survive JVM restart");
            helper.assertTrue(data.membership(memberId).orElseThrow().kingdomId().equals(kingdomId), "Accepted realm member must survive JVM restart");
            ServerPlayer owner = ColonyTestSupport.player(helper, marker.getProperty("ownerName"), ownerId, hall);
            ServerPlayer member = ColonyTestSupport.player(helper, marker.getProperty("memberName"), memberId, hall);
            try {
                helper.assertTrue(!colony.getPermissions().hasPermission(member, Action.PLACE_BLOCKS), "Realm membership must not grant colony permission after restart");
                int before = data.snapshot().kingdoms().size();
                helper.assertTrue(ColonyBridge.tryBind(owner, hall), "Same owner can safely retry binding after restart");
                helper.assertTrue(data.snapshot().kingdoms().size() == before && data.colonyBinding(townId).orElseThrow().equals(binding), "Repeated binding must stay idempotent after restart");
                helper.assertTrue(!ColonyBridge.tryBind(member, hall), "Realm member still cannot bind another owner's colony after restart");
                marker.setProperty("phase", "verified");
                marker.setProperty("verifyPid", Long.toString(ProcessHandle.current().pid()));
                store(marker);
                RealmCore.LOGGER.info("REALMCORE_RESTART_VERIFY_PASS pid={} seedPid={} colony={} kingdom={} town={} claim=true member=true nativePermissionUnchanged=true",
                        ProcessHandle.current().pid(), marker.getProperty("seedPid"), colonyId, kingdomId, townId);
            } finally {
                ColonyTestSupport.logout(member);
                ColonyTestSupport.logout(owner);
            }
        }).thenSucceed();
    }

    private static Properties load() {
        try (var stream = Files.newInputStream(MARKER)) {
            Properties properties = new Properties();
            properties.load(stream);
            return properties;
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    private static void store(Properties properties) {
        try (var stream = Files.newOutputStream(MARKER)) { properties.store(stream, "Realm Core separate JVM restart evidence"); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
    }
}
