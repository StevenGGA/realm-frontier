package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLife.*;
import static dev.realm.frontier.world.WorldLedger.*;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** No world generation hook. Only an explicit, revalidated survey can materialize a district. */
final class CivicSites {
    private static final String OFFICE="RealmFrontierOffice";
    private CivicSites(){}
    static void register(){
        NeoForge.EVENT_BUS.addListener(CivicSites::started);
        NeoForge.EVENT_BUS.addListener(CivicSites::placed);
        NeoForge.EVENT_BUS.addListener(CivicSites::broken);
        NeoForge.EVENT_BUS.addListener(CivicSites::talk);
    }
    private static void started(ServerStartedEvent event){
        ServerLevel level=event.getServer().overworld();
        if(level.getGameTime()!=0)return;
        SiteBook book=SiteBook.get(level);
        if(!book.fresh&&book.sites.isEmpty()){book.fresh=true;book.setDirty();}
    }
    private static void mark(ServerLevel level,BlockPos pos){
        if(level!=level.getServer().overworld())return;
        SiteBook sites=SiteBook.get(level);
        if(!sites.fresh||sites.building)return;
        for(Town t:WorldStore.get(level.getServer()).sim.towns){
            if(t.id>=6)break;
            if(Math.abs((long)t.x-pos.getX())<=25&&Math.abs((long)t.z-pos.getZ())<=25){
                if(sites.edits.add(SiteBook.column(pos.getX(),pos.getZ())))sites.setDirty();
                return;
            }
        }
    }
    private static void placed(BlockEvent.EntityPlaceEvent event){
        if(!(event.getLevel() instanceof ServerLevel level)||level!=level.getServer().overworld()||SiteBook.get(level).building)return;
        if(event instanceof BlockEvent.EntityMultiPlaceEvent batch){
            for(BlockSnapshot snap:batch.getReplacedBlockSnapshots())mark(level,snap.getPos());
        }else mark(level,event.getPos());
    }
    private static void broken(BlockEvent.BreakEvent event){
        if(event.getLevel() instanceof ServerLevel level)mark(level,event.getPos());
    }
    static BlockPos centre(ServerLevel level,int id){
        var site=SiteBook.get(level).sites.get(id);
        return site==null||!site.built()?null:site.plaza();
    }

    private static void talk(PlayerInteractEvent.EntityInteract event){
        if(!(event.getTarget() instanceof Villager v)||!(event.getEntity() instanceof ServerPlayer p)
            ||!v.getPersistentData().contains(OFFICE)||p.serverLevel()!=p.server.overworld())return;
        int id=v.getPersistentData().getInt(OFFICE);
        SiteBook.Site site=SiteBook.get(p.serverLevel()).sites.get(id);
        if(site==null||!site.built()||!v.getUUID().equals(site.trader())&&!v.getUUID().equals(site.clerk()))return;
        event.setCancellationResult(InteractionResult.SUCCESS);event.setCanceled(true);
        var a=sim(p);Town t=a.towns.get(id);
        if(p.isFakePlayer()||p.distanceToSqr(v)>36||!p.hasLineOfSight(v)||!admitted(a,p,t)){say(p,"请靠近当事人并确认通商许可。");return;}
        if(v.getUUID().equals(site.trader()))market(p,t);else Guild.open(p,t);
    }
    private static boolean maySurvey(ServerPlayer p,Town t){
        return t.id>=0&&t.id<6&&(t.owner==null||t.owns(p.getUUID()))&&p.mayBuild()&&!p.isFakePlayer()
            &&admitted(sim(p),p,t)&&SiteBook.get(p.serverLevel()).fresh&&!SiteBook.get(p.serverLevel()).sites.containsKey(t.id)
            &&t.siegeLeader==null;
    }
    static void menu(ServerPlayer p,Town t){
        Panel.open(p,t.name+" · 实景街区",(q,u)->{
            back(u);
            BlockPos plaza=centre(q.serverLevel(),t.id);
            if(plaza!=null){
                u.info(Items.BELL,SitePlan.LANDMARKS[t.id],"广场 "+plaza.toShortString()+"。东南棚下找驿商，议事厅前找公会书记，右击办理业务。");
                u.add(Items.COMPASS,"前往城域",bearing(q,t),s->navigate(s,t));
                return;
            }
            if(!maySurvey(q,t)){u.info(Items.BARRIER,"保留驿站服务","只在新主世界、通商开放、无围攻且获许可时可勘察。原有市集与公会仍可使用。");return;}
            u.info(Items.MAP,SitePlan.LANDMARKS[t.id],"走到城心以南18至25格再勘察。避开建筑和生物。勘察不会施工，确认后将永久建成街区。");
            for(boolean small:new boolean[]{false,true})
                u.add(Items.SPYGLASS,small?"勘察紧凑街区 · 23×21":"勘察完整街区 · 31×31",
                    "优先城心，再试四周空地。落差最多五格，不能覆盖玩家设施。",s->preview(s,t,small));
        });
    }
    private static void preview(ServerPlayer p,Town t,boolean small){
        if(!maySurvey(p,t))return;
        String reason="无可用地块";
        for(int[] off:new int[][]{{0,0},{-8,0},{8,0},{0,-8},{0,8}}){
            try{
                var survey=SiteSurvey.inspect(p,t.id,t.x+off[0],t.z+off[1],small);
                Panel.open(p,"确认永久施工 · "+t.name,(q,u)->{
                    u.add(Items.BARRIER,"取消","不改变地形。",s->menu(s,t));
                    u.add(Items.STONE_BRICKS,"确认建造 "+SitePlan.LANDMARKS[t.id],
                        "中心 "+survey.centre().toShortString()+"，落差 "+survey.relief()+" 格，共 "+survey.plan().size()+
                        " 个方块。当地自备材料，覆盖少量草花与积雪，一城仅一次。确认前请认清位置。",s->{
                            if(!maySurvey(s,t)){say(s,"施工授权已变化。");return;}
                            try{
                                var checked=SiteSurvey.inspect(s,t.id,survey.centre().getX(),survey.centre().getZ(),small);
                                if(!survey.before().equals(checked.before())||!survey.plan().equals(checked.plan()))
                                    throw new SiteSurvey.Refused("现场已改变，请重新勘察");
                                materialize(s,t,checked);
                                t.note(sim(s).step,"实景街区落成，驿商与书记到任。");dirty(s);
                                menu(s,t);
                            }catch(SiteSurvey.Refused refused){say(s,refused.getMessage());}
                        });
                });
                return;
            }catch(SiteSurvey.Refused refused){reason=refused.getMessage();}
        }
        say(p,reason+"。市集和公会可直接从手册访问。");
    }

