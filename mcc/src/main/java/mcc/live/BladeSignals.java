package mcc.live;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** One outbound presentation cue per resolved action. No client input or saved data. */
final class BladeSignals {
    record Cue(CompoundTag tag) implements CustomPacketPayload {
        static final Type<Cue> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("mcc","art_cue"));
        static final StreamCodec<ByteBuf,Cue> CODEC=ByteBufCodecs.COMPOUND_TAG.map(Cue::new,Cue::tag);
        public Type<Cue> type(){return ID;}
    }
    static void emit(ServerPlayer p,Arts.Cast cast,int phase,Vec3 from,Vec3 at) {
        CompoundTag tag=new CompoundTag();
        tag.putInt("n",cast.n); tag.putInt("p",phase); tag.putInt("who",p.getId()); tag.putLong("start",cast.start);
        tag.putFloat("yaw",p.getYRot()); tag.putInt("count",cast.kinds);
        put(tag,"a",from); put(tag,"b",at);
        if(cast.n==11 || cast.n==6 && (phase==1 || phase==2)) for(int i=0;i<cast.points.size();i++)put(tag,"s"+i,cast.points.get(i));
        if(cast.n==12)tag.putIntArray("wards",cast.targets.stream().map(p.serverLevel()::getEntity)
            .filter(java.util.Objects::nonNull).mapToInt(net.minecraft.world.entity.Entity::getId).limit(16).toArray());
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new Cue(tag));
    }
    static void put(CompoundTag d,String key,Vec3 v) {
        d.putDouble(key+"x",v.x);d.putDouble(key+"y",v.y);d.putDouble(key+"z",v.z);
    }
    static Vec3 read(CompoundTag d,String key) {
        return new Vec3(d.getDouble(key+"x"),d.getDouble(key+"y"),d.getDouble(key+"z"));
    }
}
