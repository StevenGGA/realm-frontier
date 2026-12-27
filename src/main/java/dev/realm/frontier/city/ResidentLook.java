package dev.realm.frontier.city;

import dev.realm.frontier.Frontier;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The authority is the existing free-town register. No new saved data, ranks or job assignments. */
@EventBusSubscriber(modid=Frontier.ID)
public final class ResidentLook {
    private ResidentLook(){}
    private static final Map<Villager,Integer> LAST_SENT=new WeakHashMap<>();
    // Only installed by the physical client. The common packet never resolves a renderer class.
    static volatile Consumer<Look> receive=ignored->{};

    record Look(int entityId,UUID uuid,int uniform) implements CustomPacketPayload {
        static final Type<Look> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(Frontier.ID,"resident_look"));
        static final StreamCodec<ByteBuf,Look> CODEC=StreamCodec.of((buf,value)->{
            buf.writeInt(value.entityId);
            buf.writeLong(value.uuid.getMostSignificantBits());
            buf.writeLong(value.uuid.getLeastSignificantBits());
            buf.writeByte(value.uniform);
        },buf->new Look(buf.readInt(),new UUID(buf.readLong(),buf.readLong()),buf.readUnsignedByte()));
        @Override public Type<Look> type(){return TYPE;}
    }

    @SubscribeEvent
    public static void network(RegisterPayloadHandlersEvent event){
        event.registrar("1").playToClient(Look.TYPE,Look.CODEC,(payload,ctx)->receive.accept(payload));
    }

    private static int uniform(TownBook.Town town,TownBook.Person person){
        int job=switch(person.job){
            case BUILD->1;
            case FARM->2;
            case SAW->3;
            case BAKE->4;
            case REST->0;
        };
        return (town.region<<3)|job;
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking event){
        if(!(event.getEntity() instanceof ServerPlayer viewer)||!(event.getTarget() instanceof Villager v)
            ||!v.getPersistentData().hasUUID(Works.STAMP))return;
        var town=TownBook.get(viewer.server).towns.get(v.getPersistentData().getUUID(Works.STAMP));
        var member=town==null?null:town.people.get(v.getUUID());
        if(member!=null&&member.alive())
            PacketDistributor.sendToPlayer(viewer,new Look(v.getId(),v.getUUID(),uniform(town,member)));
    }

    /** Also covers tracking begun during addFreshEntity, before the admission has been paid. */
    static void update(Villager v,TownBook.Town town,TownBook.Person member){
        if(v.level().isClientSide||!v.isAlive()||!member.alive()||town.people.get(v.getUUID())!=member
            ||!v.getPersistentData().hasUUID(Works.STAMP)||!town.seal.equals(v.getPersistentData().getUUID(Works.STAMP)))return;
        int current=uniform(town,member);
        Integer previous=LAST_SENT.get(v);
        if(previous!=null&&previous==current)return;
        LAST_SENT.put(v,current);
        PacketDistributor.sendToPlayersTrackingEntity(v,new Look(v.getId(),v.getUUID(),current));
    }
}
