package dev.realm.frontier.city;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.storage.StructurePacks;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.workorders.WorkOrderBuilding;
import net.minecraft.nbt.CompoundTag;
import com.minecolonies.api.items.component.HutBlockData;
import com.minecolonies.core.MineColonies;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.jobs.JobBuilder;
import com.minecolonies.core.network.messages.server.CreateColonyMessage;
import com.minecolonies.core.placementhandlers.main.SurvivalHandler;
import com.minecolonies.core.tileentities.TileEntityColonyBuilding;
import dev.realm.frontier.Frontier;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** One player's two approved sites. The authoritative state lives in the native colony,
 * physical cores and the work manager. No saved shadow buildings or synthetic population. */
public final class NativeFounding {
    public static final String PACK="Realm Settlers";
    private static final String HALL="fundamentals/townhall1.blueprint", HUT="fundamentals/builder1.blueprint";
    private final BlockPos hall,hut;
    private BlockPos target;
    private String status="请靠近市政厅预定位置";
    private UUID owner;
    private long next;
    private boolean hallPlaced,hutPlaced,requested,created,complete;
    private static final String RECEIPT="RealmSettlersStart";
    // A receipt can only prevent another attempt. It never certifies an order or a completed hut.
    static NativeFounding saved(ServerPlayer p){
        var t=p.getPersistentData().getCompound(RECEIPT);
        if(!t.hasUUID("Owner")||!p.getUUID().equals(t.getUUID("Owner"))||!t.contains("Hall")||!t.contains("Hut"))return null;
        return new NativeFounding(BlockPos.of(t.getLong("Hall")),BlockPos.of(t.getLong("Hut")));
    }
    private void reload(ServerPlayer p){
        var previous=saved(p);
        if(previous==null||!previous.hall.equals(hall))return;
        var t=p.getPersistentData().getCompound(RECEIPT);
        hallPlaced=t.getBoolean("PaidHall");
        created=t.getBoolean("Founded");
        if(previous.hut.equals(hut)){
            hutPlaced=t.getBoolean("PaidHut");
            requested=t.getBoolean("Requested");
        }
    }
    private void remember(ServerPlayer p){
        var t=new CompoundTag();
        t.putUUID("Owner",owner);
        t.putLong("Hall",hall.asLong());t.putLong("Hut",hut.asLong());
        t.putBoolean("PaidHall",hallPlaced);t.putBoolean("PaidHut",hutPlaced);
        t.putBoolean("Founded",created);t.putBoolean("Requested",requested);
        p.getPersistentData().put(RECEIPT,t);
    }
    private int buildRequest(IColony c){
        for(var job:c.getWorkManager().getWorkOrders().values()){
            if(!(job instanceof WorkOrderBuilding)||!hut.equals(job.getLocation()))continue;
            if((job.getWorkOrderType()==WorkOrderType.BUILD||job.getWorkOrderType()==WorkOrderType.UPGRADE)
                    &&job.getTargetLevel()>=1)return job.getID();
        }
        return -1;
    }

