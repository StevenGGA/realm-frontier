package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import java.util.*;

/** Only the first player-founded seat grants state-wide powers. Never delegate economic ownership. */
final class WarRules {
    private WarRules(){}
    static Town seat(WorldLedger a,UUID player,boolean military){
        if(player==null)return null;
        Town delegated=null;
        Set<UUID> seen=new HashSet<>();
        for(Town t:a.towns)if(t.id>=6&&t.owner!=null&&seen.add(t.owner)){
            if(t.owns(player))return t;
            if(player.equals(military?t.marshal:t.envoy))delegated=t;
        }
        return delegated;
    }
    static boolean appoint(WorldLedger a,Town seat,UUID owner,UUID candidate,boolean military){
        if(!seat.owns(owner)||seat(a,owner,true)!=seat)return false;
        if(candidate!=null&&(seat(a,candidate,true)!=null||seat(a,candidate,false)!=null))return false;
        if(military)seat.marshal=candidate;else seat.envoy=candidate;
        seat.note(a.step,(military?"统帅":"使节")+(candidate==null?"被撤职。":"获得任命。"));
        return true;
    }
    static boolean attackable(WorldLedger a,Town home,Town target,UUID leader){
        return home!=null&&seat(a,leader,true)==home&&target.id<6&&target.owner==null
            &&a.relation(home,target)==WAR;
    }
    static boolean active(WorldLedger a,Town target,long time){
        if(target.siegeLeader==null||time>=target.siegeUntil)return false;
        Town home=seat(a,target.siegeLeader,true);
        return attackable(a,home,target,target.siegeLeader)&&(target.ruler+"/"+home.ruler).equals(target.siegeRuler);
    }
    static boolean begin(WorldLedger a,Town home,Town t,Squad squad,UUID leader,int count,long time){
        if(!attackable(a,home,t,leader)||t.siegeLeader!=null||WarFront.engaged(a,t)||t.lastBattle>=a.step||
           squad==null||squad!=a.squads.get(home.owner)||!home.owns(squad.commander)||
           count<=0||count>squad.troops.size()||squad.supplies<count*2||
           a.towns.stream().anyMatch(other->other.siegeLeader!=null&&seat(a,other.siegeLeader,true)==home))return false;
        t.lastBattle=a.step;t.siegeLeader=leader;t.siegeRuler=t.ruler+"/"+home.ruler;t.siegeUntil=time+2400;
        squad.supplies-=count*2;
        t.note(a.step,"遭"+home.name+"围攻，守军集结。");
        home.note(a.step,"远征军进攻"+t.name+"，支出 "+count*2+" 军粮。");
        return true;
    }
    static boolean casualty(WorldLedger a,Town t,UUID id){
        if(!t.sentinels.remove(id)||t.guards<=0)return false;
        t.guards--;t.losses++;t.note(a.step,"守军阵亡一名，现存 "+t.guards+" 人。");
        return true;
    }
    static void end(Town t){
        t.sentinels.clear();t.siegeLeader=null;t.siegeRuler=null;t.siegeUntil=0;
    }
    static boolean occupy(WorldLedger a,Town t,UUID leader,int troops,long now){
        if(!leader.equals(t.siegeLeader)||!active(a,t,now)||troops<1||t.guards>=troops||
           t.guards!=t.sentinels.size()||t.guards>0&&now<t.siegeUntil-2000)return false;
        Town seat=seat(a,leader,true);
        Squad squad=a.squads.get(seat.owner);
        if(squad==null||troops>squad.troops.size()||squad.supplies<1)return false;
        squad.supplies--;
        a.take(seat,t,0);
        t.envoy=null;t.marshal=null;t.succession++;
        t.note(a.step,"新政权接收仓库与劳工，受降后在押 "+t.prisoners+" 人。");
        end(t);
        return true;
    }
    static int bonus(boolean knife,boolean magic){return magic?7:knife?4:0;}
}
