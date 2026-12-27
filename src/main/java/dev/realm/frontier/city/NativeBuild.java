package dev.realm.frontier.city;

import com.ldtteam.structurize.api.RotationMirror;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.workorders.WorkOrderDecoration;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/** A MineColonies decoration request, not a free-town build tick or a new functional hut.
 *  Persist result.orderId and result.path together. All methods run on the logical server thread. */
final class NativeBuild {
    private NativeBuild(){}
    record Result(boolean ok,int orderId,String path,String message){}
    private static String label(String id){
        return switch(id){
            case "FIELD_PEN" -> "牧场围栏";
            case "FIELD_FARM" -> "农田界桩";
            case "FIELD_WOOD" -> "树场界桩";
            default -> Borough.names.getOrDefault(id,id);
        };
    }
    private static Result error(String message){return new Result(false,0,"",message);}

    static Result submit(ServerPlayer p,IColony colony,String id,Map<BlockPos,BlockState> worldPlan){
        return submit(p,colony,id,worldPlan,Map.of());
    }

    static Result submit(ServerPlayer p,IColony colony,String id,Map<BlockPos,BlockState> worldPlan,
                         Map<BlockPos,BlockState> previousWorldPlan){
        if(NativeMill.ID.equals(id))return error("请从山岩磨选厂的已竣工地块委托安装");
        return submit(p,colony,id,worldPlan,previousWorldPlan,-1);
    }

    static Result installMill(ServerPlayer p,IColony colony,int key){
        if(key<0)return error("请选择已建成的山岩磨选厂");
        return submit(p,colony,NativeMill.ID,Map.of(),Map.of(),key);
    }

    private static Result submit(ServerPlayer p,IColony colony,String id,Map<BlockPos,BlockState> worldPlan,
                                 Map<BlockPos,BlockState> previousWorldPlan,int millKey){
        var w=p.serverLevel();
        if(!p.server.isSameThread()||w!=p.server.overworld()||p.isFakePlayer()||!p.isAlive()
            ||!p.mayBuild()||p.isSpectator()||!current(w,colony))return error("请由本殖民地领主在主世界派工");
        var rights=colony.getPermissions();
        if(!p.getUUID().equals(rights.getOwner())||!rights.hasPermission(p,Action.ACCESS_HUTS)
                ||!rights.hasPermission(p,Action.MANAGE_HUTS)||!rights.hasPermission(p,Action.PLACE_BLOCKS)
                ||!rights.hasPermission(p,Action.BREAK_BLOCKS))return error("缺少本殖民地领主或营造权限");
        if(id==null||!id.matches("[a-zA-Z0-9_]{1,32}"))return error("蓝图编号无效");
        NativeBuildPlot site;
        try{
            site=millKey<0?NativeBuildPlot.inspect(p,colony,worldPlan,previousWorldPlan):
                NativeBuildPlot.mill(p,colony,NativeDistrict.millCenter(p,colony,millKey));
        }catch(IllegalArgumentException rejected){
            return error(rejected.getMessage());
        }
        WorkOrderDecoration order=null;
        try{
            var drawing=NativeBuildPack.publish(w,colony.getID(),id,site);
            // Same creation path as DecorationBuildRequestMessage. Plans are already rotated in
            // world space. No forced builder claim, priority change, creative placement or material grant.
            order=WorkOrderDecoration.create(WorkOrderType.BUILD,NativeBuildPack.PACK,drawing.path(),
                millKey<0?label(id):NativeMill.TITLE,drawing.anchor(),RotationMirror.NONE,0);
            order.setColony(colony);
            order.setBlueprint(drawing.blueprint(),w);
            colony.getWorkManager().addWorkOrder(order,false);
            if(!pending(colony,order.getID(),drawing.path()))return error("原生工单未入队，请检查殖民地边界");
            return new Result(true,order.getID(),drawing.path(),progress(colony,order));
        }catch(IOException|RuntimeException ex){
            LogUtils.getLogger().error("Could not file native district blueprint "+id,ex);
            // WorkManager enters the order before notifying players and placing construction tape.
            // If a callback failed, keep the actual ID so a retry cannot replace an existing order.
            if(order!=null && pending(colony,order.getID(),order.getStructurePath()))
                return new Result(true,order.getID(),order.getStructurePath(),"原生工单已入队，回调异常，请查看市政厅");
            return error("原生蓝图登记失败，请检查 blueprints/realmfrontier_native 和日志");
        }
    }

