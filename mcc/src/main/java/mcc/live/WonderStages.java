package mcc.live;

import com.ldtteam.structurize.api.RotationMirror;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.workorders.WorkOrderDecoration;
import com.mojang.logging.LogUtils;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;
import static mcc.live.WonderBuild.halt;
import static mcc.live.WonderBuild.note;

/** One approval authorizes exactly one rank. Its receipt survives pauses and restarts.
 * No advancement on disappearance of an order without verifying the installed blocks. */
final class WonderStages {
    private static final Map<WonderPlan,StageBook> books=new HashMap<>();
    static Path root(){return FMLPaths.GAMEDIR.get().resolve("blueprints/mcc_wonders");}
    static boolean applies(WonderPlan plan,CompoundTag d){
        if(d.getBoolean("staged"))return true;
        if(d.getBoolean("issued")||d.contains("revision")||d.getInt("done")>0)return false;
        return Files.exists(root().resolve("index/W01.stages.tsv"))||
               Files.exists(root().resolve("index/"+plan.code()+".stages.tsv"));
    }
    static StageBook book(WonderPlan plan,int i){
        return books.computeIfAbsent(plan,p->{
            try{return StageBook.read(root(),p,i==2?5:3);}
            catch(Exception e){
                LogUtils.getLogger().error("MCC: incomplete staged drawings {}",p.code(),e);
                return StageBook.INVALID;
            }
        });
    }
    static StageBook.Part current(CompoundTag t,int i){
        var d=t.getCompound("build"+i);
        if(!d.getBoolean("staged"))return null;
        var b=book(WonderPlan.of(Dominion.country(t),i),i);
        return b.revision().equals(d.getString("revision"))?b.part(d.getInt("done"),d.getInt("part")):null;
    }
    static void describe(IColony c,CompoundTag out,WonderPlan plan,int i){
        var b=book(plan,i);
        var d=out.getCompound("build"+i).copy();
        d.putBoolean("staged",true);
        d.putInt("total",b.ranks().size());
        d.putInt("blocks",b.blocks());
        d.putString("steps",b.ranks().stream().map(StageBook.Rank::name).collect(Collectors.joining("／")));
        int done=d.getInt("done");
        if(!b.ranks().isEmpty()){
            var r=b.ranks().get(Math.clamp(done,0,b.ranks().size()-1));
            d.putString("stageName",r.name());
            d.putInt("load",r.blocks());
            d.putInt("parts",r.parts().size());
            var next=b.part(done,d.getInt("part"));
            if(next!=null&&out.contains("survey"+i))
                d.putString("at",next.anchor(plan,BlockPos.of(out.getLong("survey"+i))).toShortString());
            if(d.getBoolean("issued")&&c!=null)
                d.putString("crew",GuildHook.workers(c,d.getInt("orderId")));
        }
        out.put("project"+i,d);
    }
    static boolean valid(CompoundTag d,IColony c,StageBook.Part part,BlockPos at){
        return d.getBoolean("issued")&&d.getInt("orderId")>0&&d.contains("anchor")
            &&d.getLong("anchor")==at.asLong()&&part.file().equals(d.getString("path"))
            &&Town.key(c).equals(d.getString("colony"));
    }
    private static void clear(CompoundTag d){
        for(String key:List.of("issued","orderId","anchor","path","colony"))d.remove(key);
    }
    static String accept(CompoundTag t,int i,StageBook b,CompoundTag d){
        int done=d.getInt("done"),n=d.getInt("part")+1;
        var r=b.ranks().get(done);
        clear(d);
        if(n<r.parts().size()){
            d.putInt("part",n);
            return note(t,i,r.name()+" · 已验收 "+n+"/"+r.parts().size()+" 区");
        }
        d.putInt("part",0);
        d.putInt("done",done+1);
        String next=done+1<b.ranks().size()?" · 可升级为"+b.ranks().get(done+1).name():" · 奇观落成";
        return halt(t,i,r.name()+" 已建成"+next);
    }
    static String run(IColony c,ServerPlayer player,CompoundTag t,WonderPlan plan,int i){
        ServerLevel l=player.serverLevel();
        String rights=WonderOrders.authorization(player,c);
        if(!rights.isEmpty())return halt(t,i,rights);
        var b=book(plan,i);
        if(b==StageBook.INVALID)return halt(t,i,"阶段图纸缺失或摘要不符，请检查建筑包并重启");
        var d=t.getCompound("build"+i);
        int done=d.getInt("done"),n=d.getInt("part");
        if(d.contains("revision")&&!b.revision().equals(d.getString("revision")))
            return halt(t,i,"图纸版本变更 · 保留原进度");
        var spec=b.part(done,n);
        if(spec==null||!t.contains("survey"+i))
            return halt(t,i,done==b.ranks().size()?"奇观已落成":"请核对阶段与选址记录");
        var entrance=BlockPos.of(t.getLong("survey"+i));
        String height=plan.heightProblem(l,entrance);
        if(!height.isEmpty())return halt(t,i,height);
        var at=spec.anchor(plan,entrance);
        var rank=b.ranks().get(done);
        var manager=c.getWorkManager();
        boolean issued=d.getBoolean("issued");
        if(issued){
            if(!valid(d,c,spec,at))return halt(t,i,"工单记录不符 · 暂停等待核对");
            var o=manager.getWorkOrder(d.getInt("orderId"));
            if(o!=null){
                if(!(o instanceof WorkOrderDecoration)||o.getColony()!=c||o.getWorkOrderType()!=WorkOrderType.BUILD||
                    o.getRotationMirror()!=RotationMirror.NONE||!"mcc_wonders".equals(o.getStructurePack())||
                    !spec.file().equals(o.getStructurePath())||!at.equals(o.getLocation()))
                    return halt(t,i,"工单编号已被占用，请核对市政厅");
                return note(t,i,rank.name()+" · 工单 #"+o.getID()+(o.isClaimed()?" 施工中":" 等待建筑工"));
            }
        }
        if(manager.getWorkOrders().values().stream().anyMatch(o->"mcc_wonders".equals(o.getStructurePack())))
            return halt(t,i,"市政厅已有另一张奇观工单，请先核对");
        if(!issued&&n==0&&done==0&&!d.getBoolean("staged")){
            var problem=street(l,entrance);
            if(!problem.isEmpty())return halt(t,i,problem);
        }
        String state=WonderOrders.checkDrawing(l,spec);
        if(WonderOrders.LOADING.equals(state))return note(t,i,"正在读取 "+rank.name());
        if(!state.isEmpty())return halt(t,i,state);
        if(issued){
            String check=WonderOrders.completed(l,spec.file(),at);
            if(check.isEmpty())return accept(t,i,b,d);
            if(WonderOrders.missing(check)){
                clear(d);
                return halt(t,i,"原工单已结束 · "+check+" · 核对后手动续建");
            }
            return unavailable(t,i,at,check);
        }
        String result=WonderOrders.enqueue(player,c,spec.file(),at,plan.code()+" "+rank.name()+" "+(n+1)+"/"+rank.parts().size(),entrance.getY());
        if(!result.isEmpty()&&!WonderOrders.PRESENT.equals(result))return unavailable(t,i,at,result);
        d.putBoolean("staged",true);d.putString("revision",b.revision());
        t.put("build"+i,d);
        if(WonderOrders.PRESENT.equals(result))return accept(t,i,b,d);
        for(var order:manager.getWorkOrders().values()){
            if(!"mcc_wonders".equals(order.getStructurePack())||!spec.file().equals(order.getStructurePath())||
                !at.equals(order.getLocation())||order.getID()<=0)continue;
            d.putBoolean("issued",true);d.putInt("orderId",order.getID());
            d.putLong("anchor",at.asLong());d.putString("path",spec.file());d.putString("colony",Town.key(c));
            return note(t,i,rank.name()+" · 已派工单 #"+order.getID()+" · 到建筑工小屋供料");
        }
        return halt(t,i,"请核对市政厅记录，禁止重复派工");
    }
    static String street(ServerLevel level,BlockPos p){
        if(!level.hasChunkAt(p))return "请返回南入口确认地坪";
        if(!level.getBlockState(p).isFaceSturdy(level,p,net.minecraft.core.Direction.UP))
            return "请站在南入口的实心地面上标记";
        // A pillar or a floating slab is not a surveyed street. No terrain is changed here.
        for(int k=1;k<=2;k++){
            var below=p.below(k);
            if(level.getBlockState(below).isAir()||!level.getFluidState(below).isEmpty())
                return "入口下方架空，请将标记放在街面或先补实地基";
        }
        for(var near:List.of(p.east(2),p.west(2),p.north(2))){
            if(!level.hasChunkAt(near)||!level.getBlockState(near).isFaceSturdy(level,near,net.minecraft.core.Direction.UP))
                return "入口与地面不齐，请先整平五格宽的入口";
        }
        return "";
    }
    private static String unavailable(CompoundTag t,int i,BlockPos at,String reason){
        if(WonderOrders.LOADING.equals(reason))return note(t,i,reason);
        if(WonderOrders.SITE.equals(reason))return note(t,i,"请靠近 "+at.toShortString()+" · 等待加载工地");
        return halt(t,i,reason);
    }
}
