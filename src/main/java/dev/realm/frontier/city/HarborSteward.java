package dev.realm.frontier.city;

import dev.realm.frontier.fleet.Hulls;
import dev.realm.frontier.fleet.ShipClass;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;

/** A designated district wharf gets one starter vessel. The normal order book owns
 * all progress, debit, survey, placement, pause, cancellation and launch actions. */
final class HarborSteward {
    private HarborSteward(){}
    private static final String STARTER="lu_ying";

    static BlockPos gate(Town t,int tile){return t.spot(tile).above();}

    private static Plot wharf(Town t,int tile){
        if(t.stride!=17||!valid(tile))return null;
        Plot p=t.plots.get(tile);
        return p!=null&&p.zone==Zone.WHARF?p:null;
    }

    private static Hulls.Design design(Plot p){
        if(p.ship==null)return null;
        var d=Shipyard.find(p.ship.id);
        return p.ship.matches(d)?d:null;
    }

    /** Cost of the next production batch, including every component and water bucket.
     * The caller may stock the missing amounts. Only the construction transaction spends them. */
    static Map<Item,Integer> needed(Town t,int tile){
        var p=wharf(t,tile);
        if(p==null||!p.built||p.upgrading||p.detached||p.dock==null||p.dock.invalid
                ||p.dock.paused||!p.dock.lost.isEmpty())return Map.of();
        if(Dock.pending(p))return Dock.needed(p);
        var o=p.ship;
        if(o==null||o.manual||o.paused||o.pendingSurvey()||!Shipyard.accepts(p,o.id))return Map.of();
        var d=design(p);
        return d==null?Map.of():Shipyard.batch(Shipyard.layout(d).cells(),o).cost();
    }

    /** Completion in the registered order. verify() additionally checks actual blocks. */
    static boolean complete(Town t,int tile){
        var p=wharf(t,tile);
        if(p==null||p.dock==null||p.detached||Dock.pending(p)||!p.dock.lost.isEmpty()
                ||p.ship==null||!Shipyard.accepts(p,p.ship.id))return false;
        var d=design(p);
        return d!=null&&p.ship.done==Shipyard.layout(d).cells().size();
    }

    static String status(Town t,int tile){
        var p=wharf(t,tile);
        if(p==null)return "请先指定临水船厂";
        if(p.pending())return "岸厂施工中 · 目标 "+(p.stage+1)+" 级";
        if(p.detached)return "栈桥已解除托管";
        var j=p.dock;
        if(j==null)return "待检查泊位";
        if(!j.lost.isEmpty())return "栈桥有改动，请修复后确认";
        if(Dock.pending(p))return Dock.progress(p)+j.note;
        String pier=j.stage+" 级船坞已建成";
        if(p.ship==null)return pier+(j.stage<3?" · 可扩建岸厂":j.ordered?" · 空闲，等待下一单":" · 待派首船");
        var o=p.ship;
        var d=design(p);
        if(d==null)return "船图已变更，请检查工单";
        int size=Shipyard.layout(d).cells().size();
        String state=o.done==size?"已完工，待领主组装下水":o.paused?"暂停":o.manual?"领主值守":
            o.pendingSurvey()?"勘测 "+o.scanned+" 列":"营造工施工";
        return d.title()+" · "+state+" · "+o.done+"/"+size+(o.note.isBlank()?"":" · "+o.note);
    }

    private static String site(ServerLevel w,Town t,int tile,Plot p){
        if(!w.getServer().isSameThread())return "等待主线程";
        if(p==null||p.pending())return "等待岸厂完工";
        if(p.detached)return "已解除托管，请在船厂重新委托";
        if(Shipyard.owner(w,t)==null)return "请领主在主世界上线并加载镇仓";
        var c=t.spot(tile);
        if(!w.hasChunksAt(c.offset(-11,-2,-11),c.offset(11,15,11)))return "请加载岸厂与泊位";
        return null;
    }

