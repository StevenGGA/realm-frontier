package mcc.live;

import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.util.BlockInfo;
import com.minecolonies.api.colony.*;
import com.minecolonies.api.colony.workorders.*;
import com.minecolonies.api.entity.ai.statemachine.states.*;
import com.minecolonies.api.util.ColonyUtils;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.jobs.JobBuilder;
import com.minecolonies.core.entity.ai.workers.builder.EntityAIStructureBuilder;
import com.minecolonies.core.entity.ai.workers.util.*;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.minecolonies.core.entity.pathfinding.navigation.EntityNavigationUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.items.IItemHandler;
import java.util.*;
import java.util.function.*;

// Cooperative extension for one real decoration. No helper can own, complete or advance an order.
// The job is allowed to outlive this object. Its canonical world and native progress remain authoritative.
public final class Masons implements AutoCloseable {
    public interface Materials {
        boolean prepare(EntityCitizen who, ItemStack unit);
    }
    static final Set<Block> stone=Set.of(Blocks.STONE_BRICKS,Blocks.CALCITE,Blocks.DIORITE,Blocks.POLISHED_DIORITE,
        Blocks.WHITE_CONCRETE,Blocks.BLUE_CONCRETE,Blocks.SMOOTH_STONE,Blocks.YELLOW_TERRACOTTA,
        Blocks.BLUE_TERRACOTTA,Blocks.YELLOW_CONCRETE,Blocks.GREEN_TERRACOTTA,Blocks.MOSS_BLOCK,
        Blocks.CHISELED_STONE_BRICKS,Blocks.POLISHED_ANDESITE,Blocks.DEEPSLATE_TILES,Blocks.DARK_OAK_PLANKS,
        Blocks.CHISELED_QUARTZ_BLOCK,Blocks.GOLD_BLOCK,Blocks.STONE,Blocks.COBBLESTONE,
        Blocks.OAK_PLANKS,Blocks.SPRUCE_PLANKS,Blocks.BIRCH_PLANKS,Blocks.BRICKS,
        Blocks.SANDSTONE,Blocks.SMOOTH_SANDSTONE,Blocks.CUT_SANDSTONE,Blocks.RED_SANDSTONE,
        Blocks.POLISHED_BLACKSTONE,Blocks.POLISHED_BLACKSTONE_BRICKS,Blocks.BLACKSTONE,Blocks.NETHER_BRICKS,
        Blocks.RED_NETHER_BRICKS,Blocks.DEEPSLATE_BRICKS,Blocks.POLISHED_DEEPSLATE,Blocks.COBBLED_DEEPSLATE,
        Blocks.END_STONE_BRICKS,Blocks.END_STONE,Blocks.PURPUR_BLOCK,Blocks.OBSIDIAN,
        Blocks.POLISHED_GRANITE,Blocks.ANDESITE,Blocks.GRAY_CONCRETE,Blocks.BLACK_CONCRETE,Blocks.CYAN_CONCRETE,
        Blocks.LIGHT_GRAY_CONCRETE,Blocks.WHITE_TERRACOTTA,Blocks.RED_TERRACOTTA,
        Blocks.IRON_BLOCK,Blocks.QUARTZ_BLOCK,Blocks.SMOOTH_QUARTZ,Blocks.CUT_COPPER,Blocks.GLASS,
        Blocks.WARPED_PLANKS,Blocks.CHERRY_PLANKS,Blocks.JUNGLE_PLANKS,Blocks.MANGROVE_PLANKS);
    final IColony colony;
    final BuildingBuilder lead;
    final IBuilderWorkOrder order;
    final ServerLevel level;
    final Blueprint drawing;
    final BlockPos origin;
    final Materials source;
    final Map<Integer,Helper> team=new LinkedHashMap<>();
    final List<LinkedList<BlockPos>> courses=new ArrayList<>();
    final Set<Integer> selected=new HashSet<>();
    final Set<BlockPos> claimed=new HashSet<>();
    final Map<BlockPos,Long> avoid=new HashMap<>();
    final int slots,interval;
    final long started;
    int placed,paid,peak,swaps;
    int concurrent;
    long nextRecruit;
    final Set<Integer> contributing=new TreeSet<>();
    final boolean preferBatch=true;
    long refreshBatch;
    final Set<Block> batchBlocks=new HashSet<>();
    final Map<Integer,Long> breakUntil=new HashMap<>();
    boolean closed;
    public Masons(ServerLevel l,IColony c,BuildingBuilder b,Materials materials,int n,int interval){
        level=l;colony=c;lead=b;source=materials;slots=n;this.interval=interval;
        order=Objects.requireNonNull(b.getWorkOrder());
        drawing=Objects.requireNonNull(order.getBlueprint());
        origin=order.getLocation().subtract(drawing.getPrimaryBlockOffset());
        started=l.getGameTime();
        if(!active()||interval<1||n>10||n<1)throw new IllegalArgumentException();
    }
    public boolean active(){
        return !closed && level.getServer().isSameThread() && lead.getWorkOrder()==order
            && order.getStage()==BuildingProgressStage.BUILD_SOLID && order.getBlueprint()==drawing
            && order.getClaimedBy().equals(lead.getID()) && colony.getWorkManager().getWorkOrder(order.getID())==order;
    }
    public static int count(IItemHandler inv,ItemStack need){
        int n=0;
        for(int i=0;i<inv.getSlots();i++){
            var s=inv.getStackInSlot(i);
            if(!s.isEmpty()&&ItemStack.isSameItemSameComponents(s,need)) n+=s.getCount();
        }
        return n;
    }
    int course(){
        var p=lead.getProgress();
        return p==null||p.getA()==null?0:Math.max(0,p.getA().getY());
    }
    // Lazy read of the actual order's solid courses, never split or register another blueprint.
    void readLayer(){
        int y=courses.size();
        if(y>=drawing.getSizeY()||y>course()+4)return;
        if(y>6)courses.get(y-7).clear();
        var layer=new LinkedList<BlockPos>();courses.add(layer);
        var slice=drawing.getStructure()[y];var palette=drawing.getPalette();
        for(int z=0;z<slice.length;z++)for(int x=0;x<slice[z].length;x++){
            if(stone.contains(palette[slice[z][x]].getBlock()))layer.add(new BlockPos(x,y,z));
        }
    }
    boolean inBounds(BlockPos p){
        var ch=level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4);
        return ch!=null&&ColonyUtils.getOwningColony(ch)==colony.getID()&&level.getWorldBorder().isWithinBounds(p);
    }
    boolean eligible(BlockPos p){
        return inBounds(p)&&level.isEmptyBlock(p)&&!level.isEmptyBlock(p.below())&&level.getFluidState(p.below()).isEmpty();
    }
    // The schematic block may be several metres above a walkable floor. Ask the
    // navigator for real headroom instead of repeatedly requesting the high block itself.
    BlockPos footing(BlockPos feet,BlockPos p) {
        int fy=Math.min(p.getY()+1,Math.max(p.getY()-8,feet.getY()));
        int sx=Integer.compare(feet.getX(),p.getX()),sz=Integer.compare(feet.getZ(),p.getZ());
        for(int dist=0;dist<=8;dist++)for(int dir=0;dir<(dist==0?1:2);dir++){
            int y=fy+(dir==0?dist:-dist);
            if(y<p.getY()-8||y>p.getY()+1)continue;
            var a=new BlockPos(p.getX(),y,p.getZ());
            for(int i=0;i<=5;i++){
                var f=switch(i){case 0->a.offset(sx*2,0,sz*2);case 1->a;case 2->a.north(2);case 3->a.east(2);case 4->a.south(2);default->a.west(2);};
                if(!inBounds(f)||!level.isEmptyBlock(f)||!level.isEmptyBlock(f.above()))continue;
                if(level.getBlockState(f.below()).isFaceSturdy(level,f.below(),net.minecraft.core.Direction.UP))return f;
            }
        }
        return null;
    }
    static String fmt(BlockPos p){return p==null?"-":p.getX()+","+p.getY()+","+p.getZ();}
    static boolean reached(BlockPos from,BlockPos p){
        double dy=from.getY()-p.getY();
        return from.distSqr(p)-dy*dy<=25 && Math.abs(dy)<=8;
    }
    boolean free(BuildingBuilder hut){
        return hut!=lead&&hut.isBuilt()&&!hut.hasWorkOrder()&&hut.getNeededResources().isEmpty()
            &&colony.getWorkManager().getWorkOrders().values().stream().noneMatch(w->w.isClaimed()&&hut.getPosition().equals(w.getClaimedBy()));
    }
    final class Hands extends BuildingStructureHandler<JobBuilder, BuildingBuilder> {
        final Helper helper;
        int before;
        ItemStack unit=ItemStack.EMPTY;
        boolean consumed;
        Hands(Helper h){
            super(level,order,h.ai,new BuildingProgressStage[]{BuildingProgressStage.BUILD_SOLID});
            helper=h;
        }
        @Override public boolean isCreative(){return false;}
        @Override public boolean allowReplace(){return false;}
        @Override public boolean hasRequiredItems(List<ItemStack> items){
            if(items.size()!=1||items.get(0).getCount()!=1||items.get(0).isEmpty()
                ||!items.get(0).is(helper.info.getState().getBlock().asItem()))return false;
            unit=items.get(0).copy();
            before=count(getInventory(),unit);
            return before>0&&super.hasRequiredItems(items);
        }
        @Override public void consume(List<ItemStack> items){
            super.consume(items);
            consumed=before>0 && count(getInventory(),unit)==before-1;
        }
    }
    final class Helper {
        final EntityCitizen actor;
        final BuildingBuilder hut;
        final int id;
        final EntityAIStructureBuilder ai;
        final Hands hands;
        final StructurePlacer placer;
        final int lane;
        BlockPos target;
        BlockInfo info;
        long nextWalk,until,nextTry,idleSince,supplySince,arrival,lastProgress=level.getGameTime();
        long lastHit=level.getGameTime();
        int built,walks,paidHere,lost;
        String state="join";
        Helper(EntityCitizen actor,BuildingBuilder hut,EntityAIStructureBuilder ai,int lane){
            this.actor=actor;this.hut=hut;this.ai=ai;this.lane=lane;
            id=actor.getCitizenData().getId();
            hands=new Hands(this);placer=new StructurePlacer(hands);
        }
        void release(){
            if(target!=null)claimed.remove(target);
            target=null;info=null;nextWalk=0;arrival=0;supplySince=0;
        }
        void choose(long now){
            BlockPos feet=actor.blockPosition();
            double score=Double.MAX_VALUE;
            int y0=Math.max(0,course()-1);
            BlockPos best=null;
            Set<Block> inHand=new HashSet<>();
            if(preferBatch){
                var bag=actor.getInventoryCitizen();
                for(int j=0;j<bag.getSlots();j++){
                    var item=bag.getStackInSlot(j);
                    if(!item.isEmpty()&&item.getItem() instanceof net.minecraft.world.item.BlockItem bi&&stone.contains(bi.getBlock())&&item.getComponentsPatch().isEmpty())
                        inHand.add(bi.getBlock());
                }
            }
            for(int y=y0;y<courses.size()&&y<=course()+4;y++){
                var it=courses.get(y).iterator();
                while(it.hasNext()){
                    var q=it.next();
                    if(claimed.contains(q)||avoid.getOrDefault(q,0L)>now)continue;
                    BlockPos w=origin.offset(q);
                    if(w.distSqr(feet)>score)continue;
                    Block material=drawing.getBlockState(q).getBlock();
                    if(preferBatch&&!batchBlocks.contains(material)&&!inHand.contains(material))continue;
                    if(!inBounds(w))continue;
                    if(!level.isEmptyBlock(w)){it.remove();continue;}
                    if(!eligible(w))continue;
                    double bias=(q.getX()-(lane+0.5)*drawing.getSizeX()/slots);
                    double d=w.distSqr(feet)+(built==0?bias*bias*3:bias*bias*.002)+(y-y0)*6;
                    if(preferBatch&&!inHand.contains(material)&&!inHand.isEmpty())d+=150000;
                    if(w.getY()-feet.getY()>8) d+=40000;
                    // Keep fresh arrivals apart, but share every remaining position dynamically.
                    for(var other:team.values())if(other!=this&&other.target!=null&&q.distSqr(other.target)<36)d+=300;
                    if(d<score){score=d;best=q;}
                }
            }
            if(best!=null){
                if(!claimed.add(best))throw new IllegalStateException("duplicate lease");
                target=best;until=now+2000;
            }else {nextTry=now+32;state="waiting";}
        }
        boolean valid(){
            var who=actor.getCitizenData();
            return actor.isAlive()&&actor.isActive()&&actor.level()==level&&who!=null&&who.getWorkBuilding()==hut&&
                who.getJob() instanceof JobBuilder jb&&jb.getWorkerAI()==ai&&free(hut)&&!who.isPaused()&&!who.isAsleep()
                &&!who.getCitizenDiseaseHandler().isSick();
        }
        void advance(long now){
            var activity=actor.getCitizenAI().getState();
            if(activity!=CitizenAIState.WORKING&&activity!=CitizenAIState.IDLE&&activity!=CitizenAIState.WORK){
                state="rest:"+activity;release();if(idleSince==0)idleSince=now;return;
            }
            if(ai.getState()!=AIWorkerState.IDLE&&ai.getState()!=AIWorkerState.START_WORKING){state="native:"+ai.getState();release();if(idleSince==0)idleSince=now;return;}
            idleSince=0;
            ai.setDelay(8);
            if(now<nextTry)return;
            if(target==null)choose(now);
            if(target==null)return;
            var p=origin.offset(target);
            if(!eligible(p)||now>=until){
                if(now>=until)avoid.put(target,now+1800L);
                release();lost++;return;
            }
            var unit=new ItemStack(drawing.getBlockState(target).getBlock());
            if(count(actor.getInventoryCitizen(),unit)==0){
                if(!source.prepare(actor,unit)){
                    if(supplySince==0)supplySince=now;
                    state="fetch";nextTry=now+10;
                    if(now-supplySince>1600L){avoid.put(target,now+1200L);release();}
                    return;
                }
                // A confirmed pickup starts a fresh outbound leg. Repeated stock
                // checks without an inventory increase must not extend a lease.
                if(count(actor.getInventoryCitizen(),unit)==0)return;
                lastProgress=now;until=now+2400;arrival=0;nextWalk=0;
            }
            if(!reached(actor.blockPosition(),p)){
                state="walk";
                if(actor.blockPosition().distSqr(p)<225){
                    if(arrival==0)arrival=now;
                    if(now-arrival>=120){avoid.put(target,now+1400L);release();lost++;return;}
                }
                if(now>=nextWalk){
                    var f=footing(actor.blockPosition(),p);
                    if(f!=null)EntityNavigationUtils.walkToPos(actor,f,1,false);
                    else EntityNavigationUtils.walkCloseToXNearY(actor,p,order.getLocation(),3,false);
                    nextWalk=now+18;walks++;
                }
                return;
            }
            if(!active()||!free(hut)||!level.isEmptyBlock(p))return;
            if(!actor.getNavigation().isDone())actor.getNavigation().stop();
            info=drawing.getBlockInfoAsMap().get(target);
            if(info==null||info.getTileEntityData()!=null||!stone.contains(info.getState().getBlock())
                ||!hands.getProgressPosInWorld(target).equals(p)||!info.getState().canSurvive(level,p))throw new IllegalStateException("bad cell "+p);
            hands.unit=ItemStack.EMPTY;hands.consumed=false;hands.before=0;
            var result=placer.handleBlockPlacement(level,p,null,info);
            if(level.getBlockState(p).equals(info.getState())){
                if(!hands.consumed)throw new IllegalStateException("unconfirmed debit "+p+" #"+id);
                lead.reduceNeededResource(hands.unit,1);
                state="lay";placed++;paid++;built++;paidHere++;lastHit=now;lastProgress=now;contributing.add(id);
                if(built<=3||built%200==0)com.mojang.logging.LogUtils.getLogger().debug("[COOP-BLOCK] order="+order.getID()+" t="+now+" #"+id+
                    " from="+fmt(actor.blockPosition())+" to="+fmt(p)+" "+hands.unit+" qty="+hands.before+"->"+(hands.before-1)+" made="+built);
                nextTry=now+interval;
            }else{
                state="skip:"+result.getResult();avoid.put(target,now+600L);nextTry=now+15;
            }
            release();
        }
        void leave(){
            release();
            com.mojang.logging.LogUtils.getLogger().debug("[COOP-LEAVE] "+this);
        }
        @Override public String toString(){
            return "#"+id+"@"+fmt(actor.blockPosition())+" "+state+"->"+(target==null?"-":fmt(origin.offset(target)))+
                " placed="+built+" paid="+paidHere+" paths="+walks+" lost="+lost;
        }
    }
    public void tick(){
        if(!active()){close();return;}
        long now=level.getGameTime();
        readLayer();
        if(preferBatch&&now>=refreshBatch){
            batchBlocks.clear();refreshBatch=now+30;
            var demand=lead.getRequiredResources();var ledger=lead.getNeededResources();
            if(demand!=null)for(var r:demand.getResourceMap().entrySet()){
                var line=ledger.get(r.getKey());
                if(line!=null&&r.getValue()>0&&line.getAmount()>0&&line.getItemStack().getItem() instanceof net.minecraft.world.item.BlockItem bi)
                    batchBlocks.add(bi.getBlock());
            }
        }
        if(now%200==0)avoid.values().removeIf(v->v<=now);
        if(now>=nextRecruit&&team.size()<slots){
            nextRecruit=now+10;
            for(var building:colony.getServerBuildingManager().getBuildings().values()){
                if(team.size()==slots)break;
                if(!(building instanceof BuildingBuilder b)||b.getManualMode()||!free(b))continue;
                for(var who:b.getAllAssignedCitizen()){
                    if(!selected.contains(who.getId())||team.containsKey(who.getId())||breakUntil.getOrDefault(who.getId(),0L)>now||!(who.getEntity().orElse(null) instanceof EntityCitizen e)||
                        !(who.getJob() instanceof JobBuilder jb)||!(jb.getWorkerAI() instanceof EntityAIStructureBuilder ai)||
                        !e.isAlive()||!e.isActive()||who.isPaused()||who.isAsleep()||who.getCitizenDiseaseHandler().isSick()||
                        (ai.getState()!=AIWorkerState.IDLE&&ai.getState()!=AIWorkerState.START_WORKING)||
                        (e.getCitizenAI().getState()!=CitizenAIState.WORKING&&e.getCitizenAI().getState()!=CitizenAIState.IDLE)||!b.getOpenRequests(who.getId()).isEmpty())continue;
                    var h=new Helper(e,b,ai,team.size());
                    team.put(h.id,h);peak=Math.max(peak,team.size());
                    com.mojang.logging.LogUtils.getLogger().debug("[COOP-JOIN] order="+order.getID()+" at="+now+" "+h);break;
                }
            }
        }
        var i=team.values().iterator();
        int activeNow=0;
        while(i.hasNext()){
            var h=i.next();
            if(!h.valid()||(h.idleSince>0&&now-h.idleSince>=60)||now-h.lastProgress>3400){
                breakUntil.put(h.id,now+900L);swaps++;h.leave();i.remove();continue;
            }
            h.advance(now);
            if(h.built>0&&now-h.lastHit<100)activeNow++;
        }
        concurrent=Math.max(concurrent,activeNow);
    }
    public String report(){
        return "order="+order.getID()+" t="+level.getGameTime()+" start="+started+" main="+fmt(lead.getPosition())+" course="+course()+
            " assistants="+team.size()+"/"+slots+" peak="+peak+" actual="+placed+" debit="+paid+" swaps="+swaps+" active100="+concurrent+" distinct="+contributing+" leases="+claimed.size()+" "+team;
    }
    public void close(){
        if(closed)return;closed=true;
        for(var h:team.values())h.leave();
        team.clear();claimed.clear();
    }
}
