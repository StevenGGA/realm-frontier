package dev.realm.frontier.magic;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Only direction crosses the wire. The server owns selection, rate and distance. */
record Scroll(boolean away) implements CustomPacketPayload {
    static final Type<Scroll> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Magic.MOD, "focus_scroll"));
    static final StreamCodec<ByteBuf, Scroll> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Scroll::away, Scroll::new);

    @Override public Type<Scroll> type() { return TYPE; }
}
