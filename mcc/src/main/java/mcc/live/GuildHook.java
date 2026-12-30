package mcc.live;

import com.ldtteam.structurize.api.RotationMirror;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.api.util.ColonyUtils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.jobs.JobBuilder;
import com.minecolonies.core.colony.workorders.WorkOrderDecoration;
import com.minecolonies.core.entity.ai.workers.builder.EntityAIStructureBuilder;
import com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Live server adapter for the incremental stage ledger. No creative path, no order submission,
 * no NBT changes, no force-load, and no independent completion or credit. Discovery
 * uses online owners. Only an already-authorized active crew is polled each tick.
 */
@EventBusSubscriber(modid="mcc")
public final class GuildHook {
    private GuildHook(){}
    private static final Logger LOG=LogUtils.getLogger();
    private static final Map<MinecraftServer,Map<String,Session>> RUNNING=new IdentityHashMap<>();

    private record Site(ServerLevel level,IColony colony,UUID owner,WorkOrderDecoration order,
                        BuildingBuilder lead,UUID leadWorker){}
    private static boolean local(ServerLevel l,IColony c,BlockPos pos){
        var chunk=l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk!=null&&ColonyUtils.getOwningColony(chunk)==c.getID()
            &&l.getWorldBorder().isWithinBounds(pos);
    }
    private static Site lookup(MinecraftServer server,IColony c,ServerPlayer p){
        if(p==null||!p.isAlive()||p.isFakePlayer()||p.isSpectator()||!server.isSameThread()
            ||Constants.BUILDER_INF_RESOURECES||!c.isActive()||c.getWorld()!=p.serverLevel()
            ||!p.getUUID().equals(c.getPermissions().getOwner()))return null;
        var l=p.serverLevel();
        if(server.getLevel(l.dimension())!=l||IColonyManager.getInstance().getColonyByWorld(c.getID(),l)!=c)return null;
        var t=Dominion.snapshot(server,c);
        int i=t.getInt("auto")-1;
        if(Dominion.country(t)<0||i<0||i>2||!t.contains("survey"+i)||!t.hasUUID("foreman")
            ||!p.getUUID().equals(t.getUUID("foreman"))||!CivicWork.gate(t,i).isEmpty())return null;
        var d=t.getCompound("build"+i);
        var spec=WonderStages.current(t,i);
        if(spec==null||!d.getBoolean("issued"))return null;
        var anchor=spec.anchor(WonderPlan.of(Dominion.country(t),i),BlockPos.of(t.getLong("survey"+i)));
        if(!WonderStages.valid(d,c,spec,anchor)||!WonderOrders.authorization(p,c).isEmpty()
            ||!local(l,c,p.blockPosition())||IColonyManager.getInstance().getColonyByPosFromWorld(l,p.blockPosition())!=c)
            return null;
        int id=d.getInt("orderId");
        if(!(c.getWorkManager().getWorkOrder(id) instanceof WorkOrderDecoration o)||o.getID()!=id
            ||o.getColony()!=c||!o.isClaimed()||o.getClaimedBy()==null||o.getWorkOrderType()!=WorkOrderType.BUILD
            ||o.getStage()!=BuildingProgressStage.BUILD_SOLID||o.getRotationMirror()!=RotationMirror.NONE
            ||!"mcc_wonders".equals(o.getStructurePack())||!spec.file().equals(o.getStructurePath())
            ||!anchor.equals(o.getLocation()))return null;
        var bp=o.getBlueprint();
        if(bp==null||bp.getRotationMirror()!=RotationMirror.NONE||bp.getSizeX()!=spec.width()
            ||(bp.getEntities()!=null&&bp.getEntities().length!=0)
            ||bp.getSizeY()!=spec.height()||bp.getSizeZ()!=spec.depth()
            ||!new BlockPos(spec.width()/2,0,spec.depth()/2).equals(bp.getPrimaryBlockOffset()))return null;
        if(!local(l,c,o.getClaimedBy())||
           !(c.getServerBuildingManager().getBuilding(o.getClaimedBy()) instanceof BuildingBuilder b)
           ||!b.isBuilt()||b.isDeconstructed()||b.getColony()!=c||b.getBuildingLevel()<1
           ||!b.getPosition().equals(o.getClaimedBy())||b.getWorkOrder()!=o)return null;
        for(var who:b.getAllAssignedCitizen()){
            if(who.getWorkBuilding()!=b||who.isChild()||who.isPaused()||who.isAsleep()||who.getCitizenDiseaseHandler().isSick()
                ||!(who.getJob() instanceof JobBuilder job)||!(job.getWorkerAI() instanceof EntityAIStructureBuilder)
                ||!(who.getEntity().orElse(null) instanceof EntityCitizen e)||e.level()!=l||!e.isAlive()||!e.isActive())continue;
            return new Site(l,c,p.getUUID(),o,b,e.getUUID());
        }
        return null;
    }