    public NativeFounding(BlockPos hall,BlockPos hut){
        this.hall=hall.immutable();this.hut=hut.immutable();target=this.hall;
    }
    public BlockPos target(){return target;}
    public String status(){return status;}
    private boolean waitFor(String reason){status=reason;return false;}
    private static boolean eligible(ServerPlayer p){
        return p.server.isSameThread()&&p.serverLevel()==p.server.overworld()&&!p.isFakePlayer()&&p.isAlive()
            &&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.mayBuild();
    }
    private static boolean manages(ServerPlayer p,IColony c){
        if(c==null||!p.getUUID().equals(c.getPermissions().getOwner()))return false;
        var rights=c.getPermissions();
        return rights.hasPermission(p,Action.ACCESS_HUTS)&&rights.hasPermission(p,Action.MANAGE_HUTS)
            &&rights.hasPermission(p,Action.PLACE_HUTS)&&rights.hasPermission(p,Action.PLACE_BLOCKS)
            &&rights.hasPermission(p,Action.BREAK_BLOCKS);
    }
    private static String space(ServerPlayer p,BlockPos at){
        var w=p.serverLevel();
        if(w.isOutsideBuildHeight(at.below())||w.isOutsideBuildHeight(at.above())||!w.hasChunkAt(at)
            ||!w.getWorldBorder().isWithinBounds(at)||Works.protectsSpawn(w,at)||!Frontier.allowed(p,at))
            return "核心位置不可营造 · "+at.toShortString();
        var here=w.getBlockState(at);
        if(!here.isAir()&&!here.is(Blocks.SHORT_GRASS)&&!here.is(Blocks.FERN))
            return "请先清理核心位置 · "+at.toShortString();
        var ground=w.getBlockState(at.below());
        if(!ground.isFaceSturdy(w,at.below(),Direction.UP)||ground.hasBlockEntity()
            ||!w.getFluidState(at).isEmpty()||!w.getBlockState(at.above()).getCollisionShape(w,at.above()).isEmpty())
            return "核心下方需要坚实地面，上方须留出净空 · "+at.toShortString();
        if(!w.getEntities((net.minecraft.world.entity.Entity)null,new AABB(at),e->e.isAlive()&&e.isPickable()).isEmpty())
            return "请让开核心位置 · "+at.toShortString();
        return null;
    }
    private static String core(ServerPlayer p,Block block){
        boolean tool=false,found=false;
        for(var stack:p.getInventory().items){
            if(stack.isEmpty())continue;
            if("structurize:sceptergold".equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()))tool=true;
            if(stack.is(block.asItem())){
                var info=HutBlockData.readFromItemStack(stack);
                if(info!=null&&(info.level()>0||info.pastable()))return "请将带等级或可粘贴的回收核心另存";
                found=true;
            }
        }
        if(!tool)return "随身背包需要建造工具";
        return found?null:"随身背包需要 "+block.getName().getString();
    }
    /** Functional huts only. Caller chooses a vetted pack and path, never arbitrary client files. */
    public static String placeHut(ServerPlayer p,BlockPos at,Block block,String pack,String path){
        if(!eligible(p)||!(block instanceof AbstractBlockHut<?>)||block==ModBlocks.blockHutTownHall)
            return "须由生存领主安置普通原生小屋";
        var c=IColonyManager.getInstance().getColonyByPosFromWorld(p.serverLevel(),at);
        if(!manages(p,c))return "请在本殖民地已划入且有权限的地块安置";
        return install(p,at,block,pack,path);
    }
    private static String install(ServerPlayer p,BlockPos at,Block block,String pack,String path){
        String reason=space(p,at);
        if(reason==null)reason=core(p,block);
        if(reason!=null)return reason;
        if(!StructurePacks.hasPack(pack)||StructurePacks.getStructurePack(pack)==null
            ||StructurePacks.getStructurePack(pack).isDisabled())return "未载入图纸包 "+pack;
        var w=p.serverLevel();
        var plan=StructurePacks.getBlueprint(pack,path,w.registryAccess());
        if(plan==null||plan.getPrimaryBlockOffset()==null||!plan.getBlockState(plan.getPrimaryBlockOffset()).is(block))
            return "图纸核心不符 · "+pack+" / "+path;
        int before=p.getInventory().countItem(block.asItem());
        // The same non-creative build-tool handler as MineColonies. It checks permissions,
        // validates the native blueprint, takes the stack and places only the anchor.
        new SurvivalHandler().handle(plan,pack,path,false,w,p,at,RotationMirror.NONE);
        p.getInventory().setChanged();
        p.inventoryMenu.broadcastChanges();
        if(!w.getBlockState(at).is(block))return "原生建造工具拒绝该位置 · "+at.toShortString();
        if(p.getInventory().countItem(block.asItem())!=before-1)
            throw new IllegalStateException("原生核心消耗异常 · "+at.toShortString());
        if(!(w.getBlockEntity(at) instanceof TileEntityColonyBuilding))return "核心尚未登记 · "+at.toShortString();
        return null;
    }

    private static final class Found extends CreateColonyMessage {
        Found(BlockPos hall){super(hall,false,"澄港",PACK,HALL);}
        void place(ServerPlayer p){super.onExecute(null,p);}
    }
    private boolean near(ServerPlayer p){
        return p.distanceToSqr(target.getCenter())<=16;
    }
    public boolean tick(ServerPlayer p){
        if(!eligible(p))return waitFor("请由生存玩家站在主世界主持营造");
        if(owner==null){owner=p.getUUID();reload(p);}
        if(!p.getUUID().equals(owner))return waitFor("开拓申请属于其他玩家");
        if(complete)return true;
        if(hall.equals(hut))return waitFor("市政厅和建筑工小屋不能重叠");
        var w=p.serverLevel();long now=w.getGameTime();
        if(now<next)return false;
        next=now+5;
        var manager=IColonyManager.getInstance();
        var c=manager.getIColonyByOwner(w,p);
        if(c==null){
            target=hall;
            if(created)return waitFor("等待原生市政厅登记");
            if(!near(p))return waitFor("请走到市政厅核心旁 · "+hall.toShortString());
            var cfg=MineColonies.getConfig().getServer();
            var spawn=w.getSharedSpawnPos();
            double distance=Math.hypot(hall.getX()-spawn.getX(),hall.getZ()-spawn.getZ());
            if(distance<cfg.minDistanceFromWorldSpawn.get()||distance>cfg.maxDistanceFromWorldSpawn.get()
                ||!manager.isFarEnoughFromColonies(w,hall)||!Frontier.allowed(p,hall))
                return waitFor("市政厅未通过出生点、间距或权限检查");
            if(!w.getBlockState(hall).is(ModBlocks.blockHutTownHall)){
                if(hallPlaced)return waitFor("原市政厅核心已被移除，请重新规划");
                String reason=core(p,ModBlocks.blockHutBuilder);
                if(reason==null)reason=space(p,hut);
                if(reason==null)reason=install(p,hall,ModBlocks.blockHutTownHall,PACK,HALL);
                if(reason!=null)return waitFor(reason);
                hallPlaced=true;remember(p);
                return waitFor("已交付市政厅核心，准备创建殖民地");
            }
            if(!hallPlaced)return waitFor("这里已有市政厅核心，请在原生界面核实归属后建城");
            if(!(w.getBlockEntity(hall) instanceof TileEntityColonyBuilding tile)||tile.getColony()!=null
                ||!PACK.equals(tile.getPackName())||!HALL.equals(tile.getBlueprintPath()))
                return waitFor("请核对市政厅核心的所属和图纸");
            created=true;
            new Found(hall).place(p);
            if(manager.getIColonyByOwner(w,p)!=null)remember(p);
            return waitFor("已提交原生建城申请");
        }
        var town=c.getServerBuildingManager().getTownHall();
        if(town==null)return waitFor("原生市政厅登记中");
        if(!hall.equals(town.getPosition())||!manages(p,c))return waitFor("市政厅位置或原生权限不符");
        if(!created){created=true;remember(p);}
        target=hut;
        if(!near(p)&&(!w.hasChunkAt(hut)||!w.getBlockState(hut).is(ModBlocks.blockHutBuilder)))
            return waitFor("请走到建筑工小屋核心旁 · "+hut.toShortString());
        if(!w.hasChunkAt(hut)||manager.getColonyByPosFromWorld(w,hut)!=c)
            return waitFor("等待建筑工地划入本殖民地");
        if(!w.getBlockState(hut).is(ModBlocks.blockHutBuilder)){
            if(hutPlaced||requested||manager.getBuilding(w,hut)!=null||buildRequest(c)>=0)
                return waitFor("原工棚核心已被移除或仍在登记，请核对原生记录");
            String reason=placeHut(p,hut,ModBlocks.blockHutBuilder,PACK,HUT);
            if(reason!=null)return waitFor(reason);
            hutPlaced=true;remember(p);
            return waitFor("已交付建筑工小屋核心，等待雇员");
        }
        if(!(manager.getBuilding(w,hut) instanceof BuildingBuilder builder)||builder.getColony()!=c)
            return waitFor("等待原生建筑工岗位登记");
        var slot=builder.getModule(BuildingModules.BUILDER_WORK);
        var worker=slot.getFirstCitizen();
        if(worker==null&&!near(p))return waitFor("请走近工棚确认指派 · "+hut.toShortString());
        if(worker==null){
            worker=c.getCitizenManager().getCitizens().stream().filter(a->!a.isChild()&&!a.isPaused()
                &&a.getJob()==null&&a.getEntity().filter(e->e.isAlive()&&!e.isRemoved()).isPresent()).findFirst().orElse(null);
            if(worker==null)return waitFor("等待待业成年居民自然迁入 · 已登记 "+c.getCitizenManager().getCitizens().size()+" 人");
            if(!slot.assignCitizen(worker))return waitFor("原生岗位暂不能接收居民");
        }
        if(!(worker.getJob() instanceof JobBuilder job)||job.getWorkBuilding()!=builder||!slot.hasAssignedCitizen(worker)
            ||worker.getEntity().filter(e->e.isAlive()&&!e.isRemoved()).isEmpty())
            return waitFor("等待原生建筑工到岗");
        int order=buildRequest(c);
        if(builder.getBuildingLevel()==0&&order<0){
            if(builder.isPendingConstruction())return waitFor("已有其他原生工单，等待核验");
            if(requested)return waitFor("小屋工单未登记或已取消，请在原生小屋核对后重新派工");
            if(!near(p))return waitFor("请走近工棚确认建造 · "+hut.toShortString());
            requested=true;remember(p);
            builder.requestUpgrade(p,BlockPos.ZERO);
            order=buildRequest(c);
            if(order<0)return waitFor("正在核对一级建造请求");
        }
        requested=true;remember(p);complete=true;
        status="原生建筑工 #"+worker.getId()+" 已到岗 · "+(builder.getBuildingLevel()==0?"一级小屋工单 #"+order+" 已入队":"小屋已经建成");
        return true;
    }
}
