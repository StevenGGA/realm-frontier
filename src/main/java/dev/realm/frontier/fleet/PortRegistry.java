package dev.realm.frontier.fleet;

import dev.realm.frontier.Frontier;
import dev.realm.frontier.HarborManual;
import dev.realm.frontier.Panel;
import dev.realm.frontier.world.Port;
import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

/** A route names two specific owner-placed berths. Replacing either seal invalidates it. */
public final class PortRegistry {
    private static final String KEY="RealmBerths1",OWNER="RealmQuayMaster",SEAL="RealmQuaySeal";
    private PortRegistry(){}
    record End(BlockPos shore,UUID pier,UUID stock){
        BlockPos barrel(){return shore.east(2).above();}
    }
    record Route(End a,End b){
        String issue(){
            if(a==null||b==null)return "先在港务图册分别登记母港与北港。";
            int gap=a.shore.getZ()-b.shore.getZ();
            if(a.shore.getX()!=b.shore.getX()||a.shore.getY()!=b.shore.getY()||gap<24||gap>512)
                return "两座岸端需同 X、同高，北港在母港正北 24 至 512 格。";
            return null;
        }
    }
    static void placed(ServerPlayer p,BlockPos pos){
        var w=p.serverLevel();
        if(w!=p.server.overworld()||p.isFakePlayer()||Sable.HELPER.getContaining(w,pos)!=null)return;
        if(w.getBlockEntity(pos) instanceof DockingConnectorBlockEntity be&&!be.getPersistentData().hasUUID(OWNER)){
            be.getPersistentData().putUUID(OWNER,p.getUUID());
            be.getPersistentData().putUUID(SEAL,UUID.randomUUID());be.setChanged();
        }
    }
    private static CompoundTag log(ServerPlayer p){
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY);
    }
    private static void save(ServerPlayer p,CompoundTag book){
        var data=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        data.put(KEY,book);p.getPersistentData().put(Player.PERSISTED_NBT_TAG,data);
    }
    static void receipt(ServerPlayer p,String text){
        var book=log(p);book.putString("Receipt",text);save(p,book);
    }
    private static End read(CompoundTag book,String key){
        var tag=book.getCompound(key);
        return tag.hasUUID("Pier")&&tag.hasUUID("Stock")?new End(BlockPos.of(tag.getLong("Pos")),
            tag.getUUID("Pier"),tag.getUUID("Stock")):null;
    }
    static Route route(ServerPlayer p){var book=log(p);return new Route(read(book,"A"),read(book,"B"));}
    private static End inspect(ServerPlayer p,BlockPos shore,boolean local){
        var w=p.serverLevel();
        if(w!=p.server.overworld()||!Frontier.allowed(p,shore)||Sable.HELPER.getContaining(w,shore)!=null
            ||!(w.getBlockEntity(shore) instanceof DockingConnectorBlockEntity pier)||pier.isRemoved())return null;
        var tag=pier.getPersistentData();
        if(!tag.hasUUID(OWNER)||!tag.getUUID(OWNER).equals(p.getUUID())||!tag.hasUUID(SEAL))return null;
        var stock=Port.barrel(p,shore.east(2).above(),local);
        if(stock==null||Sable.HELPER.getContaining(w,stock.getBlockPos())!=null)return null;
        return new End(shore,tag.getUUID(SEAL),stock.getPersistentData().getUUID("RealmFreightSeal"));
    }
    static boolean authorized(ServerPlayer p,BlockPos shore,BlockPos barrel){
        if(p==null||!barrel.equals(shore.east(2).above()))return false;
        var end=inspect(p,shore,false);
        if(end==null)return false;
        var pair=route(p);return end.equals(pair.a)||end.equals(pair.b);
    }
    private static void register(ServerPlayer p,String key){
        if(Fleet.line(p)!=null)return;
        var bin=p.blockPosition().below();
        var end=inspect(p,bin.west(2).below(),true);
        String error=end==null?"请站在亲手放的发货桶上。岸端也需亲手放置，并取得两处权限。":PortExchange.validate(p,end.shore,bin);
        if(error!=null){p.sendSystemMessage(Component.literal(error));return;}
        var book=log(p);var tag=new CompoundTag();
        tag.putLong("Pos",end.shore.asLong());tag.putUUID("Pier",end.pier);tag.putUUID("Stock",end.stock);
        book.put(key,tag);save(p,book);
        p.sendSystemMessage(Component.literal("已登记 "+key+" · "+end.shore.toShortString()));
    }
    private static String name(End e){return e==null?"待登记":e.shore.toShortString();}
    public static void dispatch(ServerPlayer p,Panel ui){
        var line=Fleet.line(p);
        if(line!=null)ui.add(Items.BELL,"船长来报 · "+line.report(),line.position()+"\n点击进入调度，可查看航线或紧急叫停。",PortRegistry::open);
    }
    public static void entry(ServerPlayer p,Panel ui){
        ui.add(Items.BELL,"船长跑商 · 两港登记与调度","鹭江、瀚岳专用。船主可留在主世界其他地方。远程查看进度或叫停。",PortRegistry::open);
    }
    private static void open(ServerPlayer p){
        Panel.open(p,"两港跑商 · 北上南归",(u,ui)->{
            var pair=route(u);var line=Fleet.line(u);
            if(line!=null){
                ui.add(Items.CLOCK,"刷新 · "+line.report(),line.position()+"\n船主在线时运行。请在关服或离开主世界前停船。",PortRegistry::open);
                ui.add(Items.IRON_TRAPDOOR,"叫停本趟 · 锁货断驱动","确认缓存后手动收杆。货物留在实际库存中，船体仍会滑行，已付工钱不退。",q->Fleet.recall(q,line));
            }else{
                ui.add(Items.BARREL,"登记母港 A · "+name(pair.a),"站到母港发货桶上。点击覆盖该港旧记录。",q->register(q,"A"));
                ui.add(Items.BARREL,"登记北港 B · "+name(pair.b),"站到北港发货桶上。点击覆盖该港旧记录。",q->register(q,"B"));
            }
            ui.info(Items.WRITABLE_BOOK,"航线 · "+(pair.issue()==null?"方向与距离合格":pair.issue()),
                "两港西向岸端同高同 X，发货桶在岸端以东两格、上方一格。两者均由船主亲手放置。\n岸端下接溜槽和三格横仓，东侧青混凝土顶放拉杆。船头朝北，右舷对母港。\n请预先勘测全线深水、两端和侧推净空。北上送货，在北港换货，倒航回母港交货。");
            ui.info(Items.PAPER,"上一趟",log(u).getString("Receipt"));
            ui.add(Items.SPYGLASS,"港务图册","查看双灯货栈和蒸汽船操作。",HarborManual::open);
        });
    }
}
