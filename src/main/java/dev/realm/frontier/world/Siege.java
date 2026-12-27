package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import static dev.realm.frontier.world.WorldLife.*;
import com.minecolonies.api.colony.IColonyManager;
import dev.realm.frontier.Frontier;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.*;

final class Siege {
    static final String SENTINEL="RealmFrontierSentinel", LEADER="FrontierLeader";
    private Siege(){}
    private static boolean guard(Entity e){return e instanceof IronGolem&&e.getPersistentData().contains(SENTINEL);}
    private static boolean troop(Entity e){return e instanceof IronGolem&&e.getPersistentData().hasUUID(LEADER);}
    static Town town(WorldLedger a,Entity e){
        int i=e.getPersistentData().getInt(SENTINEL);
        return guard(e)&&i>=0&&i<6&&i<a.towns.size()&&a.towns.get(i).sentinels.contains(e.getUUID())?a.towns.get(i):null;
    }
    static void onJoin(EntityJoinLevelEvent e){
        if(guard(e.getEntity())&&e.getLevel() instanceof ServerLevel level&&town(WorldStore.get(level.getServer()).sim,e.getEntity())==null)
            e.setCanceled(true);
    }
    static void drops(LivingDropsEvent e){
        if(guard(e.getEntity())||troop(e.getEntity()))e.getDrops().clear();
    }
    static boolean clear(ServerLevel level,ServerPlayer p,BlockPos pos){
        return p.serverLevel()==level&&Frontier.allowed(p,pos)&&IColonyManager.getInstance().getColonyByPosFromWorld(level,pos)==null;
    }
    private static BlockPos centre(ServerLevel level,Town t){
        BlockPos site=CivicSites.centre(level,t.id);
        if(site!=null)return site;
        BlockPos at=new BlockPos(t.x,0,t.z);
        return level.hasChunkAt(at)?level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,at):null;
    }
    static boolean inside(ServerLevel level,Town t,ServerPlayer p){
        if(p==null||p.isFakePlayer()||!near(p,t))return false;
        BlockPos centre=centre(level,t);
        return centre!=null&&p.distanceToSqr(centre.getCenter())<=18*18&&clear(level,p,p.blockPosition());
    }
    static void damage(LivingIncomingDamageEvent event){
        Entity victim=event.getEntity(),source=event.getSource().getEntity();
        if(!(victim.level() instanceof ServerLevel level))return;
        boolean attacker=troop(source),defender=guard(source),army=troop(victim),city=guard(victim);
        if(!attacker&&!defender&&!army&&!city)return;
        if(army&&source instanceof ServerPlayer||defender&&!army||attacker&&!city&&!(victim instanceof Enemy)){
            event.setCanceled(true);return;
        }
        if(!city&&!defender)return;
        WorldLedger a=WorldStore.get(level.getServer()).sim;
        Town t=town(a,city?victim:source);
        if(t==null||!WarRules.active(a,t,level.getGameTime())){event.setCanceled(true);return;}
        Town capital=WarRules.seat(a,t.siegeLeader,true);
        ServerPlayer leader=level.getServer().getPlayerList().getPlayer(t.siegeLeader);
        Squad squad=a.squads.get(capital.owner);
        if(squad==null||!inside(level,t,leader)||!clear(level,leader,(city?victim:source).blockPosition())){
            event.setCanceled(true);return;
        }
        if(city&&source instanceof ServerPlayer player){
            if(!inside(level,t,player)||WarRules.seat(a,player.getUUID(),true)!=capital){
                event.setCanceled(true);return;
            }
            Entity direct=event.getSource().getDirectEntity();
            boolean magic=direct instanceof Projectile&&direct.getPersistentData().hasUUID("FrontierChannelShot")
                &&player.getUUID().equals(direct.getPersistentData().getUUID("FrontierChannelShot"));
            boolean knife=direct==player&&BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString().equals("realmindustry:forged_knife");
            event.setAmount(event.getAmount()+WarRules.bonus(knife,magic));return;
        }
        Entity unit=city?source:victim;
        if(!troop(unit)||!squad.troops.contains(unit.getUUID())||!clear(level,leader,unit.blockPosition())
            ||leader.distanceToSqr(unit)>324||source.distanceToSqr(victim)>25)event.setCanceled(true);
    }
    private static boolean spawn(ServerLevel level,ServerPlayer leader,Town t){
        BlockPos at=centre(level,t);
        if(at==null)return false;
        IronGolem g=EntityType.IRON_GOLEM.create(level);
        if(g==null)return false;
        // A fixed, bounded set of outdoor rally points avoids terrain edits and chunk loads.
        for(int n=0;n<32;n++){
            int x=(n%8-4)*2,z=n/8*4-6;
            BlockPos pos=at.offset(x,0,z);
            if(!level.hasChunkAt(pos))continue;
            pos=level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos);
            if(Math.abs(pos.getY()-at.getY())>3||!clear(level,leader,pos)||!clear(level,leader,pos.below())||
                !level.getBlockState(pos.below()).isSolidRender(level,pos.below())||!level.getFluidState(pos).isEmpty()||
                level.getBlockEntity(pos.below())!=null)continue;
            g.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
            if(!level.noCollision(g)||!level.getEntities(g,g.getBoundingBox()).isEmpty())continue;
            g.setNoAi(true);g.setPlayerCreated(true);g.setPersistenceRequired();
            g.getAttribute(Attributes.MAX_HEALTH).setBaseValue(36+4*t.tier);
            g.setHealth(g.getMaxHealth());
            g.setCustomName(Component.literal(t.name+" · 城防卫士"));g.setCustomNameVisible(true);
            g.getPersistentData().putInt(SENTINEL,t.id);
            t.sentinels.add(g.getUUID());
            if(level.addFreshEntity(g))return true;
            t.sentinels.remove(g.getUUID());return false;
        }
        return false;
    }
    static void disperse(ServerLevel level,Collection<UUID> ids){
        for(UUID id:ids)if(level.getEntity(id) instanceof IronGolem g&&guard(g))g.discard();
    }
    static List<IronGolem> force(ServerPlayer p,Squad squad){
        if(squad==null)return List.of();
        return squad.troops.stream().map(id->p.serverLevel().getEntity(id)).filter(IronGolem.class::isInstance)
            .map(IronGolem.class::cast).filter(g->g.isAlive()&&troop(g)&&g.distanceToSqr(p)<=324
                &&clear(p.serverLevel(),p,g.blockPosition())).limit(6).toList();
    }
    static void start(ServerPlayer p,Town home,Town t,Squad squad){
        ServerLevel level=p.serverLevel();WorldLedger a=sim(p);
        int count=force(p,squad).size();
        if(!inside(level,t,p)||squad==null||squad.supplies<count*2+1||!WarRules.begin(a,home,t,squad,p.getUUID(),count,level.getGameTime())){
            say(p,"须在广场18格内，带到阵铁卫，每名2军粮，另留1粮接管。每班限一次，同时只能围攻一城。");return;
        }
        dirty(p);p.closeContainer();
        say(p,"围城开始。护送铁卫进场，用武器或引气箭协助击倒城防卫士。120秒内打开军团页接管。");
    }
    static void take(ServerPlayer p,Town t){
        WorldLedger a=sim(p);ServerLevel level=p.serverLevel();
        Town home=WarRules.seat(a,p.getUUID(),true);
        if(home==null||!inside(level,t,p))return;
        var ids=List.copyOf(t.sentinels);
        var squad=a.squads.get(home.owner);
        if(!WarRules.occupy(a,t,p.getUUID(),force(p,squad).size(),level.getGameTime())){
            say(p,"需发起者在场、1军粮和多于守军的铁卫。尚有守军须至少坚守20秒。");return;
        }
        disperse(level,ids);dirty(p);say(p,"已接管"+t.name+"，保留原有劳工、仓库和工艺，存活守军收押。");
    }
    private static void strike(ServerLevel level,IronGolem from,IronGolem to,float amount){
        if(!from.isAlive()||!to.isAlive()||!from.hasLineOfSight(to))return;
        level.broadcastEntityEvent(from,(byte)4);
        to.hurt(level.damageSources().mobAttack(from),amount);
    }
    static void tick(ServerLevel level,WorldStore book){
        WorldLedger a=book.sim;
        for(Town t:a.towns){
            if(t.siegeLeader==null)continue;
            ServerPlayer leader=level.getServer().getPlayerList().getPlayer(t.siegeLeader);
            if(!WarRules.active(a,t,level.getGameTime())||!inside(level,t,leader)){
                disperse(level,t.sentinels);WarRules.end(t);book.setDirty();t.note(a.step,"围攻结束，守军归营。");continue;
            }
            Squad squad=a.squads.get(WarRules.seat(a,t.siegeLeader,true).owner);
            var troops=force(leader,squad);
            if(t.guards<t.sentinels.size()){
                disperse(level,List.copyOf(t.sentinels.subList(t.guards,t.sentinels.size())));
                t.sentinels.subList(t.guards,t.sentinels.size()).clear();book.setDirty();
            }
            if(t.sentinels.size()<Math.min(t.guards,6)){
                if(spawn(level,leader,t))book.setDirty();
                else if(level.getGameTime()%100==0)say(leader,"城防卫士缺少安全空地，暂停接管。");
            }
            if(troops.isEmpty())continue;
            for(UUID id:List.copyOf(t.sentinels)){
                if(!(level.getEntity(id) instanceof IronGolem g)||!g.isAlive())continue;
                IronGolem enemy=troops.stream().filter(Entity::isAlive).min(Comparator.comparingDouble(unit->g.distanceToSqr(unit))).orElse(null);
                if(enemy!=null&&g.distanceToSqr(enemy)<=16)strike(level,g,enemy,t.hunger>0?4:8);
            }
            if(squad.supplies==0)continue;
            for(IronGolem unit:troops){
                if(!unit.isAlive())continue;
                IronGolem target=null;
                for(UUID id:t.sentinels)if(level.getEntity(id) instanceof IronGolem g&&g.isAlive()
                    &&(target==null||unit.distanceToSqr(g)<unit.distanceToSqr(target)))target=g;
                if(target==null)continue;
                if(unit.distanceToSqr(target)<=12)strike(level,unit,target,7);
                else unit.getNavigation().moveTo(target,1.15);
            }
        }
    }
}
