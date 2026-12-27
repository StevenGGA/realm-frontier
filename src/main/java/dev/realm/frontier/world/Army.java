package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import static dev.realm.frontier.world.WorldLife.*;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.common.NeoForge;

final class Army {
    private Army() {}
    static void register(){
        NeoForge.EVENT_BUS.addListener(Siege::damage);
        NeoForge.EVENT_BUS.addListener(Siege::drops);
        NeoForge.EVENT_BUS.addListener(Siege::onJoin);
    }
    static void tick(ServerLevel level,WorldStore book){Siege.tick(level,book);}
    static void death(LivingDeathEvent event) {
        if(!(event.getEntity().level() instanceof ServerLevel level))return;
        if(event.getEntity() instanceof IronGolem sentinel && sentinel.getPersistentData().contains(Siege.SENTINEL)){
            WorldStore book=WorldStore.get(level.getServer());
            Town t=Siege.town(book.sim,sentinel);
            if(t!=null&&WarRules.casualty(book.sim,t,sentinel.getUUID()))book.setDirty();
        }else if(event.getEntity() instanceof IronGolem guard && guard.getPersistentData().hasUUID("FrontierLeader")){
            WorldStore book=WorldStore.get(level.getServer());
            Squad force=book.sim.squads.get(guard.getPersistentData().getUUID("FrontierLeader"));
            if(force!=null && force.troops.remove(guard.getUUID())){
                var home=book.sim.towns.get(force.home);
                home.losses++;home.note(book.sim.step,"远征军损失一名铁卫。");book.setDirty();
            }
        } else if(event.getEntity() instanceof Villager v && v.getPersistentData().getInt("realm_frontier_market")>0){
            WorldStore book=WorldStore.get(level.getServer());
            for(Town t:book.sim.towns)if(v.getUUID().equals(t.merchant)){
                t.merchant=null;book.setDirty();break;
            }
        }
    }
    static void follow(ServerLevel level,ServerPlayer p,WorldLedger a){
        Town capital=WarRules.seat(a,p.getUUID(),true);
        if(capital==null)return;
        Squad squad=a.squads.get(capital.owner);
        if(squad==null)return;
        if(capital.owns(p.getUUID())&&capital.marshal!=null&&level.getPlayerByUUID(capital.marshal)!=null
            &&WarRules.seat(a,capital.marshal,true)==capital)return;
        for(Town t:a.towns)if(t.siegeLeader!=null&&WarRules.seat(a,t.siegeLeader,true)==capital)return;
        int i=0;
        for(UUID id:squad.troops)if(level.getEntity(id) instanceof IronGolem golem && golem.isAlive()){
            double distance=golem.distanceToSqr(p);
            if(squad.supplies<=0||!squad.follow){if(golem.getTarget()==null)golem.getNavigation().stop();continue;}
            if(distance>20&&distance<4096&&golem.getTarget()==null){
                golem.getNavigation().moveTo(p.getX()+(i%2==0?-2:2),p.getY(),p.getZ()+2+i/2,1.25);
            }
            i++;
        }
    }
    private static List<IronGolem> nearby(ServerPlayer p,Squad squad) {
        if(squad==null)return List.of();
        return squad.troops.stream().map(id->p.serverLevel().getEntity(id))
            .filter(IronGolem.class::isInstance).map(IronGolem.class::cast)
            .filter(g->g.isAlive()&&g.distanceToSqr(p)<=18*18).toList();
    }
    private static void muster(ServerPlayer p,Town t){
        if(!t.owns(p.getUUID())) return;
        WorldLedger a=sim(p);
        Squad squad=a.squads.get(p.getUUID());
        if(squad!=null && squad.troops.size()>=6){say(p,"六名铁卫已满编。");return;}
        if(count(p,Items.IRON_INGOT)<16||count(p,Items.BREAD)<4){say(p,"需要 16 铁锭及 4 面包。");return;}
        IronGolem guard=EntityType.IRON_GOLEM.create(p.serverLevel());
        if(guard==null)return;
        BlockPos at=null;
        for(BlockPos pos:BlockPos.betweenClosed(p.blockPosition().offset(-3,0,-3),p.blockPosition().offset(3,0,3))){
            if(pos.distSqr(p.blockPosition())<4||!Siege.clear(p.serverLevel(),p,pos)||!p.serverLevel().getBlockState(pos.below()).isSolidRender(p.serverLevel(),pos.below())) continue;
            guard.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
            if(p.serverLevel().noCollision(guard)&&p.serverLevel().getEntities(guard,guard.getBoundingBox()).isEmpty()){at=pos.immutable();break;}
        }
        if(at==null){say(p,"附近没有铁卫可立足的空地。");return;}
        guard.setPlayerCreated(true);guard.setPersistenceRequired();
        guard.getPersistentData().putUUID("FrontierLeader",p.getUUID());
        guard.setCustomName(Component.literal(t.name+" · 铁卫"));
        if(!p.serverLevel().addFreshEntity(guard))return;
        consume(p,Items.IRON_INGOT,16);consume(p,Items.BREAD,4);
        if(squad==null){squad=new Squad();squad.home=t.id;squad.commander=p.getUUID();a.squads.put(p.getUUID(),squad);}
        squad.troops.add(guard.getUUID());squad.supplies+=8;
        t.note(a.step,"组建一名远征铁卫。");
    }
    static void menu(ServerPlayer p){
        Panel.open(p,"远征军 · 粮秣与战况",(q,u)->{
            back(u);
            Banners.invite(q,u);
            var a=sim(q);
            Town home=WarRules.seat(a,q.getUUID(),true);
            if(home==null){u.info(Items.OAK_SIGN,"先登记首府","登记商贸领后即可组建远征军。");return;}
            Squad squad=a.squads.get(home.owner);
            u.info(Items.GOLDEN_HELMET,home.name+" · "+(home.owns(q.getUUID())?"领主":"统帅"),
                "统帅在主世界时优先领队。领主在首府招募，统帅可领军、补给、围城和接管。任免见邦交页。");
            Town t=a.nearest(q.getBlockX(),q.getBlockZ());
            if(near(q,t)&&t.owns(q.getUUID())){
                local(u,Items.IRON_BLOCK,"组建铁卫","16 铁锭、4 面包，随军口粮 +8。可在地面跟随并对抗怪物。",t,s->muster(s,t));
                local(u,Items.SHIELD,"增派守军 · "+t.guards,"招募一名城库劳工。消耗城库 1 刀坯及 4 小麦，至少保留一名劳工。",t,s->{
                    if(!t.owns(s.getUUID())||t.people<2||t.units(Goods.WHEAT)<4||t.units(Goods.BLADE)<1){say(s,"城内劳工或储备不足。");return;}
                    t.people--;t.guards++;t.add(Goods.WHEAT,-4);t.add(Goods.BLADE,-1);
                });
                if(t.prisoners>0)local(u,Items.WHITE_BANNER,"释放战俘 · "+t.prisoners,"由城主释放一名，转为自由产业人口。",t,s->{
                    if(t.owns(s.getUUID())&&t.prisoners>0){t.prisoners--;t.people++;}
                });
            }
            if(squad==null||squad.troops.isEmpty()){
                u.add(Items.COMPASS,"返回首府整军",bearing(q,home),s->navigate(s,home));return;
            }
            var troops=Siege.force(q,squad);
            u.info(Items.IRON_SWORD,"铁卫 "+troops.size()+" 到阵 / "+squad.troops.size()+" 在册",
                "每四班每人消耗 1 粮，断粮无法行军或攻城。18 格内计入战斗。铁卫不会传送，穿越障碍须亲自开路。");
            u.add(Items.BREAD,"补给 · 现有 "+squad.supplies,"交 1 面包，补 4 粮。",s->{
                if(WarRules.seat(sim(s),s.getUUID(),true)==home&&squad.supplies<=508&&consume(s,Items.BREAD,1)){squad.supplies+=4;dirty(s);}
            });
            u.add(Items.LEAD,squad.follow?"原地驻防":"跟随主将","已加载的铁卫在 64 格内接令。",s->{
                if(WarRules.seat(sim(s),s.getUUID(),true)==home){squad.follow=!squad.follow;dirty(s);}
            });
            u.add(Items.FILLED_MAP,"选择行军目标","接近独立敌城后回本页发起攻城。",s->atlas(s,0));
            if(near(q,t)&&WarRules.attackable(a,home,t,q.getUUID())){
                if(WarFront.engaged(a,t))u.info(Items.RED_BANNER,"边军正在交锋","此地的战役尚未结束，暂不能围城。");
                else if(t.siegeLeader==null)u.add(Items.CROSSBOW,"进攻 "+t.name+" · 守军 "+t.guards,
                    "广场18格内发起，铁卫每名2粮，另留1粮接管。在场用锻刀、引气箭命中有加成。",s->Siege.start(s,home,t,squad));
                else if(q.getUUID().equals(t.siegeLeader)){
                    u.add(Items.WHITE_BANNER,"接管 "+t.name+" · 守军 "+t.guards,
                        "仍有守军时须据守20秒且占人数优势。限时剩 "+Math.max(0,t.siegeUntil-q.serverLevel().getGameTime())+" 刻。支付1粮。",
                        s->Siege.take(s,t));
                }else u.info(Items.SHIELD,"已被围攻","领主与统帅可协同破阵，接管须由发起者办理。");
            }
            for(IronGolem golem:troops)u.info(Items.IRON_INGOT,"铁卫 · 生命 "+(int)golem.getHealth(),"用铁锭在实景中维修。");
            for(String line:home.news)u.info(Items.FEATHER,"军政简报",line);
        });
    }
}