    /** Keep one real source for the whole session. A true fetch result alone is
     * insufficient: a matching item must actually be in the helper's inventory. */
    private static final class InventoryOnly implements Masons.Materials {
        final Masons.Materials hut;
        final Site site;
        InventoryOnly(Site site){
            this.site=site;
            this.hut=new HutMaterials(site.level,site.colony,site.lead);
        }
        @Override public boolean prepare(EntityCitizen who,ItemStack unit){
            if(Constants.BUILDER_INF_RESOURECES||unit==null||unit.isEmpty()||unit.getCount()!=1
                ||who==null||who.level()!=site.level||!who.isAlive()||!who.isActive()
                ||who.getUUID().equals(site.leadWorker)||who.getCitizenData()==null
                ||!(who.getCitizenData().getWorkBuilding() instanceof BuildingBuilder helper)
                ||helper==site.lead||helper.getColony()!=site.colony||site.lead.getWorkOrder()!=site.order
                ||site.order.getStage()!=BuildingProgressStage.BUILD_SOLID)return false;
            if(Masons.count(who.getInventoryCitizen(),unit)>0)return true;
            // A false result lets Masons keep the target while HutMaterials walks
            // this helper to the real hut; it must not be superseded by a site walk.
            return hut.prepare(who,unit.copy())&&Masons.count(who.getInventoryCitizen(),unit)>0;
        }
    }

    private static final class Session implements AutoCloseable {
        final Site site;
        final Masons masons;
        final InventoryOnly supply;
        boolean closed;
        long nextReview;
        int knownOrders;

        Session(Site site){
            this.site=site;
            supply=new InventoryOnly(site);
            masons=new Masons(site.level,site.colony,site.lead,supply,GuildPolicy.MAX,GuildPolicy.INTERVAL);
        }

        boolean matches(Site s){
            return !closed&&s!=null&&s.level==site.level&&s.colony==site.colony&&s.order==site.order
                &&s.lead==site.lead&&s.leadWorker.equals(site.leadWorker)&&site.owner.equals(s.owner)&&masons.active();
        }

