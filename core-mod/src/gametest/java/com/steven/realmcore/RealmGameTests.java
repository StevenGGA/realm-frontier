package com.steven.realmcore;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.steven.realmcore.domain.RealmRegistry.*;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Runs only in the gametest source set; these classes are not packaged in the mod JAR. */
@GameTestHolder("realmcore")
@PrefixGameTestTemplate(false)
public final class RealmGameTests {
    private RealmGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void commandsCreateAndRejectDuplicates(GameTestHelper helper) throws CommandSyntaxException {
        if (!System.getProperty("realmcore.restartPhase", "").isEmpty()) { helper.succeed(); return; }
        String suffix = suffix();
        ServerPlayer founder = player(helper, "f" + suffix, 1000);
        ServerPlayer other = player(helper, "o" + suffix, 1000);
        RealmSavedData data = RealmSavedData.get(helper.getLevel().getServer());
        int before = data.snapshot().kingdoms().size();
        helper.assertTrue(command(founder, "realm found \"Kingdom " + suffix + "\" \"Town " + suffix + "\"") == 1,
                "A non-OP player must be able to found a kingdom and town");
        Membership membership = data.membership(founder.getUUID()).orElseThrow();
        Kingdom kingdom = data.kingdom(membership.kingdomId()).orElseThrow();
        Town town = data.town(kingdom.firstTownId()).orElseThrow();
        helper.assertTrue(town.kingdomId().equals(kingdom.id()) && membership.role() == Role.FOUNDER,
                "Kingdom, town and founder must link to each other");
        helper.assertTrue(command(founder, "realm kingdom " + kingdom.id()) == 1, "Kingdom UUID must be queryable");
        helper.assertTrue(command(founder, "realm town " + town.id()) == 1, "Town UUID must be queryable");
        helper.assertTrue(command(founder, "realm member " + founder.getUUID()) == 1, "Player UUID must be queryable");
        helper.assertTrue(command(founder, "realm me") == 1, "Own membership must be queryable");
        helper.assertTrue(command(founder, "realm found Repeat" + suffix + " RepeatTown" + suffix) == 0,
                "The same player cannot found twice");
        helper.assertTrue(command(other, "realm found Other" + suffix + " OtherTown" + suffix) == 0,
                "A second player cannot claim the same anchor chunk");
        helper.assertTrue(data.snapshot().kingdoms().size() == before + 1, "Rejected commands must not create records");
        helper.assertTrue(data.isDirty(), "Successful creation must mark SavedData dirty");
        try {
            helper.getLevel().getServer().getCommands().getDispatcher().execute("realm found Console ConsoleTown",
                    helper.getLevel().getServer().createCommandSourceStack());
            helper.fail("Console must not be allowed to impersonate a founder");
        } catch (CommandSyntaxException expected) {
            // Player identity is mandatory, even for an OP-level console source.
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void commandsEnforceMemberConsentAndFounderPermission(GameTestHelper helper) throws CommandSyntaxException {
        if (!System.getProperty("realmcore.restartPhase", "").isEmpty()) { helper.succeed(); return; }
        String suffix = suffix();
        ServerPlayer founder = connectedPlayer(helper, "a" + suffix, 2000);
        ServerPlayer member = connectedPlayer(helper, "b" + suffix, 2016);
        ServerPlayer outsider = connectedPlayer(helper, "c" + suffix, 2032);
        MinecraftServer server = helper.getLevel().getServer();
        // Named selectors use the real player login/list path with in-memory transport.
        // These are not remote clients; no network multiplayer claim is made by this test.
        try {
            RealmSavedData data = RealmSavedData.get(server);
            helper.assertTrue(command(founder, "realm found A" + suffix + " CapitalA" + suffix) == 1, "Found A");
            UUID kingdom = data.membership(founder.getUUID()).orElseThrow().kingdomId();
            helper.assertTrue(command(founder, "realm invite " + member.getGameProfile().getName()) == 1, "Founder can invite");
            helper.assertTrue(command(outsider, "realm accept " + kingdom) == 0, "Outsider cannot steal an invitation");
            helper.assertTrue(command(member, "realm accept " + UUID.randomUUID()) == 0, "Invitation binds the kingdom UUID");
            helper.assertTrue(command(member, "realm accept " + kingdom) == 1, "Invited player can consent");
            helper.assertTrue(data.membership(member.getUUID()).orElseThrow().role() == Role.MEMBER, "Accepted member has MEMBER role");
            helper.assertTrue(command(member, "realm invite " + outsider.getGameProfile().getName()) == 0, "Member cannot invite");
            helper.assertTrue(command(member, "realm found B" + suffix + " CapitalB" + suffix) == 0, "Member cannot found another kingdom");
            helper.assertTrue(command(founder, "realm invite " + outsider.getGameProfile().getName()) == 1, "Founder invites outsider");
            helper.assertTrue(command(outsider, "realm decline") == 1, "Player can decline own invitation");
            helper.assertTrue(data.invitation(outsider.getUUID()).isEmpty(), "Declined invitation is removed");
            helper.assertTrue(command(outsider, "realm found C" + suffix + " CapitalC" + suffix) == 1, "Different unassigned player can found elsewhere");
            helper.assertTrue(command(founder, "realm invite " + outsider.getGameProfile().getName()) == 0, "Existing founder cannot join a second kingdom");
            helper.succeed();
        } finally {
            for (ServerPlayer player : java.util.List.of(founder, member, outsider)) {
                server.getPlayerList().remove(player);
                player.connection.disconnect(Component.literal("Realm Core test complete"));
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void savedDataSurvivesFreshDiskStorage(GameTestHelper helper) {
        if (!System.getProperty("realmcore.restartPhase", "").isEmpty()) { helper.succeed(); return; }
        MinecraftServer server = helper.getLevel().getServer();
        RealmSavedData data = RealmSavedData.get(server);
        UUID founder = UUID.randomUUID(), member = UUID.randomUUID(), pending = UUID.randomUUID();
        String suffix = suffix();
        Kingdom kingdom = data.found(founder, "Persist" + suffix, "PersistTown" + suffix,
                new Anchor("minecraft:overworld", 3000, 64, (int) (System.nanoTime() % 1000000) * 16));
        data.invite(founder, member);
        data.accept(member, kingdom.id());
        data.invite(founder, pending);
        Snapshot expected = data.snapshot();
        server.overworld().getDataStorage().save();
        IOUtilities.waitUntilIOWorkerComplete();
        Path directory = server.getWorldPath(LevelResource.ROOT).resolve("data");
        Path file = directory.resolve(RealmSavedData.FILE_NAME + ".dat");
        helper.assertTrue(Files.isRegularFile(file), "Native SavedData file must exist on disk");
        DimensionDataStorage fresh = new DimensionDataStorage(directory.toFile(), server.getFixerUpper(), server.registryAccess());
        RealmSavedData restored = fresh.computeIfAbsent(RealmSavedData.factory(file), RealmSavedData.FILE_NAME);
        helper.assertTrue(restored.snapshot().equals(expected), "A fresh storage/cache must restore all records and stable UUIDs");
        helper.assertTrue(restored.membership(member).orElseThrow().role() == Role.MEMBER, "Membership survives disk round trip");
        helper.assertTrue(restored.invitation(pending).orElseThrow().kingdomId().equals(kingdom.id()), "Pending invitation survives disk round trip");
        RealmCore.LOGGER.info("REALMCORE_DISK_ROUND_TRIP_OK file={} kingdom={} town={} member={}",
                file.toAbsolutePath(), kingdom.id(), kingdom.firstTownId(), member);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void corruptFileCannotBecomeEmptyRegistry(GameTestHelper helper) throws IOException {
        if (!System.getProperty("realmcore.restartPhase", "").isEmpty()) { helper.succeed(); return; }
        MinecraftServer server = helper.getLevel().getServer();
        Path directory = server.getWorldPath(LevelResource.ROOT).resolve("realmcore-corruption-test");
        Files.createDirectories(directory);
        Path file = directory.resolve("broken.dat");
        byte[] corrupt = "This is intentionally invalid NBT".getBytes(StandardCharsets.UTF_8);
        Files.write(file, corrupt);
        DimensionDataStorage storage = new DimensionDataStorage(directory.toFile(), server.getFixerUpper(), server.registryAccess());
        try {
            storage.computeIfAbsent(RealmSavedData.factory(file), "broken");
            helper.fail("Corrupt existing file must not create empty data");
        } catch (IllegalStateException expected) {
            helper.assertTrue(expected.getMessage().contains("refusing an empty replacement"), "Must fail with explicit recovery guidance");
        }
        storage.save();
        IOUtilities.waitUntilIOWorkerComplete();
        helper.assertTrue(Arrays.equals(corrupt, Files.readAllBytes(file)), "Corrupt bytes must remain untouched for recovery");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void malformedSchemaAndDuplicateNbtMembersAreRejected(GameTestHelper helper) {
        if (!System.getProperty("realmcore.restartPhase", "").isEmpty()) { helper.succeed(); return; }
        MinecraftServer server = helper.getLevel().getServer();
        RealmSavedData data = RealmSavedData.get(server);
        String suffix = suffix();
        data.found(UUID.randomUUID(), "Nbt" + suffix, "NbtTown" + suffix,
                new Anchor("minecraft:overworld", 4000, 64, (int) (System.nanoTime() % 1000000) * 16));
        CompoundTag serialized = data.save(new CompoundTag(), server.registryAccess());
        CompoundTag legacy = serialized.copy();
        legacy.putInt("schema", 1);
        legacy.remove("colonyBindings");
        legacy.remove("starterClaims");
        RealmSavedData migrated = RealmSavedData.load(legacy, server.registryAccess());
        helper.assertTrue(migrated.snapshot().kingdoms().equals(data.snapshot().kingdoms())
                && migrated.snapshot().towns().equals(data.snapshot().towns())
                && migrated.snapshot().invitations().equals(data.snapshot().invitations()),
                "Schema 1 migration must preserve all stable IDs, anchors and memberships");
        helper.assertTrue(migrated.snapshot().colonyBindings().isEmpty() && migrated.isDirty(),
                "Legacy anchors must start unbound and be marked for schema-3 save");
        CompoundTag schemaTwo = serialized.copy();
        schemaTwo.putInt("schema", 2);
        schemaTwo.remove("charterGrants");
        RealmSavedData migratedTwo = RealmSavedData.load(schemaTwo, server.registryAccess());
        helper.assertTrue(migratedTwo.snapshot().equals(data.snapshot()) && migratedTwo.isDirty(),
                "Early schema-2 worlds must preserve bindings and gain first-login charter eligibility");
        CompoundTag unsupported = serialized.copy();
        unsupported.putInt("schema", 999);
        expectInvalidNbt(helper, unsupported);
        CompoundTag missing = serialized.copy();
        missing.remove("towns");
        expectInvalidNbt(helper, missing);
        CompoundTag duplicate = serialized.copy();
        ListTag members = duplicate.getList("kingdoms", Tag.TAG_COMPOUND).getCompound(0).getList("members", Tag.TAG_COMPOUND);
        members.add(members.get(0).copy());
        expectInvalidNbt(helper, duplicate);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void offThreadMutationIsRejected(GameTestHelper helper) throws Exception {
        if (!System.getProperty("realmcore.restartPhase", "").isEmpty()) { helper.succeed(); return; }
        RealmSavedData data = RealmSavedData.get(helper.getLevel().getServer());
        Snapshot before = data.snapshot();
        FutureTask<Boolean> operation = new FutureTask<>(() -> {
            try {
                data.found(UUID.randomUUID(), "WrongThread", "WrongThreadTown", new Anchor("minecraft:overworld", 0, 64, 0));
                return false;
            } catch (IllegalStateException expected) {
                return expected.getMessage().contains("server thread");
            }
        });
        Thread thread = new Thread(operation, "realmcore-off-thread-verification");
        thread.setDaemon(true);
        thread.start();
        helper.assertTrue(operation.get(2, TimeUnit.SECONDS), "Mutation outside the server thread must fail");
        helper.assertTrue(data.snapshot().equals(before), "Off-thread rejection must leave all records unchanged");
        helper.succeed();
    }

    private static void expectInvalidNbt(GameTestHelper helper, CompoundTag tag) {
        try {
            RealmSavedData.load(tag, helper.getLevel().registryAccess());
            helper.fail("Invalid NBT must be rejected");
        } catch (IllegalArgumentException expected) {
            // Structural and schema validation must happen before attaching records.
        }
    }

    private static ServerPlayer player(GameTestHelper helper, String name, int x) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        // All players of one test share a suffix; reruns get fresh chunks in the same world.
        int z = (int) (Long.parseLong(name.substring(1), 16) % 1000000) * 16;
        player.setPos(x, 65, z);
        return player;
    }

    private static ServerPlayer connectedPlayer(GameTestHelper helper, String name, int x) {
        MinecraftServer server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        int z = (int) (Long.parseLong(name.substring(1), 16) % 1000000) * 16;
        player.setPos(x, 65, z);
        return player;
    }

    private static int command(ServerPlayer player, String command) throws CommandSyntaxException {
        return player.server.getCommands().getDispatcher().execute(command, player.createCommandSourceStack().withPermission(0));
    }

    private static String suffix() { return UUID.randomUUID().toString().substring(0, 8); }
}
