package dev.realm.frontier.city;

import static net.minecraft.commands.Commands.literal;
import com.minecolonies.api.colony.IColonyManager;
import dev.realm.frontier.Frontier;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Only the current player's explicit startup request runs. Native placed buildings
 * and commitments survive cancellation; the two surveys expire with the session. */
@EventBusSubscriber(modid=Frontier.ID)
public final class NativeFoundingCommands {
    private NativeFoundingCommands(){}
    private static final class Draft {
        BlockPos hall,hut;
        NativeFounding active;
        String notified;
        long expiry;
    }
    private static final Map<ServerPlayer,Draft> drafts=new WeakHashMap<>();
    private static int say(ServerPlayer p,String text){
        p.sendSystemMessage(Component.literal("开拓营地 · "+text));
        return 1;
    }
    private static String coords(BlockPos pos){return pos==null?"未选":pos.toShortString();}
    @SubscribeEvent public static void register(RegisterCommandsEvent e){
        var root=literal("realmsettle").executes(c->command(c.getSource().getPlayerOrException(),"status"));
        for(String key:List.of("hall","builder","status","confirm","cancel","resume"))
            root.then(literal(key).executes(c->command(c.getSource().getPlayerOrException(),key)));
        e.getDispatcher().register(root);
    }
    private static int command(ServerPlayer p,String key){
        if(key.equals("cancel")){
            drafts.remove(p);
            return say(p,"已停止本次开拓。已用的核心、原生居民、建筑和已入队工单均保留。");
        }
        if(p.serverLevel()!=p.server.overworld()||p.isFakePlayer()||!p.isAlive()
            ||p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL)return say(p,"请在主世界生存模式使用。");
        var d=drafts.computeIfAbsent(p,unused->new Draft());
        if(d.active!=null)return say(p,d.active.status()+"。输入 /realmsettle cancel 可停止后续操作。");
        if(key.equals("resume")){
            d.active=NativeFounding.saved(p);
            if(d.active==null)return say(p,"没有本人的开拓回执。请先标记市政厅和小屋。");
            d.expiry=p.serverLevel().getGameTime()+20L*60*15;
            return say(p,"按本人上次的两处坐标继续，核对原生居民与在建工单。/realmsettle cancel 停止。");
        }
        var c=IColonyManager.getInstance().getIColonyByOwner(p.serverLevel(),p);
        var hall=c==null?null:c.getServerBuildingManager().getTownHall();
        if(hall!=null)d.hall=hall.getPosition().immutable();
        if(key.equals("hall")||key.equals("builder")){
            if(!p.onGround()||p.isPassenger())return say(p,"请下坐骑并站稳，脚下这一格将成为核心的位置。");
            if(key.equals("builder"))d.hut=p.blockPosition().immutable();
            else if(hall==null)d.hall=p.blockPosition().immutable();
            else return say(p,"沿用原生市政厅 · "+coords(d.hall));
        }
        if(d.hall==null||d.hut==null)return say(p,"市政厅 "+coords(d.hall)+"，工棚 "+coords(d.hut)
            +"。站在计划放核心的位置，分别输入 /realmsettle hall 和 /realmsettle builder。重登后可用 /realmsettle resume 继续。");
        if(d.hall.equals(d.hut))return say(p,"请重新选择工棚位置，让两座小屋留有扩建空间。");
        if(!key.equals("confirm"))return say(p,"市政厅 "+coords(d.hall)+"，工棚 "+coords(d.hut)
            +"。背包留建造工具，每处新址消耗对应核心。将以澄港建城，委托原生建筑工建自己的小屋。"
            +"请先让开核心，检查两处空地，再输入 /realmsettle confirm。");
        d.active=new NativeFounding(d.hall,d.hut);
        d.expiry=p.serverLevel().getGameTime()+20L*60*15;
        return say(p,"已确认。请依次靠近两处核心，站在它旁边。/realmsettle 查看进度，/realmsettle cancel 停止。");
    }
    @SubscribeEvent public static void tick(PlayerTickEvent.Post e){
        if(!(e.getEntity() instanceof ServerPlayer p)||p.tickCount%20!=0)return;
        var d=drafts.get(p);
        if(d==null||d.active==null)return;
        if(!p.isAlive()||p.serverLevel()!=p.server.overworld()||p.serverLevel().getGameTime()>d.expiry
            ||p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL){
            drafts.remove(p);say(p,"开拓已停止，可重新选址。已有原生进度保留。");return;
        }
        boolean done;
        try{done=d.active.tick(p);}
        catch(RuntimeException ex){
            drafts.remove(p);
            com.mojang.logging.LogUtils.getLogger().error("Native settlement request stopped at {}",d.active.target(),ex);
            say(p,"操作中止，请查看现有核心和原生工单，确认后再继续。");return;
        }
        var notice=d.active.status();
        if(!notice.equals(d.notified)){say(p,notice);d.notified=notice;}
        if(done){
            drafts.remove(p);
            say(p,"按小屋请求提供材料、工具和食物。完工后在领主手册的原生内政中画路划区。");
        }
    }
}