        // On a single recruitment pass every 40 ticks whitelist only idle,
        // automatically managed huts. Helpers in transit keep walking meanwhile.
        // breakUntil is in-memory Masons backoff only, never a colony job edit.
        private boolean review(long now){
            var c=site.colony;
            var busy=new HashSet<BlockPos>();
            int waiting=0,wonders=0;
            var orders=c.getWorkManager().getWorkOrders();
            knownOrders=orders.size();
            for(var order:orders.values()){
                if("mcc_wonders".equals(order.getStructurePack()))wonders++;
                if(order.isClaimed())busy.add(order.getClaimedBy());
                else if(order instanceof IBuilderWorkOrder)waiting++;
            }
            if(wonders!=1)return false;
            var ready=new ArrayList<Integer>();
            var distance=new HashMap<Integer,Double>();
            var all=new ArrayList<Integer>();
            for(var structure:c.getServerBuildingManager().getBuildings().values()){
                if(!(structure instanceof BuildingBuilder b)||b==site.lead)continue;
                boolean canUse=b.isBuilt()&&!b.isDeconstructed()&&b.getColony()==c&&b.getBuildingLevel()>0
                    &&!b.getManualMode()&&!busy.contains(b.getPosition())&&local(site.level,c,b.getPosition())
                    &&!b.hasWorkOrder()&&b.getNeededResources().isEmpty();
                boolean counted=false;
                for(var worker:b.getAllAssignedCitizen()){
                    int id=worker.getId();
                    all.add(id);
                    if(!canUse||counted||worker.getWorkBuilding()!=b||worker.isChild()||worker.isAsleep()||worker.isPaused()
                        ||worker.getCitizenDiseaseHandler().isSick()||!b.getOpenRequests(id).isEmpty()
                        ||masons.breakUntil.getOrDefault(id,0L)>now
                        ||!(worker.getEntity().orElse(null) instanceof EntityCitizen actor)
                        ||actor.level()!=site.level||!actor.isActive()||!actor.isAlive()
                        ||actor.getUUID().equals(site.leadWorker)
                        ||!(worker.getJob() instanceof JobBuilder job)
                        ||!(job.getWorkerAI() instanceof EntityAIStructureBuilder ai))continue;
                    var state=actor.getCitizenAI().getState();
                    if(!masons.team.containsKey(id)&&(ai.getState()!=AIWorkerState.IDLE&&ai.getState()!=AIWorkerState.START_WORKING
                        ||state!=CitizenAIState.IDLE&&state!=CitizenAIState.WORKING))continue;
                    ready.add(id);
                    distance.put(id,actor.blockPosition().distSqr(site.order.getLocation()));
                    counted=true;
                }
            }
            // Keep active trips and prefer nearby candidates over map iteration order.
            ready.sort(Comparator.<Integer>comparingDouble(distance::get).thenComparingInt(Integer::intValue));
            var selected=GuildPolicy.select(ready,masons.team.keySet(),waiting);
            masons.selected.clear();
            masons.selected.addAll(selected);
            var members=masons.team.values().iterator();
            while(members.hasNext()){
                var h=members.next();
                if(!selected.contains(h.id)){h.release();members.remove();}
            }
            for(int id:all)if(!selected.contains(id))
                masons.breakUntil.merge(id,nextReview,Math::max);
            masons.breakUntil.values().removeIf(end->end<=now);
            return true;
        }

        // A manual flag present BEFORE our call belongs to the player. Release
        // this helper without Masons.leave() resetting the player's setting.
        private void yieldExternal(){
            var members=masons.team.values().iterator();
            while(members.hasNext()){
                var h=members.next();
                if(h.hut.getManualMode()||h.hut.isDeconstructed()
                    ||!local(site.level,site.colony,h.hut.getPosition())
                    ||!h.hut.getOpenRequests(h.id).isEmpty()){
                    h.release();members.remove();
                }
            }
        }
        void tick(){
            long now=site.level.getGameTime();
            yieldExternal();
            // A changing queue must not trigger unbounded scans. Yield for
            // at most one review interval while native assignments settle.
            if(now<nextReview&&knownOrders!=site.colony.getWorkManager().getWorkOrders().size()){
                for(var h:masons.team.values())h.release();
                masons.team.clear();
                return;
            }
            if(now>=nextReview){
                nextReview=GuildPolicy.nextReview(now);
                if(!review(now)){close();return;}
            }else if(masons.team.isEmpty())return;
            try{
                masons.tick();
            }finally{
                // Avoid a colony scan or opportunistic recruits between reviews.
                masons.nextRecruit=Math.max(nextReview,masons.nextRecruit);
                // No hut mode writes in the pack. A new native claim always wins.
            }
        }
        @Override public void close(){
            if(closed)return;
            closed=true;
            // At this boundary a MANUAL setting always precedes our call.
            // Do not touch chunks or request managers during world teardown.
            masons.team.values().removeIf(h->{
                if(!h.hut.getManualMode())return false;
                h.release();
                return true;
            });
            try{masons.close();}
            finally{
                if(supply.hut instanceof AutoCloseable closer){
                    try{closer.close();}catch(Exception e){LOG.warn("MCC: releasing material source",e);}
                }
            }
        }
    }