    /** Server-side delegation after district authorization. Null means the resident
     * order was accepted. The previous hull must be launched or explicitly cancelled. */
    static String order(ServerLevel w,Town t,int tile,String id){
        var p=wharf(t,tile);
        String issue=site(w,t,tile,p);
        if(issue!=null)return issue;
        if(id==null||ShipClass.of(id)==null)return "未知船型";
        if(p.ship!=null)return "已有造船工单，请先完成或取消";
        if(p.dock==null||Dock.pending(p)||p.dock.paused||!p.dock.lost.isEmpty())return "请先完成并检查配套船坞";
        if(!Shipyard.accepts(p,id))return "船厂等级不足或正在扩建";
        return Shipyard.residentOrder(w,t,tile,id);
    }

    static String tick(ServerLevel w,Town t,Villager worker,int tile){
        var p=wharf(t,tile);
        String issue=site(w,t,tile,p);
        if(issue!=null)return issue;
        long now=w.getGameTime();
        var person=worker==null?null:t.people.get(worker.getUUID());
        if(person==null||person.job!=Job.BUILD||Residents.present(w,t,person)!=worker||worker.isBaby()
                ||worker.isPassenger()||worker.isSleeping()||person.sick||person.missed>0
                ||!adult(now,person.born)||!working(w.getDayTime(),person.night)||TownShops.busy(t,person))
            return "等待本镇在班营造工";
        if(p.dock==null){
            if(p.ship!=null)return status(t,tile);
            Dock.follow(w,t,tile,p);
            if(p.dock==null)return "检查泊位水面、水深和净空";
            TownBook.get(w.getServer()).setDirty();
        }
        var j=p.dock;
        if(j.invalid||j.paused||!j.lost.isEmpty())return status(t,tile);
        if(Dock.pending(p)){
            if(now>=person.nextWork&&now>=j.next){
                var part=DockPlan.of(j.stage,p.stage,p.quarterTurns,j.waterDrop).batch(j.done);
                issue=PierPlacement.shortage(Works.depot(w,t),part.take(),part.give());
                if(issue!=null)return Dock.progress(p)+issue;
                Dock.work(w,t,person,worker,now,tile);
            }
            return status(t,tile);
        }
        if(p.ship==null&&p.stage==3&&!j.ordered){
            issue=order(w,t,tile,STARTER);
            if(issue!=null)return issue;
        }
        var o=p.ship;
        if(o==null||o.manual||o.paused||o.next>now)return status(t,tile);
        if(o.pendingSurvey())Shipyard.tick(w,t,now,tile);
        else if(now>=person.nextWork){
            var d=design(p);
            if(d==null)return status(t,tile);
            var part=Shipyard.batch(Shipyard.layout(d).cells(),o);
            var depot=Works.depot(w,t);
            if(!Works.canAffordExact(depot,part))return d.title()+" · "+Works.shortageExact(depot,part);
            Shipyard.work(w,t,person,worker,now,tile);
        }
        return status(t,tile);
    }

    /** Explicit acceptance check only. Never scan a 55,000-block ship on the worker tick.
     * Kinetic equipment can legitimately change state while retaining its block type. */
    static String verify(ServerLevel w,Town t,int tile){
        if(!complete(t,tile))return status(t,tile);
        var p=wharf(t,tile);
        if(!Works.intact(w,t,tile,Zone.WHARF))return "岸厂未完整加载或已受损";
        var c=t.spot(tile);
        for(var cell:PierPlan.blocks(p.stage,p.quarterTurns,p.dock.waterDrop).entrySet()){
            var pos=c.offset(cell.getKey());
            if(!w.hasChunkAt(pos)||w.getBlockState(pos)!=cell.getValue())return "栈桥缺失或有改动 · "+pos.toShortString();
        }
        for(var cell:Shipyard.layout(design(p)).cells()){
            var pos=p.ship.origin.offset(cell.getKey());
            if(!w.hasChunkAt(pos)||!w.getBlockState(pos).is(cell.getValue().getBlock()))
                return "船体未加载或不符 · "+pos.toShortString();
        }
        return null;
    }
}
