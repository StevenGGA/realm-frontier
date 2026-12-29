package mcc.live;

import java.util.*;

/** Standalone JDK test entrypoint. No player data, commands, mod events or registries. */
final class ArtChecksTest {
    private static final UUID A=new UUID(0,1), B=new UUID(0,2), C=new UUID(0,3);
    private static int checks;
    private static void check(boolean condition,String name) {
        if (!condition) throw new AssertionError(name);
        checks++;
    }
    private static void near(double observed,double expected,String name) {
        check(Math.abs(observed-expected)<1e-8,name+" observed "+observed);
    }

    static void sword() {
        var trial=new ArtChecks.SwordTrial();
        Object strike=new Object();
        trial.attack(A,71,true);
        check(!trial.sweep(A,71,strike),"primary only");
        check(!trial.sweep(B,71,strike),"second target");
        check(!trial.sweep(B,71,strike),"duplicate");
        check(!trial.sweep(C,71,new Object()),"other source");
        check(trial.sweep(C,71,strike),"native primary plus two swept");
        check(!trial.sweep(C,71,strike),"no replay");
        trial.attack(A,72,false);
        for (var id:List.of(A,B,C)) check(!trial.sweep(id,72,strike),"non-sweep");
        trial.attack(A,73,true);
        trial.sweep(A,73,strike);
        trial.sweep(B,73,strike);
        trial.attack(C,73,true);
        check(!trial.sweep(C,73,strike),"same tick independent strike");
        trial.sweep(A,73,strike);
        check(!trial.sweep(B,74,strike),"later tick");
        trial.block(A,200);
        check(!trial.counter(B,205),"wrong enemy");
        check(trial.counter(A,240),"40 tick inclusive");
        check(!trial.counter(A,240),"one block cannot earn two");
        trial.block(A,300);
        check(!trial.counter(A,341),"41 too late");
        trial.block(A,390);
        trial.block(B,391);
        check(trial.counter(A,392),"a second attacker cannot erase the first block");
        trial.expire(432);
        check(!trial.counter(B,432),"expired foe removed");
        int hits=0;
        for(long tick=500;tick<800;tick+=100) {
            trial.block(B,tick);
            if (trial.counter(B,tick+1)) hits++;
            if (trial.counter(B,tick+5)) hits++;
        }
        check(hits==3,"three real blocks");
    }

    static void parts() {
        var ids=List.of("create:precision_mechanism","create:brass_ingot","create:brass_ingot",
            "create:iron_sheet","minecraft:diamond","minecraft:redstone_block","minecraft:diamond");
        var counts=List.of(4,3,14,16,2,2,5);
        var plan=ArtChecks.coreCost(ids,counts,6);
        check(plan.equals(Map.of(0,4,1,3,2,13,3,16,5,2,6,1)),"exact split debit and held diamond");
        check(counts.get(6)==5,"no eager mutation");
        var spent=new ArrayList<>(counts);
        plan.forEach((i,n)->spent.set(i,spent.get(i)-n));
        check(ArtChecks.coreCost(ids,spent,6).isEmpty(),"no replay with spent stock");
        for (int index:List.of(0,1,2,3,5,6)) {
            var missing=new ArrayList<>(counts);
            missing.set(index,0);
            check(ArtChecks.coreCost(ids,missing,6).isEmpty(),"insufficient ingredient "+index);
        }
        check(ArtChecks.coreCost(ids,counts,0).isEmpty(),"wrong held item");
        var wrong=new ArrayList<>(ids);
        wrong.set(3,"minecraft:iron_ingot");
        check(ArtChecks.coreCost(wrong,counts,6).isEmpty(),"ingots are not sheets");
    }

    static void battery(boolean shoulders) {
        var battery=new ArtChecks.Battery();
        Map<UUID,Double> totals=new HashMap<>();
        Map<UUID,Long> times=new HashMap<>();
        int shots=shoulders?10:20;
        for (long t=0;t<=160;t++) {
            if (t%8==0 && t/8<shots) {
                boolean cannon=shoulders && t/8%5==4;
                check(battery.fire(t,cannon),"legal firing interval");
                check(!battery.fire(t,false),"no same tick extra fire");
                battery.target(A,cannon);
                if(cannon) battery.target(B,true);
            }
            long now=t;
            battery.drain(now,(id,scale,finisher)->{
                check(!times.containsKey(id)||now-times.get(id)>=10,"preserve global immunity");
                if(!shoulders) check(!finisher,"merged guns must not trigger finishers");
                times.put(id,now);
                totals.merge(id,scale,Double::sum);
                return true;
            });
        }
        check(battery.empty(),"all packets delivered by end");
        check(battery.power()==0 && !battery.fire(161,false),"power exhausted");
        near(10*totals.get(A),shoulders?192:160,"U=10 same target");
        if(shoulders) near(10*totals.get(B),80,"marks isolated by victim");
    }

    static void impacts() {
        for(int art:List.of(2,3,5)){
            int duration=art==3?48:160;
            near(ArtChecks.reduction(art,duration-1,false),art==2?.35:art==3?.60:.25,"last protected tick");
            near(ArtChecks.reduction(art,duration,false),0,"damage queue cannot prolong protection");
            near(ArtChecks.reduction(art,1,true),0,"end command stops protection");
        }
        near(1+ArtChecks.castingBonus(1)-.8,.84,"default casting movement becomes 84%");
        near(1.4*(1+ArtChecks.castingBonus(1.4))-.8,.92,"existing casting movement bonus");
        near(ArtChecks.castingBonus(1.8),0,"already free movement");
        near(ArtChecks.castingBonus(2.2),0,"never reduce equipment bonus");
        near(ArtChecks.castingBonus(0),0,"no division by zero");
        var b=new ArtChecks.Battery();
        b.target(A,false);
        b.drain(0,(id,scale,end)->false);
        b.target(A,true);
        b.drain(10,(id,scale,end)->{ near(scale,4,"blocked gun leaves no mark");return true; });
        b.target(A,false);
        b.drain(20,(id,scale,end)->true);
        b.target(A,true);
        b.drain(30,(id,scale,end)->false);
        b.target(A,true);
        b.drain(40,(id,scale,end)->{ near(scale,4.6,"blocked cannon keeps mark");return true; });
        b.target(A,false);
        b.target(A,true);
        b.drain(50,(id,scale,end)->{ check(end,"gun before cannon");near(scale,5.4,"ordered impact");return true; });
        var streak=new ArtChecks.SummonStreak();
        for(int i=0;i<=120;i++){
            check(streak.hit(i)==(i==60||i==120),"summon time "+i);
            check(!streak.hit(i),"same tick summons share streak");
        }
        check(!streak.hit(170)&&!streak.hit(200)&&streak.hit(230),"restart streak after gap");
        for(int mana=0;mana<=3;mana++)for(int shots=0;shots<=12;shots++){
            int layers=Math.min(3,mana+shots/4);
            near(20+10*ArtChecks.abyssEnd(true,true,mana,shots),70+5*layers,"full inside");
            near(10*ArtChecks.abyssEnd(false,true,mana,shots),40+5*layers,"early inside");
            near(20+10*ArtChecks.abyssEnd(true,false,mana,shots),30,"third pulse outer ring");
            near(ArtChecks.abyssEnd(false,false,mana,shots),0,"early outside");
        }
    }
    public static void main(String[] args) {
        sword(); parts(); battery(false); battery(true); impacts();
        System.out.println("PASS E live offline assertions: "+checks);
    }
}
