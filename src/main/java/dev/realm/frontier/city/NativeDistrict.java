package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.jobs.JobBuilder;
import com.steven.realmcore.RealmSavedData;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** One persisted grid per overworld colony. Only NativeBuild can submit construction. */
public final class NativeDistrict extends SavedData {
    private static final String FILE="realmfrontier_native_districts";
    private final Map<Integer,Grid> grids=new HashMap<>();
    private static final String[] GROUPS={"农林牧渔","食品","工艺","工业","运输","港口","学宫","民居","市政","军务","街道"};
    private static final String LIMITS="标注「原生」的小屋需随身带建造工具和对应核心，工人按原生图纸施工。其余走装饰工单，不增加就业或床位。D03 可另派手摇磨，联合厂和泊位仅含土建。";
    private static String label(String id){
        return NativePathPlanner.path(id)?"木板步道":Borough.names.get(id);
    }
    private static final class Lot {
        final int key,w,d;
        final String id;
        final NativeHutPlanner.Spec hut;
        BlockPos anchor;
        int stage,order=-1;
        String path="",note="待派工";
        boolean paused,fitting,fitted;
        long sent;
        byte[] heights=new byte[0];
        Lot(int key,String id){
            this(key,id,true);
        }
        Lot(int key,String id,boolean useHut){
            this.key=key;this.id=id;this.hut=useHut?NativeHutPlanner.HUTS.get(id):null;
            w=hut==null?Borough.span(id,true):NativeHutPlanner.span(id,true);
            d=hut==null?Borough.span(id,false):NativeHutPlanner.span(id,false);
        }
        String title(){return (hut!=null?"原生 · ":"")+label(id);}
        boolean pending(){return !path.isEmpty();}
        // NativeLayout has a single complete civil shell for UNION, independent of machine tiers.
        int goal(){return id.equals("UNION")?1:Borough.cap(id);}
        int required(){return Math.max(stage+1,Math.min(5,Borough.unlock(id)));}
    }
    private static final class Grid {
        final UUID owner;
        final BlockPos origin;
        final Map<Integer,Lot> sites=new LinkedHashMap<>(),cells=new HashMap<>();
        boolean auto;
        int cursor;
        Grid(UUID owner,BlockPos origin){this.owner=owner;this.origin=origin.immutable();}
        BlockPos center(int key){return origin.offset(x(key)/5*17,0,z(key)/5*17);}
        Lot active(){return sites.values().stream().filter(Lot::pending).findFirst().orElse(null);}
        boolean insert(Lot a){
            int u=x(a.key)/5,v=z(a.key)/5;
            if(a.key<0||a.key>=SIZE||a.w<1||a.d<1||u+a.w>15||v+a.d>15)return false;
            for(int i=0;i<a.w;i++)for(int j=0;j<a.d;j++)if(cells.containsKey(cell(u+i,v+j)))return false;
            for(int i=0;i<a.w;i++)for(int j=0;j<a.d;j++)cells.put(cell(u+i,v+j),a);
            sites.put(a.key,a);return true;
        }
    }
    private static NativeDistrict data(ServerPlayer p){
        var w=p.server.overworld();
        return w.getDataStorage().computeIfAbsent(new Factory<>(()->{
            if(!Files.notExists(p.server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE+".dat")))
                throw new IllegalStateException("Cannot read native parcel ledger");
            return new NativeDistrict();
        },NativeDistrict::load),FILE);
    }
    @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider provider){
        var list=new ListTag();
        grids.forEach((id,g)->{
            var v=new CompoundTag();
            v.putInt("Colony",id);v.putUUID("Owner",g.owner);v.putLong("Origin",g.origin.asLong());v.putBoolean("Auto",g.auto);
            var rows=new ListTag();
            for(var a:g.sites.values()){
                var e=new CompoundTag();
                if(a.heights.length>0)e.putByteArray("Heights",a.heights);
                if(a.hut!=null)e.putBoolean("Function",true);
                if(a.anchor!=null)e.putLong("Hut",a.anchor.asLong());
                e.putString("Id",a.id);e.putInt("Key",a.key);e.putInt("Stage",a.stage);
                e.putInt("Order",a.order);e.putString("Path",a.path);e.putLong("Sent",a.sent);
                e.putBoolean("Paused",a.paused);e.putString("Note",a.note);
                if(a.fitting)e.putBoolean("MillOrder",true);
                if(a.fitted)e.putBoolean("MillVerified",true);
                rows.add(e);
            }
            v.put("Sites",rows);list.add(v);
        });
        root.put("Grids",list);return root;
    }
    private static NativeDistrict load(CompoundTag root,HolderLookup.Provider provider){
        NativeDistrict db=new NativeDistrict();
        for(Tag entry:root.getList("Grids",Tag.TAG_COMPOUND)){
            var v=(CompoundTag)entry;
            var g=new Grid(v.getUUID("Owner"),BlockPos.of(v.getLong("Origin")));
            g.auto=v.getBoolean("Auto");
            if(db.grids.put(v.getInt("Colony"),g)!=null)throw new IllegalStateException("Duplicate colony district");
            for(Tag row:v.getList("Sites",Tag.TAG_COMPOUND)){
                var e=(CompoundTag)row;
                var a=new Lot(e.getInt("Key"),e.getString("Id"),e.getBoolean("Function"));
                if(e.contains("Hut")){
                    a.anchor=BlockPos.of(e.getLong("Hut"));
                    if(a.hut==null||!a.anchor.equals(a.hut.anchor(g.center(a.key),a.w,a.d)))
                        throw new IllegalStateException("Mismatched native core");
                }
                a.stage=e.getInt("Stage");a.order=e.getInt("Order");a.path=e.getString("Path");a.sent=e.getLong("Sent");
                if(a.hut!=null&&((a.stage>0||a.pending())&&a.anchor==null||a.pending()&&!a.path.equals(a.hut.path(a.stage+1))))
                    throw new IllegalStateException("Invalid native building receipt");
                a.heights=e.getByteArray("Heights");
                if(NativePathPlanner.path(a.id)&&!NativePathPlanner.valid(a.heights,a.stage+(a.pending()?1:0)))
                    throw new IllegalStateException("Bad path survey");
                a.paused=e.getBoolean("Paused");a.note=e.getString("Note");
                a.fitting=e.getBoolean("MillOrder");a.fitted=e.getBoolean("MillVerified");
                if((a.fitting||a.fitted)&&(!"D03".equals(a.id)||a.stage<1)
                    ||a.fitting&&(!a.pending()||!a.path.contains("-d03_mill-")))
                    throw new IllegalStateException("Invalid native mill receipt");
                if(!supported(a.id)||a.stage<0||a.stage>a.goal()||a.pending()&&g.active()!=null||!g.insert(a))
                    throw new IllegalStateException("Bad native parcel "+a.id);
            }
        }
        return db;
    }
    private static boolean supported(String id){
        return NativePathPlanner.valid(id)||Borough.names.containsKey(id)&&(id.matches("[A-K][0-9]{2}")||
            Set.of("WAY","HOUSE","FOOD","SHOP","UNION","PORT","BANK").contains(id));
    }
    private static IColony owner(ServerPlayer p){
        var c=NativeStaff.authorized(p,p.blockPosition());
        if(c==null||c.getServerBuildingManager().getTownHall()==null)return null;
        var rights=c.getPermissions();
        return rights.hasPermission(p,Action.PLACE_BLOCKS)
            &&rights.hasPermission(p,Action.BREAK_BLOCKS)?c:null;
    }
    private static int hall(IColony c){return c.getServerBuildingManager().getTownHall().getBuildingLevel();}
    private static Grid current(ServerPlayer p,IColony c){
        if(c==null)return null;
        Grid g=data(p).grids.get(c.getID());
        return g!=null&&g.owner.equals(p.getUUID())?g:null;
    }
    private static boolean owns(ServerPlayer p,IColony c,BlockPos pos){
        var w=p.serverLevel();
        return w.hasChunkAt(pos)&&w.getWorldBorder().isWithinBounds(pos)&&!w.isOutsideBuildHeight(pos)
            &&w.mayInteract(p,pos)&&IColonyManager.getInstance().getColonyByPosFromWorld(w,pos)==c;
    }
    static String mark(ServerPlayer p,BlockPos origin){
        IColony c=owner(p);
        if(c==null||!p.blockPosition().equals(origin)||!owns(p,c,origin))return "请领主站在自己领地内选定原点";
        if(!p.serverLevel().getBlockState(origin).isAir()||!p.serverLevel().getBlockState(origin.below()).isFaceSturdy(
            p.serverLevel(),origin.below(),net.minecraft.core.Direction.UP))return "请站在坚实平地，脚下第一格应为空气";
        var db=data(p);Grid prior=db.grids.get(c.getID());
        if(prior!=null&&(!prior.owner.equals(p.getUUID())||!prior.sites.isEmpty()))return "已有分区或其他领主记录，不能覆盖原点";
        db.grids.put(c.getID(),new Grid(p.getUUID(),origin));db.setDirty();return null;
    }
    private static boolean inside(ServerPlayer p,IColony c,Grid g,Lot a){
        if(NativePathPlanner.path(a.id)){
            int radius=NativePathPlanner.radius(Math.max(1,a.stage+(a.pending()?1:0)));
            var center=g.center(a.key);
            for(int dx=-radius;dx<=radius;dx++)if(!owns(p,c,center.offset(dx,0,0)))return false;
            return true;
        }
        BlockPos b=g.center(a.key).offset(-8,0,-8);
        int x1=b.getX()+a.w*17-1,z1=b.getZ()+a.d*17-1;
        // Colony claims are chunk-based. Check every intersecting chunk, including the edges.
        if(!owns(p,c,b)||!owns(p,c,new BlockPos(x1,b.getY(),z1)))return false;
        for(int x=b.getX();x<=x1;x=(x>>4)*16+16)for(int z=b.getZ();z<=z1;z=(z>>4)*16+16)
            if(!owns(p,c,new BlockPos(x,b.getY(),z)))return false;
        return true;
    }
    static void checkSurvey(ServerPlayer p,IColony c,NativeFieldsData.Rect r){
        Grid g=current(p,c);
        if(g==null)return;
        // Plot centres are 17 blocks apart. Floor division includes the west/north
        // half at negative coordinates, including reserved wings of an upgrade.
        int x0=g.origin.getX()-8,z0=g.origin.getZ()-8;
        for(int u=Math.floorDiv(r.x()-x0,17);u<=Math.floorDiv(r.east()-x0,17);u++)
            for(int v=Math.floorDiv(r.z()-z0,17);v<=Math.floorDiv(r.south()-z0,17);v++){
                Lot a=g.cells.get(cell(u,v));
                if(a!=null)throw new IllegalArgumentException("与原生划区重叠 · "+a.title()+"（含扩建用地）");
            }
    }
    // Check at reservation and just before a new dispatch. Existing receipts must still be
    // verifiable if an unrelated native work area changes while a builder is on site.
    private static String fieldConflict(ServerPlayer p,IColony c,Grid g,Lot a){
        var id=new NativeFieldsData.Owner(p.getUUID(),c.getID(),c.getServerBuildingManager().getTownHall().getPosition());
        var book=NativeFieldsData.get(p.server).books.get(id);
        BlockPos b=g.center(a.key).offset(-8,0,-8);
        int x=b.getX(),z=b.getZ(),east=x+17*a.w-1,south=z+17*a.d-1;
        if(book!=null)for(var plot:book.plots)for(var r:plot.parts)
            if(r.x()<=east&&r.east()>=x&&r.z()<=south&&r.south()>=z)
                return "此处与已有农林牧选区重叠，请先整理圈地。";
        return NativeFieldsBinding.workAreaConflict(c,x,z,east,south);
    }
    static String reservePath(ServerPlayer p,int key,Item plank){
        if(!NativePathPlanner.materials().contains(plank))return "请选一种原版木板";
        return reserve(p,NativePathPlanner.id(plank),key);
    }
    private static Lot ownedLot(ServerPlayer p,int key){
        Grid g=current(p,owner(p));
        return g==null?null:g.sites.get(key);
    }
    static int stage(ServerPlayer p,int key){
        var a=ownedLot(p,key);return a==null?-1:a.stage;
    }
    static int orderId(ServerPlayer p,int key){
        var a=ownedLot(p,key);return a!=null&&a.pending()?a.order:-1;
    }
    static Map<BlockPos,BlockState> pathPlan(ServerPlayer p,int key){
        Grid g=current(p,owner(p));Lot a=g==null?null:g.sites.get(key);
        if(a==null||!NativePathPlanner.path(a.id))return Map.of();
        var center=g.center(key);
        int phase=Math.max(1,a.stage+(a.pending()?1:0));
        byte[] heights=a.heights.length==0?NativePathPlanner.survey(p.serverLevel(),center,phase,a.heights):a.heights;
        return NativePathPlanner.plan(a.id,center,phase,heights);
    }
    static String reserve(ServerPlayer p,String id,int key){
        IColony c=owner(p);Grid g=current(p,c);
        if(g==null||key<0||key>=SIZE||!supported(id))return "请检查领主权限、原点和用途";
        Lot a=new Lot(key,id);
        if(!inside(p,c,g,a))return "整块用地须已加载且在本殖民地内";
        String conflict=fieldConflict(p,c,g,a);
        if(conflict!=null)return conflict;
        if(!g.insert(a))return "用地重叠或超出地图";
        data(p).setDirty();return null;
    }
    private static Map<BlockPos,BlockState> shape(ServerPlayer p,IColony c,Grid g,Lot a,int stage){
        BlockPos center=g.center(a.key);
        var plan=NativePathPlanner.path(a.id)?NativePathPlanner.plan(a.id,center,stage,a.heights):NativeLayout.plan(p,c,a.id,center,stage);
        if(plan.isEmpty())throw new IllegalArgumentException("图纸为空");
        if("D03".equals(a.id)&&!Collections.disjoint(plan.keySet(),NativeMill.plan(center).keySet()))
            throw new IllegalArgumentException("厂房图纸与手摇磨位置重叠，已停止施工");
        for(var pos:plan.keySet()){
            int x=pos.getX()-center.getX()+8,z=pos.getZ()-center.getZ()+8;
            if(x<0||x>=17*a.w||z<0||z>=17*a.d||p.serverLevel().isOutsideBuildHeight(pos))
                throw new IllegalArgumentException("超出用地或限高 "+pos.toShortString());
        }
        return plan;
    }
    private static String issueHut(ServerPlayer p,IColony c,Grid g,Lot a){
        var at=a.hut.anchor(g.center(a.key),a.w,a.d);
        var db=data(p);
        if(p.gameMode.getGameModeForPlayer()!=net.minecraft.world.level.GameType.SURVIVAL)return "原生小屋需生存领主派工";
        if(a.anchor==null){
            var need=NativeHutPlanner.missing(p,a.hut);
            if(need!=null)return need;
            NativeHutPlanner.checkSite(p,c,a.hut,at,1);
            String reason=NativeFounding.placeHut(p,at,a.hut.block(),NativeHutPlanner.PACK,a.hut.path(1));
            if(reason!=null)return reason;
            a.anchor=at;a.sent=Math.max(1,p.serverLevel().getGameTime());db.setDirty();
        }
        var hut=NativeHutPlanner.building(p,c,a.hut,at);
        if(hut==null)return "等待原生核心登记或核对建筑归属 · "+at.toShortString();
        if(hut.getBuildingLevel()!=a.stage)return "工棚等级与上次验收不符，需核对市政厅 · "+at.toShortString();
        var order=NativeHutPlanner.pending(c,a.hut,at,a.stage+1);
        if(order==null){
            NativeHutPlanner.checkSite(p,c,a.hut,at,a.stage+1);
            hut.requestUpgrade(p,BlockPos.ZERO);
            order=NativeHutPlanner.pending(c,a.hut,at,a.stage+1);
        }
        if(order==null)return "核心在位，未收到营造工单。检查研究、用地、建筑工等级及原生提示 · "+at.toShortString();
        a.path=order.getStructurePath();a.order=order.getID();a.sent=p.serverLevel().getGameTime();
        a.paused=false;a.note="原生小屋 #"+a.order+" · 核心 "+at.toShortString();db.setDirty();
        return null;
    }
    static String issue(ServerPlayer p,int key){
        IColony c=owner(p);Grid g=current(p,c);
        Lot a=g==null?null:g.sites.get(key);
        if(a==null)return "用途或领地权限已变";
        if(g.active()!=null)return "本区已有在途工单，先核验再派下一单";
        if(a.stage>=a.goal())return "已建到最高期";
        if(Math.max(1,hall(c))<a.required())return "等待市政厅 "+a.required()+" 级";
        if(!inside(p,c,g,a))return "请加载整块用地并核对领地范围";
        String conflict=fieldConflict(p,c,g,a);
        if(conflict!=null)return conflict;
        byte[] old=a.heights;
        try{
            if(a.hut!=null)return issueHut(p,c,g,a);
            if(NativePathPlanner.path(a.id)){
                var center=g.center(key);
                for(int dx=-NativePathPlanner.radius(a.stage+1);dx<=NativePathPlanner.radius(a.stage+1);dx++)
                    if(!owns(p,c,center.offset(dx,0,0)))return "整段木道需在已加载的领地内";
                if(a.stage>0)for(var block:NativePathPlanner.plan(a.id,center,a.stage,a.heights).entrySet())
                    if(!NativeBuildPlot.matches(p.serverLevel().getBlockState(block.getKey()),block.getValue()))
                        return "木道已变动，先修复原有路面 · "+block.getKey().toShortString();
                a.heights=NativePathPlanner.survey(p.serverLevel(),center,a.stage+1,old);
            }
            var next=shape(p,c,g,a,a.stage+1);
            var result=a.stage==0?NativeBuild.submit(p,c,a.id,next):NativeBuild.submit(p,c,a.id,next,shape(p,c,g,a,a.stage));
            if(!result.ok())return result.message();
            a.path=result.path();a.order=result.orderId();a.sent=p.serverLevel().getGameTime();
            a.note=result.message();a.paused=false;data(p).setDirty();return null;
        }catch(IllegalArgumentException|IllegalStateException ex){return "无法派单 · "+ex.getMessage();}
        finally{if(!a.pending())a.heights=old;}
    }
    /** Recheck the actual hall before making a separate, fixed equipment order. */
    static BlockPos millCenter(ServerPlayer p,IColony c,int key){
        if(c==null||owner(p)!=c)throw new IllegalArgumentException("请由领主在自己的殖民地内派工");
        Grid g=current(p,c);Lot a=g==null?null:g.sites.get(key);
        if(a==null||!"D03".equals(a.id)||a.stage<1)throw new IllegalArgumentException("请先完成并核验 D03 山岩磨选厂");
        if(g.active()!=null)throw new IllegalArgumentException("本区已有在途工单，请等核验完成");
        if(!inside(p,c,g,a))throw new IllegalArgumentException("请加载整座厂房并核对领地范围");
        String conflict=fieldConflict(p,c,g,a);
        if(conflict!=null)throw new IllegalArgumentException(conflict);
        if(!c.isActive()||c.getCitizenManager().getCitizens().stream().noneMatch(person->
                !person.isPaused()&&person.getJob() instanceof JobBuilder job
                &&job.getWorkBuilding()!=null&&job.getWorkBuilding().getColony()==c
                &&job.getWorkBuilding().isBuilt()&&!job.getWorkBuilding().isDeconstructed()
                &&job.getWorkBuilding().getBuildingLevel()>0&&job.getWorkModule()!=null
                &&job.getWorkModule().hasAssignedCitizen(person)))
            throw new IllegalArgumentException("请在已建成的一级以上建筑工小屋指派建筑工，并恢复工作");
        var w=p.serverLevel();
        for(var cell:shape(p,c,g,a,a.stage).entrySet())
            if(!NativeBuildPlot.matches(w.getBlockState(cell.getKey()),cell.getValue()))
                throw new IllegalArgumentException("请先修复厂房 · "+cell.getKey().toShortString());
        return g.center(key);
    }
    static String installMill(ServerPlayer p,int key){
        IColony c=owner(p);Grid g=current(p,c);Lot a=g==null?null:g.sites.get(key);
        if(a==null||!"D03".equals(a.id)||a.stage<1)return "请先完成并核验 D03 山岩磨选厂";
        if(g.active()!=null)return "已有在途工单，请先核验";
        try{
            var result=NativeBuild.installMill(p,c,key);
            if(!result.ok())return result.message();
            a.fitting=true;a.fitted=false;
            a.path=result.path();a.order=result.orderId();a.sent=p.serverLevel().getGameTime();
            a.note="安装手摇磨 · "+result.message();data(p).setDirty();return null;
        }catch(IllegalArgumentException|IllegalStateException ex){return "安装受阻 · "+ex.getMessage();}
    }
    static boolean operationalMill(ServerLevel w,IColony c,BlockPos center){
        if(w==null||c==null||center==null||!w.getServer().isSameThread()||w!=w.getServer().overworld()
            ||c.getWorld()!=w||!w.hasChunkAt(center)||IColonyManager.getInstance().getColonyByPosFromWorld(w,center)!=c)return false;
        NativeDistrict db=w.getDataStorage().get(new Factory<>(NativeDistrict::new,NativeDistrict::load),FILE);
        Grid g=db==null?null:db.grids.get(c.getID());
        if(g==null||!g.owner.equals(c.getPermissions().getOwner()))return false;
        int key=cell(Math.floorDiv(center.getX()-g.origin.getX(),17),Math.floorDiv(center.getZ()-g.origin.getZ(),17));
        Lot a=g.sites.get(key);
        if(a==null||!g.center(key).equals(center)||!"D03".equals(a.id)||!a.fitted||a.fitting||a.pending()||a.stage<1)return false;
        for(var at:NativeMill.plan(center).keySet())if(!w.hasChunkAt(at)||IColonyManager.getInstance().getColonyByPosFromWorld(w,at)!=c)return false;
        return NativeMill.problem(w,center)==null;
    }
    static boolean millInstalled(ServerPlayer p,int key){
        IColony c=owner(p);Grid g=current(p,c);Lot a=g==null?null:g.sites.get(key);
        return a!=null&&a.fitted&&inside(p,c,g,a)&&NativeMill.problem(p.serverLevel(),g.center(key))==null;
    }
    static String verify(ServerPlayer p,int key){
        IColony c=owner(p);Grid g=current(p,c);Lot a=g==null?null:g.sites.get(key);
        if(a==null)return "用途或权限已变";
        if(a.pending()){
            a.note=inspect(p,c,g,a,true);
            data(p).setDirty();
        }
        return a.note;
    }
    private static String requests(IColony c,Lot a){
        if(!a.pending())return "";
        var job=c.getWorkManager().getWorkOrder(a.order);
        if(job==null||!a.path.equals(job.getStructurePath()))return "等待现场核验";
        if(!job.isClaimed()||job.getClaimedBy()==null)return "等待建筑工领单";
        return "建筑工小屋 "+job.getClaimedBy().toShortString()+" · 含其他工单\n"+NativeFreight.requests(c,job.getClaimedBy());
    }
    private static String inspectHut(ServerPlayer p,IColony c,Grid g,Lot a){
        var work=NativeHutPlanner.pending(c,a.hut,a.anchor,a.stage+1);
        if(work!=null&&work.getID()==a.order&&a.path.equals(work.getStructurePath()))return requests(c,a);
        if(!inside(p,c,g,a))return "等待加载整座原生小屋";
        if(NativeHutPlanner.complete(p,c,a.hut,a.anchor,a.stage+1)){
            a.stage++;a.note="原生小屋 #"+a.order+" 已竣工 · 实际等级 "+a.stage;
        }else{
            if(p.serverLevel().getGameTime()-a.sent<100)return "等待小屋与工单同步";
            a.note="未通过原生等级和核心核验，请检查撤单或工地 · "+a.anchor.toShortString();
            a.paused=true;
        }
        a.path="";a.order=-1;data(p).setDirty();return a.note;
    }
    /** A vanished job isn't completion. Inspect loaded blocks before advancing or allowing a retry. */
    private static String inspect(ServerPlayer p,IColony c,Grid g,Lot a,boolean verbose){
        if(!a.pending())return a.note;
        if(a.hut!=null)return inspectHut(p,c,g,a);
        if(NativeBuild.pending(c,a.order,a.path))
            return verbose?NativeBuild.status(p.serverLevel(),c,a.order,a.path,Map.of()):"在途 #"+a.order;
        if(c.getWorkManager().getWorkOrder(a.order)!=null)return "工单编号已被占用，请核对市政厅";
        if(!inside(p,c,g,a))return "等待加载用地或恢复领地权限";
        try{
            var plan=a.fitting?NativeMill.plan(g.center(a.key)):shape(p,c,g,a,a.stage+1);
            var w=p.serverLevel();
            boolean finished=NativeBuild.finished(w,c,a.order,a.path,plan);
            String fault=finished&&a.fitting?NativeMill.problem(w,g.center(a.key)):null;
            if(finished&&fault==null){
                if(a.fitting){
                    a.fitted=true;a.note="手摇磨工单 #"+a.order+" 已通过设备核验";
                }else{
                    a.stage++;a.note="原生工单 #"+a.order+" 已通过现场核验";
                }
            }else{
                if(w.getGameTime()-a.sent<100)return "等待原生工单同步";
                a.note=(a.fitting?"安装手摇磨 · ":"")+(fault==null?NativeBuild.status(w,c,a.order,a.path,plan):fault);
                a.paused=true;
                if(NativePathPlanner.path(a.id)){
                    int r=NativePathPlanner.radius(a.stage),mid=a.heights.length/2;
                    a.heights=r<0?new byte[0]:Arrays.copyOfRange(a.heights,mid-r,mid+r+1);
                }
            }
            a.fitting=false;a.path="";a.order=-1;data(p).setDirty();return a.note;
        }catch(IllegalArgumentException|IllegalStateException ex){return "核验受阻 · "+ex.getMessage();}
    }
    public static void register(){NeoForge.EVENT_BUS.addListener(NativeDistrict::tick);}
    private static void tick(PlayerTickEvent.Post e){
        if(!(e.getEntity() instanceof ServerPlayer p)||p.tickCount%100!=0||p.isFakePlayer()||p.serverLevel()!=p.server.overworld())return;
        var db=data(p);if(db.grids.isEmpty())return;
        IColony c=owner(p);Grid g=current(p,c);if(g==null)return;
        Lot live=g.active();
        if(live!=null){inspect(p,c,g,live,false);return;}
        if(!g.auto||g.sites.isEmpty())return;
        // At most one submission per check. Do not force chunks from a remote district.
        List<Lot> queue=List.copyOf(g.sites.values());
        int level=Math.max(1,hall(c));
        for(int n=0;n<Math.min(16,queue.size());n++){
            Lot a=queue.get(Math.floorMod(g.cursor++,queue.size()));
            if(a.paused||a.stage>=a.goal()||level<a.required()||!inside(p,c,g,a))continue;
            String problem=issue(p,a.key);
            if(problem!=null){a.note=problem;a.paused=true;db.setDirty();}
            return;
        }
    }
    private static void say(ServerPlayer p,String msg){p.sendSystemMessage(Component.literal("原生内政 · "+msg));}
    private static void back(Panel ui){ui.add(Items.ARROW,"返回原生内政","查看市政厅和分区。",NativeDistrict::open);}
    private static void guarded(Panel ui,net.minecraft.world.item.Item icon,String label,String note,Grid g,Consumer<ServerPlayer> action){
        ui.add(icon,label,note,p->{
            if(current(p,owner(p))!=g){say(p,"已离开殖民地，或权限、地图已变更");return;}
            action.accept(p);
        });
    }
    public static void open(ServerPlayer p){
        Panel.open(p,"原生内政 · MineColonies",(u,ui)->{
            IColony c=owner(u);Grid g=current(u,c);
            if(c==null){
                boolean kit=RealmSavedData.get(u.server).starterClaimed(u.getUUID());
                int logs=0,planks=0;
                for(var stack:u.getInventory().items){
                    if(stack.is(ItemTags.LOGS))logs+=stack.getCount();
                    if(stack.is(ItemTags.PLANKS))planks+=stack.getCount();
                }
                ui.add(Items.CHEST,"第一天 · 补给营地与市政厅",
                    "背包里有 "+logs+" 原木、"+planks+" 木板。\n"+(kit?"已登记领取补给。":"背包留两格，手持建城凭证对空右击。未收到凭证可用 /realm charter。")
                    +"\n采木备料。安置补给营地，取出建造工具和市政厅核心。选市政厅蓝图，空手右击核心创建殖民地。",q->Frontier.tab(q,5));
                ui.info(Items.BELL,"回到自己的殖民地","请在主世界领地内打开。需要领主身份、工棚管理、建造和拆除权限。登记王国和建成殖民地是两步。");
            }else{
                ui.info(Items.BELL,"殖民地 #"+c.getID()+" · 市政厅 "+hall(c)+" 级",
                    "登记居民 "+c.getCitizenManager().getCitizens().size()+" 人。市政厅 "+c.getServerBuildingManager().getTownHall().getPosition().toShortString()
                    +"\n"+(g==null?"先设定地图原点。":summary(g)));
                long huts=c.getServerBuildingManager().getBuildings().values().stream()
                    .filter(b->b instanceof BuildingBuilder&&b.isBuilt()&&!b.isDeconstructed()&&b.getBuildingLevel()>=1).count();
                long staff=c.getCitizenManager().getCitizens().stream().filter(b->b.getJob() instanceof JobBuilder&&!b.isPaused()).count();
                ui.info(Items.IRON_PICKAXE,"建筑工小屋 "+huts+" 座 · 在职 "+staff+" 人",
                    "列入市政厅队列的全部工单 "+c.getWorkManager().getWorkOrders().size()+" 张。\n"
                    +(huts==0?"先在建筑工小屋发起自身建造，升至一级。":staff==0?"到小屋指派成年居民，检查有无暂停工作。":
                    "在职人数只计未暂停的建筑工。请去小屋核对工单、工具与材料请求。"));
                NativeFreight.overview(u,ui,c);
                if(g!=null){
                    guarded(ui,Items.FILLED_MAP,"原生划区 · 30×30",summary(g),g,q->map(q,g,View.home()));
                    guarded(ui,Items.WRITABLE_BOOK,"原生工单与升级",summary(g),g,q->orders(q,g,0));
                }
                if(g==null||g.sites.isEmpty())ui.add(Items.COMPASS,"脚下设为原点","选殖民地内平地。脚下位置是中央 17×17 格的中心和建筑首层高度，不放置方块。",
                    q->confirmOrigin(q,u.blockPosition().immutable()));
            }
            if(u.serverLevel()==u.server.overworld())ui.add(Items.WHEAT,"圈地 · 树场／农场／牧场","为原生生产建筑管理实际作业区。",q->{
                if(q.serverLevel()==q.server.overworld())NativeFields.open(q);
            });
            ui.info(Items.IRON_AXE,"建筑工小屋与供料","先用 MineColonies 建造工具安置建筑工小屋，指派工人，在小屋发起自身建造。按建筑工人的请求提供材料和工具。建仓库和快递员小屋后可走原生配送。");
            ui.info(Items.BRICKS,"从地块到真实工单","在地图点选西北角，确认后保留地块。原生工人按工单逐步施工。开启自动派工后，市政厅升级会开放后续期次。\n"+LIMITS);
            ui.add(Items.CHEST,"首城绑定与权限","原生市政厅、凭证和成员管理。",q->Frontier.tab(q,5));
            ui.add(Items.BARREL,"快速兼容 · 自由镇主线","切换到独立自由镇，地图、库存和施工队分开。",Domestic::open);
        });
    }
    private static String summary(Grid g){
        var a=g.active();
        return "原点 "+g.origin.toShortString()+"\n"+g.sites.size()+" 处 · 占 "+g.cells.size()+" 格 · 自动派工"+(g.auto?"开":"关")
            +"\n"+(a==null?"本区无在途工单":a.title()+" · 原生工单 #"+a.order);
    }
    private static void confirmOrigin(ServerPlayer p,BlockPos origin){
        Panel.open(p,"原生划区 · 核对原点",(u,ui)->{
            ui.add(Items.COMPASS,"确认地图原点",origin.toShortString()+"\n有规划后不能移动。请选平坦、开阔的地块，原点不用放在市政厅上。",q->{
                String why=mark(q,origin);
                if(why!=null){say(q,why);return;}
                map(q,current(q,owner(q)),View.home());
            });
            back(ui);
        });
    }
    private record View(int left,int top,String brush,int start){
        static View home(){return new View(-2,-2,"",-1);}
        View move(int dx,int dz){return new View(Math.clamp(left+dx,-15,10),Math.clamp(top+dz,-15,10),brush,start);}
        View tool(String id){return new View(left,top,id,-1);}
        View first(int key){return new View(left,top,brush,key);}
        View focus(int key){return new View(Math.clamp(x(key)/5-2,-15,10),Math.clamp(z(key)/5-2,-15,10),"",-1);}
    }
    private static String pos(int key){return "("+(x(key)/5)+", "+(z(key)/5)+")";}
    private static String state(Lot a){
        return a.stage+"/"+a.goal()+" 期 · "+(a.pending()?(a.fitting?"手摇磨 #":"工单 #")+a.order:a.paused?"已暂停":a.stage>=a.goal()?"完工":"待派")
            +"\n"+a.note;
    }
    private static void map(ServerPlayer p,Grid g,View v){
        Panel.open(p,"原生划区 · "+(v.brush.isEmpty()?"查看":label(v.brush))+" · "+pos(cell(v.left,v.top)),(u,ui)->{
            if(g==null||current(u,owner(u))!=g){back(ui);return;}
            ui.grid(5,25);
            for(int j=0;j<5;j++)for(int i=0;i<5;i++){
                int key=cell(v.left+i,v.top+j);
                Lot a=g.cells.get(key);
                var icon=key==v.start?Items.GOLD_BLOCK:a==null?(key==CENTRE?Items.COMPASS:Items.LIME_STAINED_GLASS_PANE)
                    :a.pending()?Items.CLOCK:a.paused?Items.RED_DYE:a.id.equals("WAY")?Items.STONE_BRICKS:
                    a.id.startsWith("H")?Items.OAK_DOOR:a.stage>0?Items.BRICKS:Items.PAPER;
                guarded(ui,icon,pos(key)+" · "+(a==null?"未规划":a.title()),"中心 "+g.center(key).toShortString()+"\n"
                    +(a!=null?state(a):"提交时检查地界、加载和障碍。"),g,q->{
                    if(a!=null&&v.brush.isEmpty()){detail(q,g,a);return;}
                    if(v.brush.isEmpty()){catalog(q,g,v,key);return;}
                    if(v.brush.equals("WAY")&&v.start<0){map(q,g,v.first(key));return;}
                    if(v.start>=0&&x(v.start)!=x(key)&&z(v.start)!=z(key)){say(q,"道路请选择同一行或列");return;}
                    confirm(q,g,v,key);
                });
            }
            if(!v.brush.isEmpty())ui.add(Items.ARROW,"结束绘制","返回地块检查模式。",q->map(q,g,v.tool("")));
            ui.add(Items.STONE_BRICKS,"直线画路","点起点、终点。选同一格可铺一格。"+(v.start<0?"":"\n起点 "+pos(v.start)),q->map(q,g,v.tool("WAY")));
            ui.add(Items.OAK_PLANKS,"木道 · 5 块木板","东西向直铺五格，后续扩为十一格、十七格。脚面上方留两格净空。",q->boardwalk(q,g,v));
            ui.add(Items.OAK_DOOR,"原生住宅","随身携带建造工具和住宅核心。由原生建筑工按 Medieval Oak 住宅图纸营造。", q->map(q,g,v.tool("HOUSE")));
            ui.add(Items.BOOK,"设施图鉴","选设施，再点西北角。\n"+LIMITS,q->catalog(q,g,v,-1));
            ui.add(Items.WRITABLE_BOOK,"原生工单与升级",summary(g),q->orders(q,g,0));
            ui.add(Items.COMPASS,"回到原点","北在上方，每格 17×17。",q->map(q,g,new View(-2,-2,v.brush,v.start)));
            String[] labels={"北","南","西","东"};int[] dx={0,0,-5,5},dz={-5,5,0,0};
            for(int i=0;i<4;i++){
                View next=v.move(dx[i],dz[i]);
                ui.add(Items.ARROW,"向"+labels[i]+"平移","保留工具和起点，移动一页。",q->map(q,g,next));
            }
            back(ui);
        });
    }
    private static void boardwalk(ServerPlayer p,Grid g,View v){
        Panel.open(p,"木道 · 选一种木板",(u,ui)->{
            if(current(u,owner(u))!=g){back(ui);return;}
            for(var item:NativePathPlanner.materials()){
                int stock=u.getInventory().countItem(item);
                guarded(ui,item,item.getDescription().getString()+" × 5","随身 "+stock+" 块。放进建筑工小屋或接入原生仓库。点选东西向木道中心，施工不砍树。",g,
                    q->map(q,g,v.tool(NativePathPlanner.id(item))));
            }
            ui.add(Items.ARROW,"返回地图","不更改工具。",q->map(q,g,v));
        });
    }
    private static void catalog(ServerPlayer p,Grid g,View v,int key){
        Panel.open(p,"原生图鉴 · 选择类别",(u,ui)->{
            if(current(u,owner(u))!=g){back(ui);return;}
            for(int i=0;i<GROUPS.length;i++){
                String prefix=""+(char)('A'+i);
                ui.add(Items.BOOK,prefix+" · "+GROUPS[i],LIMITS,q->Panel.open(q,"图鉴 · "+prefix,(r,list)->{
                    for(String id:Borough.names.keySet())if(id.length()==3&&id.startsWith(prefix)&&Character.isDigit(id.charAt(1)))
                        pick(list,g,v,key,id);
                    list.add(Items.ARROW,"返回图鉴","切换类别。",s->catalog(s,g,v,key));
                }));
            }
            for(String id:List.of("HOUSE","FOOD","SHOP","BANK","PORT","UNION"))pick(ui,g,v,key,id);
            ui.add(Items.MAP,"返回地图","原视窗。",q->map(q,g,v));
        });
    }
    private static void pick(Panel ui,Grid g,View v,int key,String id){
        guarded(ui,Items.PAPER,(NativeHutPlanner.HUTS.containsKey(id)?"原生 · ":"")+id+" · "+Borough.names.get(id),NativeHutPlanner.span(id,true)+"×"+NativeHutPlanner.span(id,false)
            +" 格，向东南展开。\n"+LIMITS,g,q->{if(key<0)map(q,g,v.tool(id));else confirm(q,g,v.tool(id),key);});
    }
    private static void confirm(ServerPlayer p,Grid g,View v,int end){
        int first=v.start<0?end:v.start;
        int dx=Integer.compare(x(end),x(first)),dz=Integer.compare(z(end),z(first));
        int count=distance(first,end)/5+1;
        String id=v.brush;
        Panel.open(p,"确认原生委托 · "+label(id),(u,ui)->{
            if(current(u,owner(u))!=g){back(ui);return;}
            Lot a=new Lot(first,id);
            ui.info(Items.MAP,pos(first)+(count>1?" 至 "+pos(end):" · "+a.w+"×"+a.d+" 格"),
                "首格中心 "+g.center(first).toShortString()+"\n"+(a.required()>1?"起建需市政厅 "+a.required()+" 级。":"已建城即可委托。")
                +"工地外围一格须在殖民地内。原生建筑工小屋负责用料与施工。\n"+LIMITS);
            guarded(ui,Items.BRICKS,"确认委托","登记 "+count+" 处，遇到占地或越界即停，保留此前有效地块。首单尝试立即派工，开启后续自动派工与升级。",g,q->{
                String reason=null;int accepted=0;
                for(int i=0;i<count;i++){
                    int key=cell(x(first)/5+i*dx,z(first)/5+i*dz);
                    reason=reserve(q,id,key);
                    if(reason!=null)break;
                    accepted++;
                }
                if(accepted==0){say(q,reason);return;}
                boolean wasAuto=g.auto;
                g.auto=true;data(q).setDirty();
                Lot start=g.sites.get(first);
                if(g.active()==null&&Math.max(1,hall(owner(q)))>=start.required()){
                    String problem=issue(q,first);
                    if(problem!=null){start.note=problem;start.paused=true;data(q).setDirty();}
                }
                say(q,"已登记 "+accepted+" 处"+(reason==null?"":" · "+reason)+(wasAuto?"":" · 已开启自动派工"));
                detail(q,g,start);
            });
            ui.add(Items.ARROW,"取消并返回地图","不登记工单。",q->map(q,g,v));
        });
    }
    private static void orders(ServerPlayer p,Grid g,int page){
        Panel.open(p,"原生工单与升级",(u,ui)->{
            if(current(u,owner(u))!=g){back(ui);return;}
            List<Lot> rows=new ArrayList<>(g.sites.values());
            rows.sort(Comparator.comparingInt(a->a.pending()?0:a.paused?1:a.stage<a.goal()?2:3));
            int last=Math.max(0,(rows.size()-1)/16),n=Math.min(page,last);
            ui.info(Items.BOOK,"工单 "+(n+1)+"/"+(last+1),summary(g)+"\n领主在本殖民地内时，每 5 秒检查一次。每次只派一单，点地块可手动核验。");
            boolean next=!g.auto;
            guarded(ui,Items.LEVER,next?"开启自动派工":"暂停自动派工","控制后续派工和升级。已提交的工单由原生系统处理，取消请去市政厅。",g,q->{g.auto=next;data(q).setDirty();});
            ui.add(Items.MAP,"原生划区 · 30×30","回到原点。",q->map(q,g,View.home()));
            if(n>0)ui.add(Items.ARROW,"上一页","上一组工单。",q->orders(q,g,n-1));
            if(n<last)ui.add(Items.ARROW,"下一页","下一组工单。",q->orders(q,g,n+1));
            for(int i=n*16;i<Math.min(rows.size(),(n+1)*16);i++){
                var a=rows.get(i);
                guarded(ui,a.pending()?Items.CLOCK:a.paused?Items.RED_DYE:Items.PAPER,a.title()+" · "+pos(a.key),state(a),g,q->detail(q,g,a));
            }
            back(ui);
        });
    }
    private static void detail(ServerPlayer p,Grid g,Lot a){
        Panel.open(p,"原生地块 · "+a.title(),(u,ui)->{
            IColony c=owner(u);
            if(current(u,c)!=g||g.sites.get(a.key)!=a){back(ui);return;}
            ui.info(Items.BOOK,a.title()+" · "+pos(a.key),state(a)+"\n首格中心 "+g.center(a.key).toShortString()
                +"\n占地 "+a.w+"×"+a.d+" 格 · 市政厅 "+hall(c)+" 级"+(a.stage<a.goal()?"，下一期需 "+a.required()+" 级":""));
            if("D03".equals(a.id)&&a.stage>0){
                var center=g.center(a.key);
                boolean loaded=inside(u,c,g,a);
                boolean missing=loaded&&NativeMill.problem(u.serverLevel(),center)!=null;
                ui.info(Items.HOPPER,"手摇磨 · "+(a.fitting?"施工中":!loaded?"等待加载":missing?"尚未装齐":"设备在位"),
                    loaded?NativeMill.guide(u.serverLevel(),center):"请到厂房附近加载两格用地后刷新。");
                if(loaded&&!missing&&a.fitted&&!a.pending())NativeFreight.controls(u,ui,c,center);
                if(!a.pending()&&missing){
                    guarded(ui,Items.IRON_PICKAXE,"安装手摇磨",NativeMill.BILL+"\n另派一张原生工单。已有设备和库存保留，安装不会升级厂房。",g,q->{
                        if(g.sites.get(a.key)!=a)return;
                        String problem=installMill(q,a.key);
                        say(q,problem==null?a.note:problem);
                    });
                }else if(a.fitting)ui.info(Items.CHEST,"安装工单用料",NativeMill.BILL);
            }
            if(a.hut!=null){
                var at=a.hut.anchor(g.center(a.key),a.w,a.d);
                ui.info(a.hut.block().asItem(),"原生小屋 · "+a.hut.block().getName().getString(),NativeHutPlanner.PACK+" · 核心 "+at.toShortString()
                    +"\n"+(a.anchor==null?"随身需建造工具和核心各 1 件。营造材料交给原生请求。":"已安置核心，继续委托不会重复扣取。"));
            }
            if(a.pending()){
                ui.info(Items.CHEST,"小屋领料与快递",requests(c,a));
                guarded(ui,Items.CLOCK,"核验原生工单 #"+a.order,"检查 MineColonies 队列和现场方块。缺材料请在建筑工小屋核对请求。",g,q->{
                    if(g.sites.get(a.key)!=a)return;
                    say(q,verify(q,a.key));
                });
            }else if(a.stage<a.goal()){
                guarded(ui,Items.IRON_AXE,a.stage==0?"提交原生工单":"委托下一期","仅新增一张原生工单，实际由建筑工施工。",g,q->{
                    if(g.sites.get(a.key)!=a)return;
                    String issue=issue(q,a.key);
                    if(issue!=null){a.note=issue;data(q).setDirty();}
                    say(q,a.note);
                });
                boolean paused=!a.paused;
                guarded(ui,Items.LEVER,paused?"暂停这处派工":"恢复这处派工","保留已建部分。",g,q->{a.paused=paused;data(q).setDirty();});
                if(a.stage==0&&a.sent==0)guarded(ui,Items.SHEARS,"撤销未派工规划","仅释放从未收到原生工单的预留格。",g,q->{
                    if(g.sites.get(a.key)!=a||a.stage!=0||a.pending()||a.sent!=0)return;
                    g.sites.remove(a.key);g.cells.values().removeIf(s->s==a);data(q).setDirty();orders(q,g,0);
                });
            }
            ui.add(Items.COMPASS,"定位地块","查看周边。",q->map(q,g,View.home().focus(a.key)));
            ui.add(Items.PAPER,"原生工单与升级",summary(g),q->orders(q,g,0));
            back(ui);
        });
    }
}
