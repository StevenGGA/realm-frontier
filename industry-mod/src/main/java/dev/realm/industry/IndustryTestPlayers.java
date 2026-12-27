package dev.realm.industry;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.GameType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Test clients only. Citizens and production state are never simulated by this helper. */
final class IndustryTestPlayers {
    private IndustryTestPlayers() {}

    static ServerPlayer survival(GameTestHelper helper, BlockPos absolutePos, String label) {
        return survival(helper, absolutePos, label, UUID.randomUUID());
    }

    @SuppressWarnings("unchecked")
    static ServerPlayer survival(GameTestHelper helper, BlockPos absolutePos, String label, UUID playerId) {
        GameProfile profile = new GameProfile(playerId, label);
        var server = helper.getLevel().getServer();
        if (server.getProfileCache() != null) server.getProfileCache().add(profile);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        player.connection = new ServerGamePacketListenerImpl(server, connection, player,
            CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(absolutePos.getX() + .5, absolutePos.getY(), absolutePos.getZ() + .5);
        // The vanilla mock-login helper sends unnegotiated Create payloads. Register the test client using
        // the same list/map as PlayerList.placeNewPlayer, keeping the local packet sink above.
        try {
            var listField = PlayerList.class.getDeclaredField("players");
            var mapField = PlayerList.class.getDeclaredField("playersByUUID");
            listField.setAccessible(true);
            mapField.setAccessible(true);
            ((List<ServerPlayer>) listField.get(server.getPlayerList())).add(player);
            ((Map<UUID, ServerPlayer>) mapField.get(server.getPlayerList())).put(player.getUUID(), player);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot register test client", exception);
        }
        helper.getLevel().addNewPlayer(player);
        helper.assertTrue(server.getPlayerList().getPlayer(player.getUUID()) == player,
            "Test client is not in normal server player registry");
        helper.assertTrue(player.connection.getConnection().isConnected(), "Test client transport is disconnected");
        helper.assertTrue(!player.hasPermissions(2) && !player.isCreative(), "Test player must be ordinary survival, without OP");
        return player;
    }

    static void logout(ServerPlayer player) {
        player.server.getPlayerList().remove(player);
        player.connection.getConnection().disconnect(net.minecraft.network.chat.Component.literal("test logout"));
    }
}