    private static void end(Session session){
        try{session.close();}
        catch(RuntimeException|LinkageError ex){LOG.error("MCC: failed to release assistants",ex);}
    }
    private static void sweep(MinecraftServer s,ServerLevel l,UUID owner){
        var sessions=RUNNING.get(s);
        if(sessions==null)return;
        var it=sessions.values().iterator();
        while(it.hasNext()){
            var entry=it.next();
            if((l==null||entry.site.level==l)&&(owner==null||entry.site.owner.equals(owner))){
                it.remove();end(entry);
            }
        }
        if(sessions.isEmpty())RUNNING.remove(s);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void after(ServerTickEvent.Post event){
        MinecraftServer s=event.getServer();
        if(!s.isSameThread()||!s.isRunning())return;
        if(Constants.BUILDER_INF_RESOURECES){sweep(s,null,null);return;}
        var sessions=RUNNING.get(s);
        if(sessions==null&&s.getTickCount()%GuildPolicy.REVIEW!=0)return;
        if(sessions==null){sessions=new HashMap<>();RUNNING.put(s,sessions);}
        if(s.getTickCount()%GuildPolicy.REVIEW==0){
            var manager=IColonyManager.getInstance();
            for(var p:s.getPlayerList().getPlayers()){
                try{
                    if(p.isFakePlayer()||!p.isAlive()||p.isSpectator())continue;
                    var c=manager.getIColonyByOwner(p.serverLevel(),p.getUUID());
                    if(c==null||sessions.containsKey(Town.key(c)))continue;
                    var site=lookup(s,c,p);
                    if(site!=null)sessions.put(Town.key(c),new Session(site));
                }catch(RuntimeException|LinkageError ex){LOG.error("MCC: could not start guild assistants",ex);}
            }
        }
        var it=sessions.values().iterator();
        while(it.hasNext()){
            var job=it.next();
            try{
                var p=s.getPlayerList().getPlayer(job.site.owner);
                if(!job.matches(lookup(s,job.site.colony,p))){it.remove();end(job);continue;}
                job.tick();
            }catch(RuntimeException|LinkageError ex){
                it.remove();end(job);
                LOG.error("MCC: releasing assistants; native work order unchanged",ex);
            }
        }
        if(sessions.isEmpty())RUNNING.remove(s);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void save(LevelEvent.Save event){
        if(event.getLevel() instanceof ServerLevel l&&l.getServer().isSameThread())sweep(l.getServer(),l,null);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void unload(LevelEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel l&&l.getServer().isSameThread())sweep(l.getServer(),l,null);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer p)sweep(p.server,p.serverLevel(),p.getUUID());
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void stopping(ServerStoppingEvent event){sweep(event.getServer(),null,null);}
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){sweep(event.getServer(),null,null);}

    static String workers(IColony c,int orderId){
        var byTown=RUNNING.get(((ServerLevel)c.getWorld()).getServer());
        var active=byTown==null?null:byTown.get(Town.key(c));
        if(active==null||active.site.order.getID()!=orderId)return "等待协作";
        return "主工 + "+active.masons.team.size()+" 名协作工";
    }

    /** Optional read-only integration diagnostic. Only call on the owning server thread. */
    public static String report(IColony colony){
        if(colony==null||!(colony.getWorld() instanceof ServerLevel l)||!l.getServer().isSameThread())return "inactive";
        var active=RUNNING.get(l.getServer());
        var session=active==null?null:active.get(Town.key(colony));
        return session==null||session.site.colony!=colony?"inactive":session.masons.report();
    }
}
