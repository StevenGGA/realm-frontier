package dev.realm.frontier.world;

import java.util.*;
import static dev.realm.frontier.world.WorldLedger.*;

/**
 * Six pilgrimages and a standing army. Every mercenary belongs to exactly one of
 * reserve, deployed or fallen. Never materialize an abstract soldier as a mob,
 * deduct a town resident, or pay for a physical iron guard with these numbers.
 */
final class WarFront {
    static final int MAX = 3000, ALL = 63;
    static final String[] LANDS = {"禾川渡", "赤岭栈道", "墨谷隧口", "铜炉堰", "白河阵", "霜湾海门"};
    static final String[] FOES = {"奔骑", "盾墙", "弩阵"};
    static final String[] ORDERS = {"列盾", "迂回", "突击"};
    static final int[] HOST = {90, 220, 400, 700, 1100, 1600};
    static final int ROUNDS = 4;
    int marks, victories, reserve, ink;
    long hired, fallen, wins, lastReport;
    String report = "";
    Battle battle;

    static final class Battle {
        long number, next;
        int origin, target, wave, army, initial, enemy, order, school;
        boolean invasion, guided;
        String ruler;
        int danger() { return (int)((number % 3 + target + wave) % 3); }
    }

    static WarFront view(WorldLedger a, UUID who) { return a.fronts.getOrDefault(who, new WarFront()); }

    int deployed() { return battle == null ? 0 : battle.army; }
    int stamps() { return Integer.bitCount(marks); }
    int banners() { return Integer.bitCount(victories); }
    boolean marked(int id) { return (marks & 1 << id) != 0; }
    boolean won(int id) { return (victories & 1 << id) != 0; }
    String rank() {
        if (marks == ALL && victories == ALL) return "六国共主";
        if (victories == ALL) return "天下名将";
        if (marks == ALL) return "行遍山河";
        if (banners() >= 3) return "边关砥柱";
        if (wins > 0) return "破阵先锋";
        return marks == 0 ? "初行者" : "持印游侠";
    }

    static int production(WorldLedger a, Town town) {
        WarFront f = town.owner == null ? null : a.fronts.get(town.owner);
        return f == null ? 0 : f.banners() / 3;
    }
    static boolean engaged(WorldLedger a, Town town) {
        return town.id < 6 && a.fronts.values().stream()
            .anyMatch(f -> f.battle != null && f.battle.target == town.id);
    }
    static int host(Town t, boolean invasion) {
        return HOST[t.id] + (invasion ? 50 * Math.min(12, t.guards) : 0);
    }
    static int rations(int soldiers) { return (soldiers + 99) / 100; }
    static boolean field(WorldLedger a, Town h, UUID id) {
        return h != null && h.owns(id) && WarRules.seat(a,id,true)==h;
    }