    private static Villager official(ServerLevel level,Town t,BlockPos feet,boolean trader){
        Villager v=EntityType.VILLAGER.create(level);
        if(v==null)throw new SiteSurvey.Refused("居民创建被拒");
        v.moveTo(feet.getX()+.5,feet.getY(),feet.getZ()+.5,0,0);
        v.setPersistenceRequired();v.setNoAi(true);v.setSilent(true);
        v.getPersistentData().putInt(OFFICE,t.id);
        v.setCustomName(Component.literal(t.name+(trader?" · 驿商":" · 公会书记")));v.setCustomNameVisible(true);
        if(!level.noCollision(v)||!level.getEntities(v,v.getBoundingBox()).isEmpty()||!level.addFreshEntity(v))
            throw new SiteSurvey.Refused("驿商或书记无法入驻");
        return v;
    }
    /** Package-private for the smoke fixture, which supplies an isolated high platform and a genuine survey. */
    static void materialize(ServerPlayer p,Town t,SiteSurvey.Survey survey){
        ServerLevel level=p.serverLevel();SiteBook book=SiteBook.get(level);
        if(level!=p.server.overworld()||!book.fresh||t.id<0||t.id>=6||book.sites.containsKey(t.id)||
            !survey.before().keySet().equals(survey.plan().keySet())||survey.plan().isEmpty()||
            level.captureBlockSnapshots||!level.capturedBlockSnapshots.isEmpty()||book.building)
            throw new SiteSurvey.Refused("该地已登记或正在施工");
        for(var entry:survey.before().entrySet()){
            BlockPos pos=entry.getKey();
            if(!Frontier.allowed(p,pos)||entry.getValue()!=level.getBlockState(pos)||level.getBlockEntity(pos)!=null)
                throw new SiteSurvey.Refused("施工范围或权限已变化");
        }
        List<BlockSnapshot> undo=new ArrayList<>();
        List<Villager> staff=new ArrayList<>();
        boolean complete=false;
        book.building=true;
        try{
            level.captureBlockSnapshots=true;
            try{
                for(var entry:survey.plan().entrySet())
                    if(!level.setBlock(entry.getKey(),entry.getValue(),Block.UPDATE_ALL))
                        throw new SiteSurvey.Refused("方块放置被拒绝");
            }finally{
                level.captureBlockSnapshots=false;
                undo.addAll(level.capturedBlockSnapshots);level.capturedBlockSnapshots.clear();
            }
            if(undo.size()!=survey.plan().size()||EventHooks.onMultiBlockPlace(p,undo,Direction.UP))
                throw new SiteSurvey.Refused("领地拒绝施工，已撤回");
            for(var entry:survey.plan().entrySet())
                if(level.getBlockState(entry.getKey())!=entry.getValue())throw new SiteSurvey.Refused("施工期间有外部改动");
            staff.add(official(level,t,survey.centre().offset(7,1,6),true));
            staff.add(official(level,t,survey.centre().offset(-3,1,-2),false));
            book.sites.put(t.id,new SiteBook.Site(survey.centre(),staff.get(0).getUUID(),staff.get(1).getUUID(),p.getUUID(),true));
            book.setDirty();complete=true;
        }finally{
            book.building=false;
            if(!complete){
                for(Villager v:staff)v.discard();
                level.restoringBlockSnapshots=true;
                try{for(BlockSnapshot snap:undo.reversed())snap.restore(Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);}
                finally{level.restoringBlockSnapshots=false;}
            }
        }
        for(BlockSnapshot snap:undo){
            BlockPos pos=snap.getPos();var current=level.getBlockState(pos);
            current.onPlace(level,pos,snap.getState(),false);
            level.markAndNotifyBlock(pos,level.getChunkAt(pos),snap.getState(),current,snap.getFlags(),512);
        }
    }
}
