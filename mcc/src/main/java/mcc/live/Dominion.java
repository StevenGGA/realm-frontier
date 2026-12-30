package mcc.live;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.entity.ai.JobStatus;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import static mcc.live.CivicWork.*;
import static mcc.live.Province.*;

/** One ledger per dimension/colony. No player progress or inventory is authoritative for a colony. */
public final class Dominion extends SavedData {
    private static final Logger LOG=LogUtils.getLogger();
    private static final Factory<Dominion> FACTORY=new Factory<>(()->new Dominion(new CompoundTag()),(n,p)->new Dominion(n),null);
    private final CompoundTag all;
    private Dominion(CompoundTag tag){all=tag.getCompound("lands");}
    public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider){tag.put("lands",all.copy());return tag;}
    static Dominion get(MinecraftServer s){return s.overworld().getDataStorage().computeIfAbsent(FACTORY,"mcc_dominion");}
    static CompoundTag snapshot(MinecraftServer s,IColony c){
        return get(s).all.getCompound(Town.key(c)).copy();
    }
    static void forget(MinecraftServer s,IColony c){
        var db=get(s);
        if(db.all.contains(Town.key(c))){db.all.remove(Town.key(c));db.setDirty();}
    }

    private static boolean local(IColony c,ServerLevel l,BlockPos p){
        return l.hasChunkAt(p)&&IColonyManager.getInstance().getColonyByPosFromWorld(l,p)==c;
    }
    private static boolean owner(ServerPlayer p,IColony c){return p.getUUID().equals(c.getPermissions().getOwner());}
    static int country(CompoundTag t){return t.getInt("civ")-1;}
    static BlockPos anchor(CompoundTag s){return BlockPos.of(s.getLong("pos"));}
    private static void inc(CompoundTag t,String k){t.putInt(k,Math.min(999999999,1+t.getInt(k)));}
    private static int pop(IColony c){return c.getCitizenManager().getCurrentCitizenCount();}
    private static boolean university(IColony c){
        for(var b:c.getServerBuildingManager().getBuildings().values())
            if(b.isBuilt()&&b.getBuildingLevel()>0&&b.getBuildingType()==ModBuildings.university.get())return true;
        return false;
    }
    // V1 order indices and buildings have different meanings. Never replay a different
    // recipe against an existing barrel. Preserve costs, tech, peak, titles and old bindings.
    static boolean migrate(CompoundTag t) {
        if(!t.contains("civ")||t.getInt("edition")>=2)return false;
        var previous=new CompoundTag();
        for(int i=0;i<3;i++)if(t.contains("s"+i)){
            previous.put("s"+i,t.getCompound("s"+i).copy());
            t.remove("s"+i);
        }
        if(!previous.isEmpty())t.put("previousSites",previous);
        t.putInt("edition",2);
        t.putInt("source",0);
        if(t.getInt("remaining")>0){
            t.putInt("carriedSeconds",t.getInt("remaining"));
            t.putInt("remaining",0);
        }
        return true;
    }
    private static CompoundTag record(Dominion db,IColony c){
        String k=Town.key(c);
        var t=db.all.getCompound(k);
        if(migrate(t))db.setDirty();
        int peak=c.getWorld() instanceof ServerLevel l?Math.max(pop(c),Town.recordedPeak(l,c)):pop(c);
        if(peak>t.getInt("peak")){
            t.putInt("peak",peak);
            if(db.all.contains(k))db.setDirty();
        }
        return t;
    }
    private static String identity(IColony c,CompoundTag t){
        return Town.key(c)+"-"+t.getInt("civ");
    }
    private static void send(ServerPlayer p,IColony c,CompoundTag t,String feedback){
        CompoundTag out=new CompoundTag();
        if(c!=null){
            out=t.copy();
            WonderBuild.describe(c,out);
            out.putString("key",identity(c,t));out.putBoolean("owner",owner(p,c));
            out.putInt("population",pop(c));out.putString("title",c.getName());
            out.putBoolean("university",university(c));
            out.putString("dimension",c.getDimension().location().toString());
            out.putBoolean("inside",p.level()==c.getWorld()&&local(c,p.serverLevel(),p.blockPosition()));
        }
        out.putString("message",feedback);
        CompoundTag tag=new CompoundTag();tag.put("dominion",out);
        PacketDistributor.sendToPlayer(p,new Bridge.State(tag));
    }
    public static int command(ServerPlayer p,String[] args){
        var db=get(p.server);
        var c=Town.linked(p,IColonyManager.getInstance().getAllColonies());
        if(c==null){send(p,null,new CompoundTag(),"");return 1;}
        CompoundTag t=record(db,c);
        if(args.length<2||args[1].equals("view")){send(p,c,t,"");return 1;}
        String message;
        if(!owner(p,c))message="只有领主可以下令";
        else if(p.level()!=c.getWorld()||!local(c,p.serverLevel(),p.blockPosition()))message="请返回本领地再下令";
        else if(args.length<4||!identity(c,t).equals(args[2]))message="领地已切换，请重新选择";
        else try{
            int value=Bridge.num(args,3,0,89);
            message=apply(p,c,t,args[1],value);
            if(country(t)>=0){db.all.put(Town.key(c),t);db.setDirty();}
        }catch(NumberFormatException ex){message="指令参数不正确";}
        send(p,c,t,message);
        return 1;
    }
    private static String apply(ServerPlayer p,IColony c,CompoundTag t,String cmd,int n){
        int id=country(t);
        if(cmd.equals("found")){
            if(id>=0)return "本领地已立国";
            if(n<0||n>=nationCount())return "未知文明";
            if(pop(c)<25)return "需要 25 名现有居民";
            var cost=charter(n).tech().getFirst().cost();
            String error=spend(p.getInventory(),List.of(cost));
            if(!error.isEmpty())return error;
            t.putInt("civ",n+1);t.putInt("known",1);t.putInt("edition",2);
            return "确立文明 · "+charter(n).name();
        }
        if(id<0||id>=nationCount())return "先确立文明";
        var def=charter(id);
        int known=t.getInt("known");
        switch(cmd){
            case "study" -> {
                if(n<1||n>4)return "未知技术";
                String reason=study(t,n,university(c));if(!reason.isEmpty())return reason;
                var tech=def.tech().get(n);
                String error=spend(p.getInventory(),List.of(tech.cost()));
                if(!error.isEmpty())return error;
                t.putInt("known",known|(1<<n));
                if((n==2||n==4)&&t.getInt("policy")==0)t.putInt("policy",n);
                return "研究完成 · "+tech.title();
            }
            case "policy" -> {
                if((n!=2&&n!=4)||(known&(1<<n))==0)return "请先掌握这项专精";
                if(t.getBoolean("imperial"))return "帝都已联用两项专精";
                if(t.getInt("remaining")>0)return "典礼结束后可换线";
                for(int i=0;i<2;i++)if(t.getCompound("s"+i).getInt("progress")>0)return "请先结束当前批次或暂停工位";
                t.putInt("policy",n);
                return "执政 · "+def.tech().get(n).title();
            }
            case "construct","suspend" -> {return WonderBuild.control(p,c,t,n,cmd.equals("construct"));}
            case "survey" -> {
                if(n<0||n>=3)return "未知规划";
                if(WonderBuild.locked(t,n))return "已派工，入口已锁定";
                String reason=gate(t,n);if(!reason.isEmpty())return reason;
                var level=p.serverLevel();
                var plan=WonderPlan.of(id,n);
                var at=p.blockPosition().below();
                String problem=plan.heightProblem(level,at);
                if(!problem.isEmpty())return problem;
                if(WonderStages.applies(plan,t.getCompound("build"+n))){
                    problem=WonderStages.street(level,at);
                    if(!problem.isEmpty())return problem;
                }
                for(int j=0;j<3;j++)if(j!=n&&t.contains("survey"+j)){
                    var other=WonderPlan.of(id,j);
                    var q=BlockPos.of(t.getLong("survey"+j));
                    if(Math.abs(at.getX()-q.getX())<=plan.width()/2+other.width()/2+2&&
                        at.getZ()+2>=q.getZ()-other.depth()+1&&q.getZ()+2>=at.getZ()-plan.depth()+1)
                        return "与"+other.title()+"的预留用地重叠";
                }
                // Record an entrance only. Do not load neighbouring chunks, claim land,
                // check blueprint completion or grant an achievement for a survey.
                t.remove("build"+n);t.putLong("survey"+n,at.asLong());
                return plan.code()+" 南入口已标记 · 未占地";
            }
            case "unmark" -> {
                if(n<0||n>=3)return "未知规划";
                if(WonderBuild.locked(t,n))return "已派工，入口已锁定";
                t.remove("build"+n);t.remove("survey"+n);return "已清除规划点";
            }
            case "crown" -> {
                if(t.getBoolean("imperial"))return "已是帝都";
                if(pop(c)<250)return "加冕需要 250 名现有居民";
                if((known&20)!=20)return "请先完成两支进阶研究";
                if(t.getInt("remaining")>0)return "请等活动结束";
                t.putBoolean("imperial",true);
                return "帝都加冕 · 两支专精同时生效";
            }
            case "order","bind" -> {
                if(n<0||n>=def.orders().size())return "未知工序";
                Order o=def.orders().get(n);int i=o.site();
                String reason=gate(t,i);if(!reason.isEmpty())return reason;
                if((active(t)&1<<o.tech())==0)return "对应技术尚未生效";
                CompoundTag s=t.getCompound("s"+i);
                if(cmd.equals("order")){
                    if(!t.contains("s"+i))return "尚未绑定工位";
                    if(i==1&&t.getInt("remaining")>0)return "活动结束后可换单";
                    if(s.getInt("order")!=n){
                        s.putInt("order",n);s.putInt("progress",0);
                        s.putBoolean("delivered",false);
                    }
                    s.putBoolean("pause",false);s.putString("status","等待工位检查");
                    return "开始 · "+o.title();
                }
                if(t.contains("s"+i))return "先解除原工位";
                HitResult ray=p.pick(5,0,false);
                if(!(ray instanceof BlockHitResult b)||ray.getType()!=HitResult.Type.BLOCK)return "请瞄准下方原料木桶";
                BlockPos a=b.getBlockPos();
                if(!local(c,p.serverLevel(),a))return "原料桶必须在本领地";
                var boxes=barrels(p.serverLevel(),a);
                if(boxes==null||!boxes.from.canOpen(p)||!boxes.to.canOpen(p))
                    return "需上下两只可用木桶，瞄准下桶";
                for(int k=0;k<2;k++)if(t.contains("s"+k)){
                    BlockPos other=anchor(t.getCompound("s"+k));
                    if(a.getX()==other.getX()&&a.getZ()==other.getZ()&&Math.abs(a.getY()-other.getY())<2)
                        return "此木桶已用于其他工位";
                }
                s.putInt("order",n);s.putLong("pos",a.asLong());s.putString("status","等待工位检查");
                t.put("s"+i,s);
                return "工位已接入 · "+o.title();
            }
            case "stop","release" -> {
                if(n<0||n>=2||!t.contains("s"+n))return "工位未绑定";
                if(n==1&&t.getInt("remaining")>0)return "活动结束后可暂停或拆除";
                CompoundTag s=t.getCompound("s"+n);
                if(t.getInt("source")==n+1)t.putInt("source",0);
                if(cmd.equals("release")){
                    t.remove("s"+n);return "已解除，桶内实物原地保留";
                }
                s.putBoolean("pause",true);s.putInt("progress",0);s.putString("status","已暂停 · 原料未扣");
                return "已暂停，当前批次清零";
            }
            case "invoke" -> {
                if(!t.contains("s1")||t.getInt("made1")==0)return "第二座须先完成首批交付";
                boolean credit=t.getInt("carriedSeconds")>0;
                if(t.getInt("remaining")>0||(!credit&&t.getInt("cool")>0))return "活动冷却中";
                var s=t.getCompound("s1");BlockPos a=anchor(s);
                if(!a.closerToCenterThan(p.position(),8))return "请到第二座工位 8 格内主持活动";
                int index=s.getInt("order");
                if(index<0||index>=def.orders().size())return "请重选工序";
                var order=def.orders().get(index);
                if(order.site()!=1||(active(t)&1<<order.tech())==0)return "请启用对应技术";
                if(s.getBoolean("pause")||!s.getBoolean("delivered"))return "当前工序需先交付一批";
                var check=check(c,p.serverLevel(),a,order,new HashSet<>());
                if(check.problem!=null)return check.problem;
                if(!check.boxes.from.canOpen(p))return "工位不可用";
                if(!credit){
                    String error=spend(p.getInventory(),def.fee());
                    if(!error.isEmpty())return error;
                }
                int seconds=credit?Math.min(def.duration(),t.getInt("carriedSeconds")):def.duration();
                t.remove("carriedSeconds");
                t.putInt("activitySeconds",seconds);
                t.putInt("remaining",seconds);t.putInt("cool",Math.max(t.getInt("cool"),def.cooldown()));
                return "已开启 · "+def.action();
            }
            default -> {return "未知领地操作";}
        }
    }

    private record Barrels(BarrelBlockEntity from,BarrelBlockEntity to){}
    private static Barrels barrels(ServerLevel l,BlockPos a){
        if(l.hasChunkAt(a)&&l.getBlockEntity(a) instanceof BarrelBlockEntity in&&
                l.getBlockEntity(a.above()) instanceof BarrelBlockEntity out&&in.getLootTable()==null&&out.getLootTable()==null)
            return new Barrels(in,out);
        return null;
    }
    private record Check(Barrels boxes,String problem,String employee,UUID worker){
        Check(String problem){this(null,problem,"",null);}
    }
    private static Check check(IColony c,ServerLevel level,BlockPos pos,Order o,Set<UUID> busy){
        if(!level.hasChunkAt(pos))return new Check("区块未加载");
        if(!local(c,level,pos))return new Check("领地边界已变");
        Barrels pair=barrels(level,pos);
        if(pair==null)return new Check("上下木桶不完整");
        boolean rotating=false;
        for(Direction side:Direction.Plane.HORIZONTAL){
            BlockPos p=pos.relative(side);
            if(level.hasChunkAt(p)&&level.getBlockEntity(p) instanceof KineticBlockEntity k
                    &&Float.isFinite(k.getSpeed())&&Math.abs(k.getSpeed())>=1&&!k.isOverStressed()){
                rotating=true;break;
            }
        }
        if(!rotating)return new Check("下桶侧面缺少转动中的动力部件");
        String reason="附近没有对应岗位";
        for(var data:c.getCitizenManager().getCitizens()){
            var work=data.getWorkBuilding();
            if(work==null||data.getJob()==null||work.getColony()!=c||!work.isBuilt()||work.getBuildingLevel()<1)continue;
            BlockPos at=work.getPosition();
            if(!pos.closerThan(at,32)||!level.hasChunkAt(at)||c.getServerBuildingManager().getBuilding(at)!=work)continue;
            var hut=BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock());
            if(!hut.getNamespace().equals("minecolonies"))continue;
            String path=hut.getPath();
            if(!path.startsWith("blockhut")||!("|"+o.jobs()+"|").contains("|"+path.substring(8)+"|"))continue;
            reason="等待居民到岗 · 24 格内";
            var entity=data.getEntity().orElse(null);
            if(entity==null||!entity.isAlive()||entity.level()!=level||data.isAsleep()||entity.isBaby()||
                !entity.blockPosition().closerThan(pos,24)||!data.isWorking()||data.getJobStatus()==JobStatus.STUCK)continue;
            if(busy.contains(entity.getUUID())){reason="该居民正负责另一座工位";continue;}
            return new Check(pair,null,entity.getName().getString(),entity.getUUID());
        }
        return new Check(reason);
    }

    private static void tickLand(IColony c,ServerLevel l,CompoundTag t){
        int id=country(t); if(id<0||id>=nationCount())return;
        var def=charter(id);var nation=rules(id);
        int bits=active(t),remaining=t.getInt("remaining");boolean imperial=t.getBoolean("imperial");
        BlockPos center=null;int highest=-1;
        Set<UUID> busy=new HashSet<>();
        // A delivered service reserves its worker even while waiting for the next shipment.
        for(int i=1;i>=0;i--){
            if(!t.contains("s"+i))continue;
            var s=t.getCompound("s"+i);
            s.remove("employee");
            if(s.getBoolean("pause"))continue;
            int orderIndex=s.getInt("order");
            if(orderIndex<0||orderIndex>=def.orders().size()){s.putString("status","请重选工序");continue;}
            var order=def.orders().get(orderIndex);
            if(order.site()!=i||(bits&1<<order.tech())==0){s.putString("status","未启用此专精");continue;}
            BlockPos a=anchor(s);
            Check check=check(c,l,a,order,busy);
            if(check.problem!=null){
                s.putString("status",check.problem);
                if(check.problem.equals("上下木桶不完整")||check.problem.equals("领地边界已变")){
                    s.putBoolean("delivered",false);s.putInt("progress",0);
                }
                continue;
            }
            s.putString("employee",check.employee);
            int progress=s.getInt("progress")+1;boolean finish=progress>=order.seconds();
            var boxes=check.boxes();
            String blocked=transact(nation,order,bits,imperial,boxes.from,boxes.to,finish);
            if(!blocked.isEmpty()){
                s.putInt("progress",0);s.putString("status",blocked);
            }else if(finish){
                s.putInt("progress",0);s.putBoolean("delivered",true);s.putString("status","已交付 · "+order.title());
                inc(t,"proof"+order.tech());inc(t,"made"+i);
            }else{
                s.putInt("progress",progress);s.putString("status","生产中");
            }
            if(blocked.isEmpty()||s.getBoolean("delivered"))busy.add(check.worker);
            if(s.getBoolean("delivered")&&i>highest){center=a;highest=i;}
        }
        boolean active=remaining>0&&highest==1;
        // One pulse only. Paid time continues to elapse even after a fault, so downtime cannot reset a burst.
        if(remaining>0)t.putInt("remaining",remaining-1);
        if(t.getInt("cool")>0)t.putInt("cool",t.getInt("cool")-1);
        t.putInt("source",highest+1);
        if(center!=null){
            var p0=center;
            var players=l.players().stream().filter(p->p.isAlive()&&!p.isSpectator()&&Town.allowed(c,p)
                    &&p0.closerToCenterThan(p.position(),96)&&local(c,l,p.blockPosition())).toList();
            List<LivingEntity> citizens=new ArrayList<>();
            for(var person:c.getCitizenManager().getCitizens()){
                var e=person.getEntity().orElse(null);
                if(e!=null&&e.isAlive()&&e.level()==l&&p0.closerToCenterThan(e.position(),96)&&local(c,l,e.blockPosition()))
                    citizens.add(e);
            }
            nation.pulse(new Frame(l,p0,players,citizens,bits,active,active?t.getInt("activitySeconds")-remaining:0,imperial));
        }
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){
        var server=event.getServer(); if(server.getTickCount()%20!=0)return;
        var db=get(server);
        if(db.all.isEmpty())return;
        for(var c:IColonyManager.getInstance().getAllColonies()){
            if(!(c.getWorld() instanceof ServerLevel l)||l.getServer()!=server||!db.all.contains(Town.key(c)))continue;
            var t=record(db,c);
            if(t.getInt("auto")>0&&server.getTickCount()%60==0){
                WonderBuild.run(c,l,t);
                db.setDirty();
            }
            if(!t.contains("s0")&&!t.contains("s1")&&t.getInt("cool")==0){
                if(t.getInt("source")!=0){t.putInt("source",0);db.setDirty();}
                continue;
            }
            try{tickLand(c,l,t);}catch(RuntimeException ex){
                if(!t.getBoolean("error"))LOG.error("MCC workshop paused in {}",Town.key(c),ex);
                t.putBoolean("error",true);
                for(int i=0;i<2;i++)if(t.contains("s"+i)){
                    var s=t.getCompound("s"+i);s.putBoolean("pause",true);s.putString("status","工序异常，已暂停");
                }
            }
            db.setDirty();
        }
    }
}
