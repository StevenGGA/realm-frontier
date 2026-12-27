package dev.realm.frontier.world;

import java.util.*;
import static dev.realm.frontier.world.WorldLedger.*;

public final class WarTest {
    private static int tests;
    private static void check(boolean condition,String context){
        if(!condition)throw new AssertionError(context);
        tests++;
    }
    public static void main(String[] args){
        WorldLedger a=WorldLedger.fresh(90,0,0,0);
        UUID owner=UUID.randomUUID(),other=UUID.randomUUID(),general=UUID.randomUUID(),diplomat=UUID.randomUUID();
        Town h=a.make("capital",0,0,0,owner), t=a.towns.get(0), peer=a.make("other",1000,1000,0,other);
        check(!WarRules.appoint(a,h,other,general,true),"stranger");
        check(!WarRules.appoint(a,h,owner,other,true),"foreign owner");
        check(WarRules.appoint(a,h,owner,general,true)&&WarRules.appoint(a,h,owner,diplomat,false),"distinct grants");
        check(!WarRules.appoint(a,peer,other,general,false),"conflicting appointment");
        check(WarRules.seat(a,diplomat,false)==h&&WarRules.seat(a,general,true)==h,"roles");
        check(WarRules.seat(a,diplomat,true)==null&&WarRules.seat(a,general,false)==null,"no leaked powers");
        check(!h.governs(general)&&!h.governs(diplomat),"no economic powers");
        a.orderPolicy(h,peer,WAR);
        check(!WarRules.attackable(a,h,peer,general),"player city protected even at war");
        a.orderPolicy(h,t,EMBARGO);
        check(!WarRules.attackable(a,h,t,general),"embargo is not war");
        a.orderPolicy(h,t,WAR);
        check(!WarRules.attackable(a,h,t,diplomat)&&WarRules.attackable(a,h,t,general),"war authority");
        Squad s=new Squad();s.commander=owner;s.home=h.id;s.supplies=3;
        s.troops.add(UUID.randomUUID());s.troops.add(UUID.randomUUID());a.squads.put(owner,s);
        check(!WarRules.begin(a,h,t,s,general,2,10)&&s.supplies==3&&t.siegeLeader==null,"ration denial");
        s.supplies=15;
        check(!WarRules.begin(a,h,t,s,general,3,10),"no imaginary troops");
        check(WarRules.begin(a,h,t,s,general,2,10)&&s.supplies==11,"pay exactly once");
        check(!WarRules.begin(a,h,t,s,general,2,10)&&s.supplies==11,"double order");
        check(!WarRules.active(a,t,2410),"expiry boundary");
        var stored=LedgerCodec.decode(LedgerCodec.encode(a));
        check(WarRules.active(stored,stored.towns.get(0),11),"live siege survives codec");
        a.orderPolicy(h,t,NEUTRAL);
        check(!WarRules.active(a,t,11),"truce stops combat");
        a.orderPolicy(h,t,WAR);
        check(WarRules.appoint(a,h,owner,null,true)&&!WarRules.active(a,t,11),"role revocation");
        WarRules.end(t);
        check(!WarRules.begin(a,h,t,s,owner,2,20),"cooldown");
        a.step++;
        t.guards=2;
        check(WarRules.begin(a,h,t,s,owner,2,610),"new siege");
        UUID g1=UUID.randomUUID(),g2=UUID.randomUUID();
        t.sentinels.add(g1);t.sentinels.add(g2);
        check(!WarRules.occupy(a,t,owner,2,1100),"equal forces");
        check(WarRules.casualty(a,t,g1)&&!WarRules.casualty(a,t,g1)&&t.losses==1&&t.guards==1,"exactly once casualty");
        check(!WarRules.occupy(a,t,owner,2,1009),"hold before surrender");
        check(!WarRules.occupy(a,t,diplomat,2,1010),"only issuer");
        t.steward=other;
        int[] stock=t.stock.clone();int people=t.people,money=t.treasury;
        check(WarRules.occupy(a,t,owner,2,1010)&&s.supplies==6,"handover cost");
        check(t.owns(owner)&&t.ruler.equals(h.ruler)&&t.steward==null&&t.siegeLeader==null,"jurisdiction");
        check(t.prisoners==1&&t.guards==0&&t.sentinels.isEmpty()&&t.succession==1,"surrender and succession");
        check(Arrays.equals(stock,t.stock)&&people==t.people&&money==t.treasury,"economic continuity");
        check(!WarRules.occupy(a,t,owner,2,1011)&&s.supplies==6,"no repeat capture");
        check(WarRules.bonus(false,false)==0&&WarRules.bonus(true,false)==4&&WarRules.bonus(false,true)==7,"weapon impacts");
        System.out.println("WarTest OK "+tests+" cases");
    }
}