    // One hundred hired militia, with their own arms, per equipment retainer.
    // The alternative contract is paid in blade blanks, suited to industrial cities.
    static boolean hire(WorldLedger a, Town h, UUID id, int hundreds, boolean forged) {
        if ((hundreds != 1 && hundreds != 5) || !field(a,h,id)) return false;
        int wheat = 8 * hundreds;
        Goods gear = forged ? Goods.BLADE : Goods.IRON;
        int price = (forged ? 1 : 4) * hundreds;
        WarFront f = view(a,id);
        int soldiers = hundreds * 100;
        if (f.reserve + f.deployed() + soldiers > MAX || h.units(Goods.WHEAT)<wheat || h.units(gear)<price) return false;
        h.add(Goods.WHEAT,-wheat);
        h.add(gear,-price);
        f.reserve += soldiers;
        f.hired += soldiers;
        a.fronts.put(id,f);
        h.note(a.step,"边军新募 "+soldiers+" 人，军械与安家粮已交。");
        return true;
    }
    static String unavailable(WorldLedger a, UUID id, Town h, Town t, boolean invasion) {
        if (!field(a,h,id)) return "请先在列国登记自己的商贸首府。";
        if (t.id<0 || t.id>=6 || a.towns.get(t.id)!=t) return "不在六国边境。";
        if (view(a,id).battle!=null) return "先结束当前战役。";
        if (t.siegeLeader!=null || engaged(a,t)) return "当地正在交战。";
        if (invasion) {
            if (!WarRules.attackable(a,h,t,id)) return "只能攻取已宣战的独立城。";
        } else if (a.relation(h,t)<0 || !a.open(h,t) || (t.owner!=null && !t.owns(id) && !t.autoTrade))
            return "援军须有通行权，先检查邦交与过境商路。";
        return "";
    }
    static boolean march(WorldLedger a, UUID id, Town h, Town t, String ruler, int soldiers,
                         boolean invasion, int school) {
        if (!unavailable(a,id,h,t,invasion).isEmpty() || !t.ruler.equals(ruler)) return false;
        WarFront f = a.fronts.get(id);
        if (f==null || soldiers<=0 || soldiers>f.reserve || h.units(Goods.WHEAT)<rations(soldiers)) return false;
        Battle b=new Battle();
        b.number=++a.serial;
        b.origin=h.id;
        b.target=t.id;
        b.ruler=t.ruler;
        b.army=b.initial=soldiers;
        b.enemy=host(t,invasion);
        b.invasion=invasion;
        b.school=Math.clamp(school,0,12);
        b.order=-1;
        b.next=a.step+3+Math.min(3,distance(h,t)/300);
        f.reserve-=soldiers;
        h.add(Goods.WHEAT,-rations(soldiers));
        f.battle=b;
        f.report=(invasion?"攻取":"救援")+t.name+"，"+soldiers+" 人向"+LANDS[t.id]+"进军。";
        h.note(a.step,f.report);
        t.note(a.step,h.name+"的军旗出现在"+LANDS[t.id]+"。");
        return true;
    }
    static boolean order(WorldLedger a, UUID id, long number, int wave, int order) {
        Battle b=view(a,id).battle;
        if (b==null || number!=b.number || wave!=b.wave || order<0 || order>=3
            || !field(a,a.towns.get(b.origin),id) || a.step>=b.next) return false;
        b.order=order;
        return true;
    }
    static boolean withdraw(WorldLedger a, UUID id, long number) {
        WarFront f=a.fronts.get(id);
        if (f==null || f.battle==null || f.battle.number!=number) return false;
        f.finish(a,false,"主动撤军");
        return true;
    }
    static boolean valid(WorldLedger a, UUID id, Battle b) {
        Town h=a.towns.get(b.origin), t=a.towns.get(b.target);
        return field(a,h,id) && t.ruler.equals(b.ruler) && t.siegeLeader==null &&
            (b.invasion ? WarRules.attackable(a,h,t,id)
                        : a.relation(h,t)>=0 && a.open(h,t) && (t.owner==null || t.owns(id) || t.autoTrade));
    }

