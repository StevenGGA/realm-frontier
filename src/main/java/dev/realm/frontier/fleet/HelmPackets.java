package dev.realm.frontier.fleet;

import dev.realm.frontier.Frontier;
import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Client supplies a session nonce and control bits only. Ship identity and physics stay server-side. */
public final class HelmPackets {
    public static final int FORWARD = 1, BACK = 2, LEFT = 4, RIGHT = 8, BRAKE = 16, EXIT = 32;
    private static final int MASK = FORWARD | BACK | LEFT | RIGHT | BRAKE | EXIT;

    private HelmPackets() {}

    record Control(int session, int bits) implements CustomPacketPayload {
        static final Type<Control> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Frontier.ID, "helm_input"));
        static final StreamCodec<ByteBuf, Control> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Control::session, ByteBufCodecs.VAR_INT, Control::bits, Control::new);
        @Override public Type<Control> type() { return TYPE; }
    }

    record Status(int session, String title, int speed, int bearing, int fuel) implements CustomPacketPayload {
        static final Type<Status> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Frontier.ID, "helm_status"));
        static final StreamCodec<ByteBuf, Status> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Status::session, ByteBufCodecs.stringUtf8(64), Status::title,
            ByteBufCodecs.VAR_INT, Status::speed, ByteBufCodecs.VAR_INT, Status::bearing,
            ByteBufCodecs.VAR_INT, Status::fuel, Status::new);

        Status {
            var clean = new StringBuilder();
            if (title != null) title.codePoints().filter(c -> c != '§' && !Character.isISOControl(c)
                && Character.getType(c) != Character.FORMAT && Character.getType(c) != Character.SURROGATE)
                .limit(32).forEach(clean::appendCodePoint);
            title = clean.toString().strip();
            bearing = Math.floorMod(bearing, 360);
            fuel = Math.max(0, fuel);
        }
        @Override public Type<Status> type() { return TYPE; }
    }

    // Installed only by the physical client. No references to client classes in either payload or handler.
    private static volatile Consumer<Status> display = ignored -> {};
    static void displayOn(Consumer<Status> receiver) { display = receiver; }

    public static void register(IEventBus bus) { bus.addListener(HelmPackets::network); }

    private static void network(RegisterPayloadHandlersEvent event) {
        // NeoForge's default MAIN registrar enqueues both callbacks on the corresponding game thread.
        var registrar = event.registrar("1");
        registrar.playToServer(Control.TYPE, Control.CODEC, (msg, context) -> {
            if (msg.session() != 0 && (msg.bits() & ~MASK) == 0 && context.player() instanceof ServerPlayer player)
                Fleet.input(player, msg.session(), normalize(msg.bits()));
        });
        registrar.playToClient(Status.TYPE, Status.CODEC, (msg, context) -> display.accept(msg));
    }

    public static void status(ServerPlayer p, int session, String title, int speed, int bearing, int fuel) {
        PacketDistributor.sendToPlayer(p, new Status(session, title, speed, bearing, fuel));
    }

    static int normalize(int bits) {
        if ((bits & ~MASK) != 0) return BRAKE;
        if ((bits & EXIT) != 0) return EXIT;
        if ((bits & BRAKE) != 0 || (bits & (FORWARD | BACK)) == (FORWARD | BACK)) return BRAKE;
        if ((bits & (LEFT | RIGHT)) == (LEFT | RIGHT)) bits &= ~(LEFT | RIGHT);
        return bits;
    }

    /** Stateful input policy without game or window dependencies. One instance per accepted helm session. */
    static final class Controls {
        static final int SILENT = -1;
        private int sent = SILENT, ticks;
        private boolean neutralRequired = true, leaving;

        int tick(boolean focused, int held, boolean leave) {
            if (!focused) neutralRequired = true;
            else {
                if (held == 0) neutralRequired = false;
                if (leave) leaving = true;
            }
            int bits = leaving ? EXIT : neutralRequired ? BRAKE : normalize(held);
            if (bits == sent && ++ticks < 5) return SILENT;
            ticks = 0;
            sent = bits;
            return bits;
        }

        int sent() { return sent; }
        boolean waiting() { return neutralRequired && !leaving; }
    }
}
