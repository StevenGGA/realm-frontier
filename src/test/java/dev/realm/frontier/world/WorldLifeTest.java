package dev.realm.frontier.world;

import java.util.*;
import java.nio.charset.StandardCharsets;
import com.google.gson.JsonParser;
import static dev.realm.frontier.world.WorldLedger.*;

/** Pure ledger tests. No game process, UI, save folder or network. */
public final class WorldLifeTest {
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    private static WorldLedger copy(WorldLedger a){return LedgerCodec.decode(LedgerCodec.encode(a));}
    private static boolean equalState(WorldLedger a,WorldLedger b){
        return JsonParser.parseString(new String(LedgerCodec.encode(a),StandardCharsets.UTF_8))
            .equals(JsonParser.parseString(new String(LedgerCodec.encode(b),StandardCharsets.UTF_8)));
    }
    private static int coins(WorldLedger a){
        return a.towns.stream().mapToInt(t->t.treasury).sum()+a.orders.stream().mapToInt(o->o.escrow).sum();
    }
    private static int grain(WorldLedger a){
        return a.towns.stream().mapToInt(t->t.units(Goods.WHEAT)).sum()
            +a.orders.stream().filter(o->o.good==Goods.WHEAT).mapToInt(o->o.cargo).sum();
    }
    private static void shift(WorldLedger a,int count){
        for(int i=0;i<count;i++)a.advance((a.step+1)*PERIOD);
    }
    private static WorldLedger pair(){
        WorldLedger a=new WorldLedger();
        for(int i=0;i<6;i++){
            Town t=a.make("Test"+i,i*100,0,i,null);
            Arrays.fill(t.stock,16);
            t.treasury=100;
            t.autoTrade=i<2;
        }
        a.towns.get(1).stock[0]=2;
        shift(a,2);
        check(a.orders.size()==1,"Only one real shortage");
        return a;
    }
    private static Dock dock(WorldLedger a,UUID who,int town,int mode){
        Dock d=new Dock();d.mode=mode;d.town=town;d.operator=who;
        d.seal=new UUID(100,town);
        a.docks.put(d.key(),d);return d;
    }
    private static void transport(){
        UUID me=new UUID(3,1),other=new UUID(3,2),cart=new UUID(3,3),boat=new UUID(3,4);
        WorldLedger a=pair();
        Dock railA=dock(a,me,0,1),railB=dock(a,me,1,1),portB=dock(a,me,1,2),portC=dock(a,me,2,2);
        check(!a.route(railA,portC)&&!a.route(portB,portB),"Station type and self route");
        check(!a.mayBook(other,cart,railA,railB),"Private freight");
        int[] stock={-1,7,0},train={0,0,0},warehouse={-1,64,-1},ship={0,0,0};
        check(move(stock,train,7),"Physical load slots");
        Manifest m=a.issue(me,cart,railA,railB,Goods.IRON,7);
        check(!a.mayBook(me,cart,railA,railB),"Cannot double-book an active vehicle");
        check(!a.closeManifest(m,me,railA,7)&&!a.closeManifest(m,other,railB,7),"Wrong terminal / operator");
        check(!move(train,warehouse,7)&&train[0]==7,"Full barrel leaves train intact");
        check(!a.closeManifest(m,me,railB,6),"Missing cargo");
        a.orderPolicy(a.towns.get(0),a.towns.get(1),WAR);
        check(!a.cleared(m)&&!a.closeManifest(m,me,railB,7),"War refuses unloaded receipt");
        a=copy(a);m=a.dispatch.get(cart);
        railB=a.dock(me,1,1);portB=a.dock(me,1,2);portC=a.dock(me,2,2);
        check(m.count==7&&!a.cleared(m),"Interrupted cargo metadata survives save");
        a.orderPolicy(a.towns.get(0),a.towns.get(1),NEUTRAL);
        warehouse[1]=0;
        check(a.cleared(m)&&move(train,warehouse,7)&&a.closeManifest(m,me,railB,7),"Train to warehouse");
        check(!a.closeManifest(m,me,railB,7)&&!move(train,warehouse,7),"Duplicate rejected");
        check(!a.route(portB,portC),"Closed city blocks dispatch");
        a.towns.get(2).autoTrade=true;
        check(move(warehouse,ship,7),"Warehouse to ship");
        m=a.issue(me,boat,portB,portC,Goods.IRON,7);
        a.towns.get(2).berth=false;
        check(!a.cleared(m),"Port closure");
        a.towns.get(2).berth=true;
        portC.seal=new UUID(1234,0);
        check(!a.cleared(m),"Replaced barrel");
        portC.seal=m.destinationSeal;
        int[] finalBin={64,1,0};
        check(a.cleared(m)&&move(ship,finalBin,7)&&a.closeManifest(m,me,portC,7),"Ship arrives");
        check(finalBin[1]==8&&stock[1]+train[0]+warehouse[1]+ship[0]==0&&copy(a).dispatch.isEmpty(),"Single final receipt");
    }
    static boolean move(int[] src,int[] dst,int n){
        Transfer plan=Transfer.plan(n,64,src.length,dst.length,i->src[i],i->dst[i]);
        if(plan==null)return false;
        int before=Arrays.stream(src).sum()+Arrays.stream(dst).sum();
        src[plan.source()]=plan.remaining();dst[plan.target()]=plan.received();
        check(Arrays.stream(src).sum()+Arrays.stream(dst).sum()==before,"Conserve moved stacks");return true;
    }
    private static void mines(){
        UUID owner=new UUID(4,10),deputy=new UUID(5,10);
        for(Goods product:new Goods[]{Goods.IRON,Goods.COAL}){
            WorldLedger a=WorldLedger.fresh(87,0,0,0);
            Town seat=a.make("capital",900,900,0,owner);
            for(Town t:a.towns)t.autoTrade=false;
            int site=product.ordinal();
            Town t=a.towns.get(site);
            a.take(seat,t,0);
            t.people=5;t.ore=2;t.steward=deputy;
            int units=t.units(product);
            check(t.deposit()==product&&t.type==site,"original regional mine");
            check(t.changeIndustry(owner,site,0),"leave mine");
            shift(a,1);
            check(t.ore==2&&t.units(product)==units,"suspended mine produced goods");
            // No new save field is needed, including for a previously converted mining town.
            a=copy(a);t=a.towns.get(site);
            check(!t.changeIndustry(deputy,0,site)&&!t.changeIndustry(owner,0,3-site),"cannot delegate or swap mineral");
            check(t.changeIndustry(owner,0,3)&&!t.changeIndustry(owner,0,site),"reject stale governance page");
            check(t.changeIndustry(owner,3,site)&&t.ore==2&&t.units(product)==units,"restore without a grant");
            shift(a,1);
            check(t.ore==1&&t.units(product)==units+1,"one ore per product");
            check(t.changeIndustry(owner,site,0)&&t.changeIndustry(owner,0,site),"resume remaining reserve");
            shift(a,2);
            check(t.ore==0&&t.units(product)==units+2,"no production after exhaustion");
            check(t.changeIndustry(owner,site,0)&&!t.changeIndustry(owner,0,site),"cannot reset exhausted mine");
            check(t.changeIndustry(owner,0,3)&&t.changeIndustry(owner,3,4)&&t.changeIndustry(owner,4,5)
                &&t.changeIndustry(owner,5,0),"ordinary industry cycle");
            for(Town other:a.towns){
                if(other.id==1||other.id==2)continue;
                if(other.owner==null)a.take(a.towns.get(seat.id),other,0);
                check(other.deposit()==null&&!other.changeIndustry(owner,other.type,site),"mine outside native region "+other.id);
            }
        }
    }
    public static void main(String[] args){
        mines();
        transport();
        UUID alice=new UUID(1,2),bob=new UUID(2,3);
        WorldLedger a=pair();
        Order o=a.orders.getFirst();
        int rate=o.rate;
        check(coins(a)==600&&o.left==6&&o.escrow==rate*6,"Funded on publication");
        check(a.claim(o,alice)&&!a.claim(o,bob),"Exclusive");
        check(a.deliver(o,bob,1)==0&&a.deliver(o,alice,7)==0,"Wrong person or count");
        check(a.deliver(o,alice,2)==2*rate&&coins(a)+2*rate==600,"Partial delivery");
        a=copy(a);o=a.orders.getFirst();
        check(o.left==4&&o.escrow==4*rate&&alice.equals(o.carrier),"Partial survives codec");
        check(a.deliver(o,alice,4)==4*rate&&a.deliver(o,alice,4)==0,"Pay only once");
        check(a.towns.get(1).units(Goods.WHEAT)==8&&coins(a)+rate*6==600,"Final account");
        a=pair();o=a.orders.getFirst();
        check(a.claim(o,bob),"Claim");
        a.towns.get(1).autoTrade=false;
        shift(a,1);check(a.orders.isEmpty()&&coins(a)==600,"Escrow refund");
        a=pair();
        int initial=grain(a);
        shift(a,7);
        o=a.orders.getFirst();
        check(o.cargo==6&&o.payment==o.escrow&&grain(a)==initial,"Depart exactly once");
        a.orderPolicy(a.towns.get(0),a.towns.get(1),WAR);
        shift(a,8);a=copy(a);
        check(a.orders.getFirst().moving()&&grain(a)==initial&&coins(a)==600,"War retains cargo and money");
        a.orderPolicy(a.towns.get(0),a.towns.get(1),NEUTRAL);shift(a,6);
        check(a.orders.isEmpty()&&grain(a)==initial&&coins(a)==600,"Resume delivery");
        check(a.towns.get(1).units(Goods.WHEAT)==8,"No duplicate receipt");
        a=copy(a);shift(a,4);
        check(a.orders.isEmpty()&&grain(a)==initial&&coins(a)==600,"Idempotent reload");
        Town t0=a.towns.get(0),t1=a.towns.get(1),t2=a.towns.get(2);
        t1.transit=false;
        check(!a.open(t0,t2),"Third-party transit");
        t1.transit=true;
        check(a.open(t0,t2),"Pass restored");
        t1.guards=2;t1.people=14;int before=t1.treasury;
        a.take(t0,t1,1);
        check(t1.guards==1&&t1.prisoners==2&&t1.people==14&&t1.treasury==before,"Capture continuity");
        a.orderPolicy(t0,t2,WAR);
        check(a.open(t0,t1)&&!a.open(t0,t2),"Domestic route survives");
        a.report(t0,t1,alice);t1.people=17;
        a=copy(a);shift(a,10);
        check(a.inbox.get(alice).size()==1&&a.inbox.get(alice).getFirst().contains("人口 14"),"Dated mail snapshot");
        WorldLedger one=WorldLedger.fresh(12871L,20,30,0);
        WorldLedger two=WorldLedger.fresh(12871L,20,30,0);
        check(!one.orders.isEmpty()&&Arrays.equals(LedgerCodec.encode(one),LedgerCodec.encode(two)),"Seed determinism");
        int wealth=coins(one);
        for(int i=0;i<480;i++){
            shift(one,1);shift(two,1);if(i%40==0)two=copy(two);
            check(coins(one)==wealth&&coins(two)==wealth,"No money creation");
            check(equalState(one,two),"Reload divergence on shift "+i);
        }
        one.advance(one.step*PERIOD);check(one.step==480,"No repeated tick");
        one.towns.get(0).stock[0]=-1;
        boolean rejected=false;
        try{copy(one);}catch(IllegalArgumentException expected){rejected=true;}
        check(rejected,"Reject corrupt cargo");
        System.out.println("WorldLifeTest OK: slot transfer, cart/port manifests, escrow, supply, diplomacy, interrupted delivery, conquest, dated mail, 480 deterministic shifts");
    }
}
