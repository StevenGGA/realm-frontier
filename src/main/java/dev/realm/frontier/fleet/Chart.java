package dev.realm.frontier.fleet;

import dev.realm.frontier.Panel;
import dev.realm.frontier.HarborManual;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

public final class Chart {
    private static final String KEY="RealmSeaMarksV1";
    private Chart(){}
    static List<BlockPos> marks(ServerPlayer player){
        long[] list=player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLongArray(KEY);
        var copy=new ArrayList<BlockPos>();
        for(long b:list)if(copy.size()<SeaPilot.MAX)copy.add(BlockPos.of(b));
        return copy;
    }
    private static void edit(ServerPlayer p,int action){
        var points=marks(p);
        if(action==0){
            if(points.isEmpty())return;
            points.removeLast();
        }else{
            var w=p.serverLevel();
            if(w!=p.server.overworld()||p.isFakePlayer()||!p.isAlive()||p.isSpectator())return;
            if(points.size()>=SeaPilot.MAX){p.sendSystemMessage(Component.literal("航线已满，请先删去末点。"));return;}
            var here=BlockPos.containing(dev.ryanhcode.sable.Sable.HELPER.projectOutOfSubLevel(w,p.position()));
            if(!w.hasChunkAt(here)||!w.getWorldBorder().isWithinBounds(here))return;
            BlockPos surface=null;
            for(int i=1;i>=-18;i--){
                var pos=here.above(i);
                if(w.getBlockState(pos).is(Blocks.WATER)&&w.isEmptyBlock(pos.above())){surface=pos;break;}
            }
            if(surface==null){p.sendSystemMessage(Component.literal("请在主世界开阔水面划船或游泳时记录。"));return;}
            if(!points.isEmpty()){
                var prev=points.getLast();
                if(Math.hypot((double)surface.getX()-prev.getX(),(double)surface.getZ()-prev.getZ())<6){
                    p.sendSystemMessage(Component.literal("请离上一航点至少六格。"));return;
                }
            }
            points.add(surface);
        }
        var data=p.getPersistentData();var keep=data.getCompound(Player.PERSISTED_NBT_TAG);
        keep.putLongArray(KEY,points.stream().mapToLong(BlockPos::asLong).toArray());data.put(Player.PERSISTED_NBT_TAG,keep);
    }
    public static void open(ServerPlayer player){
        Panel.open(player,"航海图 · 水面航点",(p,ui)->{
            var route=marks(p);
            ui.add(Items.COMPASS,"记录脚下水面 · "+route.size()+"/"+SeaPilot.MAX,
                "用小船勘查，沿航道中心按顺序记点。两点间直接行驶，拐弯处留足整条船的回转空间。船心到达末点后制动。"
                +"\n高级船在讲台选择航线，或用导航台上的磁石指针。不开区块强加载，不自动绕礁。",q->edit(q,1));
            if(!route.isEmpty())ui.add(Items.SHEARS,"撤销最后一处","只改你下次启航的路线。",q->edit(q,0));
            ui.add(Items.SPYGLASS,"返回港务图册","查看各级船型。",HarborManual::open);
            for(int i=0;i<route.size();i++){
                var pos=route.get(i);
                ui.info(Items.MAP,(i+1)+" · "+pos.toShortString(),i==0?"首个目标":"上一段直线约 "+Math.round(Math.hypot(pos.getX()-route.get(i-1).getX(),pos.getZ()-route.get(i-1).getZ()))+" 格");
            }
        });
    }
}
