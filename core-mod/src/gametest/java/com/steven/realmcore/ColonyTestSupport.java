package com.steven.realmcore;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.core.network.messages.server.CreateColonyMessage;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.Services;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Test-only compatibility for vanilla GameTestServer's intentionally empty profile services. */
@EventBusSubscriber(modid = RealmCore.MOD_ID)
public final class ColonyTestSupport {
    private ColonyTestSupport() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void offlineProfiles(ServerAboutToStartEvent event) {
        if (!(event.getServer() instanceof GameTestServer server) || server.getProfileCache() != null) return;
        try {
            var field = MinecraftServer.class.getDeclaredField("services");
            field.setAccessible(true);
            Services old = (Services) field.get(server);
            GameProfileCache cache = new GameProfileCache((names, callback) -> {}, Path.of("realmcore-test-usercache.json").toFile());
            cache.setExecutor(server);
            field.set(server, new Services(old.sessionService(), old.servicesKeySet(), old.profileRepository(), cache));
            RealmCore.LOGGER.info("REALMCORE_TEST offline profile cache installed in GameTestServer only; no external authentication calls");
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot initialize test-only profile cache", ex);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void inMemoryPacketSink(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(player.server instanceof GameTestServer)) return;
        Connection connection = player.connection.getConnection();
        // The fixture has no client negotiating mod channels. Keep the real login/player list,
        // but terminate outbound packets at a test-only sink, never used in the production JAR.
        player.connection = new ServerGamePacketListenerImpl(player.server, connection, player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
    }

    public static ServerPlayer player(GameTestHelper helper, String name, UUID id, BlockPos absolutePos) {
        return player(helper, name, id, absolutePos, candidate -> {});
    }

    public static ServerPlayer playerWithFullInventory(GameTestHelper helper, String name, UUID id, BlockPos absolutePos) {
        return player(helper, name, id, absolutePos, candidate -> {
            for (int slot = 0; slot < 36; slot++) candidate.getInventory().setItem(slot,
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE, 64));
        });
    }

    public static ServerPlayer playerWithInventoryItem(GameTestHelper helper, String name, UUID id, BlockPos absolutePos,
                                                       net.minecraft.world.item.ItemStack initial) {
        return player(helper, name, id, absolutePos, candidate -> candidate.getInventory().setItem(8, initial));
    }

    private static ServerPlayer player(GameTestHelper helper, String name, UUID id, BlockPos absolutePos,
                                       java.util.function.Consumer<ServerPlayer> beforeLogin) {
        MinecraftServer server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, name), false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        beforeLogin.accept(player);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(absolutePos.getX() + 2.5, absolutePos.getY(), absolutePos.getZ() + .5);
        return player;
    }

    public static BlockPos freeHall(GameTestHelper helper) {
        BlockPos spawn = helper.getLevel().getSharedSpawnPos();
        for (int i = 1; i < 200; i++) {
            BlockPos pos = new BlockPos(spawn.getX() + (i % 12 + 1) * 1536, 65, spawn.getZ() + (i / 12 + 1) * 1024);
            if (IColonyManager.getInstance().isFarEnoughFromColonies(helper.getLevel(), pos)
                    && !ColonyBridge.isTownHallBlock(helper.getLevel(), pos)) return pos;
        }
        throw new IllegalStateException("No free native colony test site within normal spawn bounds");
    }

    public static IColony createNativeColony(GameTestHelper helper, ServerPlayer owner, BlockPos absoluteHall) {
        var level = helper.getLevel();
        level.setChunkForced(absoluteHall.getX() >> 4, absoluteHall.getZ() >> 4, true);
        level.getChunk(absoluteHall);
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++)
            level.setBlockAndUpdate(absoluteHall.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(absoluteHall, BuiltInRegistries.BLOCK.get(ColonyBridge.TOWN_HALL).defaultBlockState());
        owner.setPos(absoluteHall.getX() + 2.5, absoluteHall.getY(), absoluteHall.getZ() + .5);
        new NativeCreationMessage(absoluteHall, owner.getGameProfile().getName() + " Colony").executeForTest(owner);
        IColony colony = IColonyManager.getInstance().getIColonyByOwner(level, owner);
        helper.assertTrue(colony != null, "Native CreateColonyMessage did not create the colony (check upstream messages)");
        helper.assertTrue(colony.getServerBuildingManager().getTownHall() != null, "Native creation did not register a real town hall");
        helper.assertTrue(colony.getServerBuildingManager().getTownHall().getPosition().equals(absoluteHall), "Native town hall position mismatch");
        helper.assertTrue(colony.getServerBuildingManager().getTownHall().getBuildingLevel() == 0, "Test must start from an unfinished level-0 town hall");
        return colony;
    }

    public static void logout(ServerPlayer player) {
        player.connection.disconnect(Component.literal("Realm Core integration test complete"));
    }

    /** Calls the exact upstream server handler; bypasses only network serialization/UI in this fixture. */
    private static final class NativeCreationMessage extends CreateColonyMessage {
        NativeCreationMessage(BlockPos pos, String name) { super(pos, false, name, "Medieval Oak", "fundamentals/townhall1.blueprint"); }
        void executeForTest(ServerPlayer player) { super.onExecute(null, player); }
    }
}
