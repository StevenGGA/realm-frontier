package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import static dev.realm.frontier.world.WarFront.*;
import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gson.JsonParser;
import java.util.UUID;

/** Pure simulation and player-input checks. No game, registry or server fixture. */
public final class BannerWarTest {
    private static final UUID LORD=new UUID(1,11), OTHER=new UUID(2,22);
    private static int tests;
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        tests++;
    }
    public static void main(String[] args) {
        personal();
        treasury();
        conquest();
        repeat();
        check(raid(true)<raid(false),"the lord on site protects real troops");
        System.out.println("BannerWarTest OK "+tests+" cases");
    }
    private static WorldLedger ledger() {
        WorldLedger a=WorldLedger.fresh(117,0,0,0);
        Town h=a.make("云州",0,0,0,LORD);
        h.add(Goods.WHEAT,1000);
        h.add(Goods.IRON,200);
        h.add(Goods.BLADE,5);
        return a;
    }
    private static WorldLedger roundTrip(WorldLedger a) {
        return LedgerCodec.decode(LedgerCodec.encode(a));
    }
    private static void invalid(WorldLedger a, String reason) {
        try {roundTrip(a);throw new AssertionError(reason);}
        catch (IllegalArgumentException expected) {tests++;}
    }
    private static void next(WorldLedger a) {
        a.advance((a.step+1)*PERIOD);
        validate(a);
    }
    private static void personal() {
        WorldLedger a=WorldLedger.fresh(9,0,0,0);
        var old=JsonParser.parseString(new String(LedgerCodec.encode(a),UTF_8)).getAsJsonObject();
        old.remove("fronts");
        a=LedgerCodec.decode(old.toString().getBytes(UTF_8));
        check(a.fronts.isEmpty(),"old worlds must load");
        check(!seal(a,LORD,-1)&&!seal(a,LORD,6),"invalid town");
        for (int town=0;town<6;town++) {
            StarPath s=new StarPath(town,179f,null);
            check(s.battle==0 && s.round==-1 && !s.cleared(),"idle");
            for (int tick=0;tick<StarPath.LIMIT;tick++) {
                if (s.sample(0,0,s.crouch())) {
                    check(tick>=StarPath.PREP && s.phase()==StarPath.HOLD-1,"hold continuously");
                    check(!s.sample(0,0,s.crouch()),"one star per window");
                }
                check(s.advance()==(tick==StarPath.LIMIT-1),"award only on final tick");
            }
            check(s.wins==5 && s.cleared(),"track all five");
            check(seal(a,LORD,town)&&!seal(a,LORD,town),"one seal without founding city");
            check(view(a,LORD).stamps()==town+1 && view(a,LORD).ink==town+1,"first reward");
        }
        check(seal(a,OTHER,0)&&view(a,OTHER).stamps()==1,"independent players");
        a=roundTrip(a);
        check(view(a,LORD).stamps()==6 && view(a,LORD).ink==6 && !seal(a,LORD,0),"no reaward after reload");
        StarPath s=new StarPath(5,-90f,null);
        do {
            boolean interrupt=s.phase()%StarPath.HOLD==StarPath.HOLD-1;
            s.sample(interrupt?30:0,0,s.crouch());
        } while(!s.advance());
        check(!s.cleared()&&s.wins==0,"broken focus");
        for (int count:new int[]{2,3}) {
            StarPath border=new StarPath(2,90f,null);
            do {
                boolean correct=border.wave()<count;
                border.sample(0,0,correct==border.crouch());
            } while(!border.advance());
            check(border.wins==count && border.cleared()==(count==3),"three, not two");
        }
        view(a,LORD).ink++;
        invalid(a,"no unearned ink");
    }
    private static void treasury() {
        WorldLedger a=ledger();
        Town h=a.towns.get(6),t=a.towns.get(0);
        check(!hire(a,h,OTHER,1,false) && !hire(a,h,LORD,2,false),"owner and price");
        check(hire(a,h,LORD,1,false)&&h.units(Goods.IRON)==196&&h.units(Goods.WHEAT)==992,"iron retainer");
        check(hire(a,h,LORD,5,true)&&h.units(Goods.BLADE)==0&&h.units(Goods.WHEAT)==952,"industry retainer");
        check(!hire(a,h,LORD,5,true)&&h.units(Goods.WHEAT)==952,"no partial payment");
        check(!march(a,LORD,h,t,t.ruler,601,false,0)&&!march(a,LORD,h,t,"changed",100,false,0)
            &&!march(a,LORD,h,t,t.ruler,100,true,0),"stale or invalid attack");
        check(march(a,LORD,h,t,t.ruler,101,false,0)&&h.units(Goods.WHEAT)==950,"rations round up");
        WarFront f=view(a,LORD);
        long n=f.battle.number;
        check(f.reserve==499 && f.deployed()==101 && !march(a,LORD,h,t,t.ruler,50,false,0),"single deployment");
        check(!order(a,OTHER,n,0,1)&&!order(a,LORD,n,0,3)&&!withdraw(a,OTHER,n),"forged commands");
        check(withdraw(a,LORD,n)&&!withdraw(a,LORD,n)&&f.reserve==600&&f.ink==0
            &&h.units(Goods.WHEAT)==950,"recall exactly once");
        check(march(a,LORD,h,t,t.ruler,500,false,0)&&!withdraw(a,LORD,n),"old window");
        a.orderPolicy(h,t,EMBARGO);
        next(a);
        check(f.battle==null && f.reserve==600 && f.fallen==0 && !f.won(0),"invalidated relief");
        f.reserve++;
        invalid(a,"detect counterfeit unit");
    }
    private static void conquest() {
        WorldLedger a=ledger();
        Town h=a.towns.get(6),t=a.towns.get(0);
        Town peer=a.make("新城",700,700,1,OTHER);
        a.orderPolicy(h,peer,WAR);
        check(hire(a,h,LORD,5,false)&&!hire(a,peer,OTHER,1,false),"empty rival treasury");
        check(!march(a,LORD,h,peer,peer.ruler,100,true,0),"cannot invade another player");
        peer.add(Goods.IRON,4);peer.add(Goods.WHEAT,9);
        check(hire(a,peer,OTHER,1,false),"second army");
        a.orderPolicy(h,t,WAR);
        check(march(a,LORD,h,t,t.ruler,500,true,0),"invasion");
        check(!march(a,OTHER,peer,t,t.ruler,100,false,0),"one battle per site");
        Squad guards=new Squad();
        guards.commander=LORD;guards.supplies=3;guards.troops.add(UUID.randomUUID());
        a.squads.put(LORD,guards);
        check(!WarRules.begin(a,h,t,guards,LORD,1,10)&&guards.supplies==3,"physical siege lock");
        a.orderPolicy(h,t,NEUTRAL);
        next(a);
        check(!t.owns(LORD)&&view(a,LORD).reserve==500,"peace returns armies");
        a.orderPolicy(h,t,WAR);
        check(WarRules.begin(a,h,t,guards,LORD,1,20),"physical siege");
        check(!march(a,LORD,h,t,t.ruler,100,true,0),"physical siege blocks campaign");
        WarRules.end(t);
        next(a);
        check(march(a,LORD,h,t,t.ruler,500,true,0),"campaign after siege");
        int defenders=t.guards;
        for(int i=0;i<10;i++) next(a);
        WarFront f=view(a,LORD);
        check(t.owns(LORD)&&t.guards==0 && t.prisoners==defenders && t.succession==1,"peaceful surrender once");
        check(f.wins==1 && f.ink==1 && f.stamps()==0 && f.battle==null && f.won(0),"no personal seal on auto");
        check(guards.troops.size()==1 && f.fallen+f.reserve==500,"physical troops separate");
        check(!march(a,OTHER,peer,t,t.ruler,100,true,0),"cannot retake a player city");
    }
    private static void repeat() {
        WorldLedger a=ledger();
        Town h=a.towns.get(6);
        for (int i=0;i<6;i++) {
            check(hire(a,h,LORD,5,false),"fill rank");
            seal(a,LORD,i);
        }
        check(!hire(a,h,LORD,1,false) && production(a,h)==0,"cap, no civic reward for stars alone");
        for (int i=5;i>=-1;i--) {
            Town t=a.towns.get(Math.max(i,0));
            WarFront f=view(a,LORD);
            check(march(a,LORD,h,t,t.ruler,f.reserve,false,18) && f.battle.school==12,"dispatch");
            check(!hire(a,h,LORD,1,false)||f.reserve+f.deployed()<=MAX,"cap includes deployed");
            var b=f.battle;
            check(order(a,LORD,b.number,b.wave,b.danger()) && guide(a,LORD,t.id,b.number,b.wave),"counter and lead");
            while (a.step<b.next) next(a);
            check(f.battle==null && f.wins==6-i && f.ink==6+f.wins,"one reward for each victory");
            check(production(a,h)==Math.min(6,6-i)/3 && production(a,t)==0,"distinct sites and owner");
            check(t.owner==null && f.reserve+f.fallen==f.hired,"no annexation or losses outside ledger");
        }
        check(a.step<40 && roundTrip(a).fronts.get(LORD).rank().equals("六国共主"),"all honours persist");
        Town farm=a.make("南仓",900,0,0,LORD);
        farm.people=25;
        farm.tier=3;
        farm.add(Goods.WHEAT,4);
        next(a);
        int harvest=14-(a.step%4==0?4:0);
        check(farm.units(Goods.WHEAT)==harvest,"two new productive lines");
        farm.people=0;
        next(a);
        check(farm.units(Goods.WHEAT)==harvest,"no work without farmers");
    }
    private static long raid(boolean onSite) {
        WorldLedger a=ledger();
        Town h=a.towns.get(6),t=a.towns.get(0);
        check(hire(a,h,LORD,1,false)&&march(a,LORD,h,t,t.ruler,100,false,0),"first battle");
        var b=view(a,LORD).battle;
        long n=b.number;
        StarPath trial=new StarPath(t.id,0,b);
        check(trial.round==0 && trial.battle==n,"pin trial to battle");
        check(!guide(a,LORD,1,n,0)&&!guide(a,OTHER,0,n,0),"wrong place or person");
        if(onSite) check(guide(a,LORD,0,n,0)&&!guide(a,LORD,0,n,0),"one assist");
        a=roundTrip(a);
        WarFront f=view(a,LORD);
        check(f.battle.number==n && f.battle.guided==onSite && f.reserve==0,"active battle readback");
        long due=f.battle.next;
        while(a.step<due) next(a);
        check(f.battle.wave==1 && !f.battle.guided && f.lastReport==a.step,"next wave");
        check(!guide(a,LORD,0,n,0)&&!order(a,LORD,n,0,0),"no stale assists");
        for(int i=0;i<4;i++) next(a);
        check(f.battle==null&&f.wins==1&&f.ink==1&&f.reserve+f.fallen==100,"ordinary victory");
        return f.fallen;
    }
}