    private static boolean current(ServerLevel w,IColony c){
        return w.getServer().isSameThread()&&c!=null&&c.getWorld()==w
            &&IColonyManager.getInstance().getColonyByWorld(c.getID(),w)==c;
    }

    static boolean pending(IColony colony,int orderId,String path){
        if(colony==null||orderId<=0||path==null||path.isEmpty())return false;
        var job=colony.getWorkManager().getWorkOrder(orderId);
        return job instanceof WorkOrderDecoration && NativeBuildPack.PACK.equals(job.getStructurePack())
            &&path.equals(job.getStructurePath());
    }

    private static String progress(IColony c,WorkOrderDecoration job){
        String title="原生工单 #"+job.getID()+" · ";
        if(!job.isClaimed())return title+(job.canBeResolved(c,1)?"等待建筑工领取":"等待一级建筑工小屋及雇员");
        String state=job.isRequested()?"已提出材料需求":"已接单";
        return title+state+" · 建筑工小屋 "+job.getClaimedBy().toShortString();
    }

    static boolean finished(ServerLevel w,IColony c,int orderId,String path,Map<BlockPos,BlockState> worldPlan){
        return inspect(w,c,orderId,path,worldPlan).verified();
    }

    static String status(ServerLevel w,IColony c,int orderId,String path,Map<BlockPos,BlockState> worldPlan){
        return inspect(w,c,orderId,path,worldPlan).message();
    }

    record Check(boolean verified,String message){}
    private static Check waiting(String reason){return new Check(false,reason);}
    static Check inspect(ServerLevel w,IColony c,int orderId,String path,Map<BlockPos,BlockState> worldPlan){
        if(!current(w,c))return waiting("原生殖民地暂不可用");
        if(orderId<=0||path==null||path.isEmpty())return waiting("尚未提交原生工单");
        if(pending(c,orderId,path))return waiting(progress(c,(WorkOrderDecoration)c.getWorkManager().getWorkOrder(orderId)));
        if(c.getWorkManager().getWorkOrder(orderId)!=null)return waiting("工单编号已变，请核对市政厅");
        if(worldPlan==null||worldPlan.isEmpty()||!path.startsWith(NativeBuildPack.prefix(c.getID(),NativeBuildPlot.origin(worldPlan))))
            return waiting("工单与地块不符，未认定竣工");
        // Colony removal alone can also mean cancellation. Test the real blocks before unlocking
        // the next tier. No claim about who placed them after a cancellation is implied.
        var cm=IColonyManager.getInstance();
        int real=0;
        for(var cell:worldPlan.entrySet()){
            var at=cell.getKey();
            var required=cell.getValue();
            if(required.isAir())continue;
            if(!w.hasChunkAt(at))return waiting("工单已结束，等待加载工地核验");
            if(!w.getWorldBorder().isWithinBounds(at)||cm.getColonyByPosFromWorld(w,at)!=c)
                return waiting("地块已不在本殖民地，不能核验");
            if(!NativeBuildPlot.matches(w.getBlockState(at),required))
                return waiting("工单已撤销或现场未完成 · "+at.toShortString()+"，可清理后重提");
            real++;
        }
        if(real==0)return waiting("没有实体方块，未认定竣工");
        if(!NativeBuildPack.cleared(w,path))return waiting("上一期结构尚未清理或缺少升级蓝图");
        return new Check(true,"工单已结束，现场图纸核验通过");
    }
}