    /** A personal seal proves a local victory. It cannot be awarded by auto-resolve. */
    static boolean seal(WorldLedger a, UUID id, int town) {
        if (town < 0 || town >= 6) return false;
        WarFront f=a.fronts.computeIfAbsent(id,k->new WarFront());
        if (f.marked(town)) return false;
        f.marks |= 1 << town;
        f.ink++;
        return true;
    }
    static boolean guide(WorldLedger a, UUID id, int town, long number, int wave) {
        Battle b=view(a,id).battle;
        if (b==null || number!=b.number || wave!=b.wave || town!=b.target || b.guided || !valid(a,id,b)) return false;
        b.guided=true;
        return true;
    }
    static void advance(WorldLedger a) {
        for (var entry:a.fronts.entrySet()) {
            UUID id=entry.getKey();
            WarFront f=entry.getValue();
            Battle b=f.battle;
            if (b==null) continue;
            if (!valid(a,id,b)) { f.finish(a,false,"军权、邦交或归属有变，撤军"); continue; }
            if (a.step>=b.next) f.resolve(a);
        }
    }
    private static int percent(int base, int rate) { return (base*rate+99)/100; }
    private void resolve(WorldLedger a) {
        Battle b=battle;
        boolean counter=b.order==b.danger();
        int offense=32+b.school+(counter?18:0)+(b.guided?32:0)+stamps();
        int hazard=24-(counter?8:0)-(b.guided?10:0);
        int lost=Math.min(b.army,percent(b.enemy,hazard));
        int broke=Math.min(b.enemy,percent(b.army,offense));
        String tactics=(counter?ORDERS[b.order]+"破"+FOES[b.danger()]:"正面交锋")+(b.guided?"，阵眼已破":"");
        b.army-=lost; b.enemy-=broke;
        fallen+=lost;
        b.wave++;
        report=LANDS[b.target]+"第"+b.wave+"阵，"+tactics+"。敌退 "+broke+"，我军损失 "+lost+" 人。";
        lastReport=a.step;
        a.towns.get(b.origin).note(a.step,report);
        if (b.army==0) { finish(a,false,"全军覆没"); return; }
        if (b.enemy==0) { finish(a,true,b.invasion?"攻取":"守住"); return; }
        if (b.wave>=ROUNDS) { finish(a,false,"四阵未破，鸣金收兵"); return; }
        b.order=-1; b.guided=false; b.next=a.step+1;
    }
    private void finish(WorldLedger a, boolean victory, String reason) {
        Battle b=battle;
        Town h=a.towns.get(b.origin), t=a.towns.get(b.target);
        reserve+=b.army;
        battle=null;
        if (victory) {
            if (b.invasion) {
                // Abstract relief forces fought the field battle. Surviving local guards surrender once.
                a.take(h,t,0);
                t.envoy=null; t.marshal=null; t.succession++;
                t.lastBattle=a.step;
            }
            wins++;
            victories|=1<<t.id;
            ink++;
            t.note(a.step,h.name+reason+LANDS[t.id]+"。"+(b.invasion?"城库随城改隶。":"商路旗帜依旧。"));
        }
        report=t.name+" · "+reason+"。出阵 "+b.initial+" 人，阵亡 "+(b.initial-b.army)+"，归营 "+b.army
             +"。"+(victory?"获星墨一份。"+(victories==ALL?"六关告捷！":""):"");
        lastReport=a.step;
        h.note(a.step,report);
    }
    static void validate(WorldLedger a) {
        if (a.fronts==null) throw new IllegalArgumentException("Missing war ledger");
        Set<Integer> fronts=new HashSet<>();
        for (var entry:a.fronts.entrySet()) {
            WarFront f=entry.getValue();
            if (entry.getKey()==null || f==null || f.ink<0 || f.report==null || f.wins<0 ||
                (f.marks & ~ALL)!=0 || (f.victories & ~ALL)!=0 || f.banners()>f.wins ||
                f.ink>f.wins+f.stamps() || f.reserve<0 || f.reserve>MAX || f.hired<0 || f.fallen<0 ||
                f.fallen>f.hired || f.hired-f.fallen!=(long)f.reserve+f.deployed())
                throw new IllegalArgumentException("Invalid army ledger");
            Battle b=f.battle;
            if (b==null) continue;
            if (b.number<=0 || b.number>a.serial || b.next<=a.step || b.origin<6 || b.origin>=a.towns.size()
                || b.target<0 || b.target>=6 || b.ruler==null || !fronts.add(b.target)
                || b.initial<=0 || b.initial>MAX || b.army<=0 || b.army>b.initial || f.reserve+b.army>MAX
                || b.enemy<=0 || b.enemy>HOST[5]+600 || b.order< -1 || b.order>=3 || b.school<0 || b.school>12
                || b.wave<0 || b.wave>=ROUNDS)
                throw new IllegalArgumentException("Invalid army order");
        }
    }
}
