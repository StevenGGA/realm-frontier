package dev.realm.frontier.world;

import java.util.*;

/** All economic transitions run on the server thread. Money and cargo are integer, never floating-point. */
final class WorldLedger {
    /** One plain stack on each side. An incompatible or restricted slot is represented by -1. */
    record Transfer(int source,int target,int remaining,int received){
        static Transfer plan(int n,int limit,int sources,int targets,
                java.util.function.IntUnaryOperator sourceCount,java.util.function.IntUnaryOperator targetCount){
            if(n<1||n>limit)return null;
            int src=-1,dst=-1;
            for(int i=0;i<sources;i++)if(sourceCount.applyAsInt(i)>=n){src=i;break;}
            if(src<0)return null;
            for(int i=0;i<targets;i++){
                int size=targetCount.applyAsInt(i);
                if(size<0||size>limit-n)continue;
                if(size>0){dst=i;break;}
                if(dst<0)dst=i;
            }
            return dst<0?null:new Transfer(src,dst,sourceCount.applyAsInt(src)-n,targetCount.applyAsInt(dst)+n);
        }
    }
    static final long PERIOD = 600; // 30s of simulation time, even during an accelerated night
    static final int ALLY = 1, NEUTRAL = 0, EMBARGO = -1, WAR = -2;
    static final int LIMIT = 128;
    enum Goods {
        WHEAT("小麦","minecraft:wheat",1), IRON("铁锭","minecraft:iron_ingot",3),
        COAL("煤炭","minecraft:coal",2), PLATE("铁板","create:iron_sheet",4),
        BLANK("冲压铁坯","realmindustry:stamped_blank",4), BLADE("刀坯","realmindustry:blade_blank",5);
        final String label, id;
        final int price;
        Goods(String label, String id, int price) { this.label=label; this.id=id; this.price=price; }
    }
    static final Goods[] GOODS = Goods.values();
    static final String[] TYPES = {"农垦领","铁矿镇","煤谷","轧钢城","铸胚镇","锻造港"};
    static final class Town {
        int id, x, z, type, people, guards, treasury, ore, tier;
        int hunger, prisoners, losses, succession, reputation, research;
        int[] stock = new int[GOODS.length];
        String name, ruler;
        UUID owner, steward, merchant;
        UUID envoy, marshal, siegeLeader;
        String siegeRuler;
        long siegeUntil;
        List<UUID> sentinels = new ArrayList<>();
        boolean autoTrade = true, transit = true, berth = true;
        int grainPolicy;
        // A railway or harbour is a registration at the site, not proof of a connected physical route.
        int station, sx, sy, sz;
        long lastBattle = -100, nextMail;
        List<String> news = new ArrayList<>();
        boolean owns(UUID who) { return who != null && who.equals(owner); }
        boolean governs(UUID who) { return owns(who) || (who != null && who.equals(steward)); }
        // fresh() gives every seeded town an ore counter. Only the original two mining sites
        // have a deposit. Their permanent IDs survive conquest, industry switches and old saves.
        Goods deposit() {
            return switch(id){case 1 -> Goods.IRON; case 2 -> Goods.COAL; default -> null;};
        }
        int nextIndustry() {
            return switch(type){case 0 -> 3; case 3 -> 4; case 4 -> 5; default -> 0;};
        }
        boolean changeIndustry(UUID who,int expected,int target) {
            if(!owns(who)||type!=expected||target==type)return false;
            Goods mine=deposit();
            if(target!=nextIndustry()&&(mine==null||target!=mine.ordinal()||ore<=0))return false;
            type=target;
            return true;
        }
        int units(Goods g) { return stock[g.ordinal()]; }
        void add(Goods g,int n) {
            int count = Math.addExact(units(g),n);
            if(count<0) throw new IllegalStateException("Negative stock");
            stock[g.ordinal()] = count;
        }
        int target(Goods g) {
            if(g==Goods.WHEAT) return 8 + people + guards;
            if(type>=3 && g==Goods.COAL) return 6;
            if((type==3||type==4) && g==Goods.IRON) return 8;
            if(type==5 && g==Goods.BLANK) return 8;
            if(g==Goods.BLADE) return tier + 1;
            return 2;
        }
        int bid(Goods g) { return g.price + (units(g)<target(g) ? 1 : 0); }
        int ask(Goods g) { return bid(g)+1; }
        void note(long t,String s) {
            news.add(0, "第"+(t/40+1)+"日 · "+s);
            if(news.size()>8) news.remove(news.size()-1);
        }
    }
    /** Outsourced delivery: the requester locks the entire payout. A courier supplies fungible
     * goods personally; automatic carriers instead purchase a real lot from the source. */
    static final class Order {
        long id, posted, expires, eta;
        int src, dst, left, rate, escrow, cargo, payment;
        UUID carrier;
        Goods good;
        boolean moving() { return cargo>0; }
    }
    static final class Letter {
        UUID to;
        String body;
        int src, dst;
        long due;
    }
    static final class Squad {
        UUID commander;
        int home, supplies;
        boolean follow = true;
        List<UUID> troops = new ArrayList<>();
    }
    /** Booking only. Actual freight stays in the player's hands until the receiver debits the stack. */
    static final class Booking {
        int src, station, count;
        Goods good;
        UUID vehicle;
        long departed;
        double x,z,travelled;
    }
    /** Station records contain addresses only. Stocks in barrels and vehicle entities live in vanilla. */
    static final class Dock {
        int town, mode, x, y, z, bx, by, bz;
        UUID operator, seal;
        String key(){return operator+"/"+town+"/"+mode;}
    }
    static final class Manifest {
        UUID operator, vehicle, destinationSeal;
        long id, departed;
        int src, dst, mode, count;
        Goods good;
    }
    long step, serial, seed;
    List<Town> towns = new ArrayList<>();
    List<Order> orders = new ArrayList<>();
    Map<String,Integer> policy = new HashMap<>();
    Map<UUID,List<String>> inbox = new HashMap<>();
    List<Letter> mail = new ArrayList<>();
    Map<UUID,Squad> squads = new HashMap<>();
    // Independent from the six physical iron guards. The default empty map also covers v1 saves.
    Map<UUID,WarFront> fronts = new LinkedHashMap<>();
    Map<UUID,Booking> freight = new HashMap<>();
    Map<String,Dock> docks = new LinkedHashMap<>();
    Map<UUID,Manifest> dispatch = new LinkedHashMap<>();
    /** A standing instruction. Goods are never duplicated into saved data. */
    static final class Line {
        UUID vehicle, operator, originSeal, endSeal;
        int src,dst,mode,count;
        long ready, trips;
        Goods good, backhaul;
        boolean returning, moving, paused, published, sale, export;
        Long trainAtSource, trainAtTarget;
        transient String hold;
        Goods product(){return returning?backhaul:good;}
        int from(){return returning?dst:src;}
        int to(){return returning?src:dst;}
        void depart(int n) {
            if(moving || n<0 || n>16 || (!returning&&n==0) || (n>0 && product()==null))
                throw new IllegalStateException("Invalid line departure");
            count=n; moving=true;
        }
        void arrive(long now) {
            if(!moving)throw new IllegalStateException("Already received");
            if(returning)trips++;
            moving=false;count=0;returning=!returning;ready=now+40;
        }
    }
    Map<UUID,Line> lines=new LinkedHashMap<>();
    static boolean straight(Dock a,Dock b){
        return a.y==b.y && ((a.x==b.x) != (a.z==b.z))
            && Math.max(Math.abs(a.x-b.x),Math.abs(a.z-b.z))>=6;
    }
    boolean intact(Line r){
        Dock a=dock(r.operator,r.src,r.mode),b=dock(r.operator,r.dst,r.mode);
        return a!=null&&b!=null&&a.seal.equals(r.originSeal)&&b.seal.equals(r.endSeal)&&straight(a,b);
    }
    boolean runs(Line r){
        return lines.get(r.vehicle)==r&&!r.paused&&!dispatch.containsKey(r.vehicle)&&intact(r)
            &&route(dock(r.operator,r.from(),r.mode),dock(r.operator,r.to(),r.mode));
    }
    Line schedule(UUID who,UUID vehicle,Dock a,Dock b,Goods good){
        if(good==null||!route(a,b)||!straight(a,b)||!who.equals(a.operator)||lines.size()>=128
            ||lines.containsKey(vehicle)||dispatch.containsKey(vehicle)
            ||lines.values().stream().filter(r->who.equals(r.operator)).count()>=8)return null;
        Line r=new Line();r.operator=who;r.vehicle=vehicle;r.src=a.town;r.dst=b.town;
        r.mode=a.mode;r.originSeal=a.seal;r.endSeal=b.seal;r.good=good;
        lines.put(vehicle,r);return r;
    }
    Map<UUID,Integer> destinations = new HashMap<>();

    static WorldLedger fresh(long seed, int x, int z, long now) {
        WorldLedger a = new WorldLedger();
        a.seed=seed;
        a.step=now/PERIOD;
        Random r=new Random(seed ^ 0x5BADD1CEL);
        String[] roots={"禾川","赤岭","墨谷","铜炉","白河","霜湾"};
        String[] suffix={"郡","城","关","镇","府","堡"};
        double offset=r.nextDouble()*Math.PI*2;
        for(int i=0;i<6;i++){
            double angle=offset+i*Math.PI/3;
            int radius=i==0 ? 82+r.nextInt(30) : 175+r.nextInt(165);
            Town t = a.make(roots[i]+suffix[r.nextInt(suffix.length)],x+(int)Math.round(Math.cos(angle)*radius),
                    z+(int)Math.round(Math.sin(angle)*radius),i,null);
            t.people=8+i*2+r.nextInt(5);
            t.tier=1+i/2;
            t.guards=1+i/2;
            t.treasury=160+t.tier*34;
            t.ore=500+r.nextInt(450);
            Arrays.fill(t.stock,5);
            t.stock[0]=t.target(Goods.WHEAT)+(i==0?40:i%2==1?-8:0);
            t.stock[i]+=20;
            t.note(a.step,"建有"+TYPES[i]+"，接受商旅通行。");
        }
        a.postOrders();
        return a;
    }
    Town make(String name,int x,int z,int type,UUID owner){
        if(towns.size()>=LIMIT) throw new IllegalStateException("City capacity reached");
        Town t=new Town();
        t.id=towns.size();
        t.x=x; t.z=z; t.type=type; t.name=name; t.owner=owner;
        t.ruler=owner==null?"N"+t.id:"P"+owner;
        t.tier=1;
        if(owner!=null) t.autoTrade=false;
        towns.add(t);
        return t;
    }
    static long distance2(Town t,int x,int z){
        long dx=(long)t.x-x,dz=(long)t.z-z;
        return dx*dx+dz*dz;
    }
    Town nearest(int x,int z){
        Town best=null; long d=Long.MAX_VALUE;
        for(Town t:towns) {
            long v=distance2(t,x,z);
            if(v<d){ d=v; best=t; }
        }
        return best;
    }
    static int distance(Town a,Town b) { return (int)Math.ceil(Math.sqrt(distance2(a,b.x,b.z))); }
    int control(Town a,Town b){return policy.getOrDefault(a.ruler+"/"+b.ruler,0);}
    int relation(Town a,Town b) {
        if(a.ruler.equals(b.ruler)) return ALLY;
        return Math.min(control(a,b),control(b,a));
    }
    void orderPolicy(Town a,Town b,int stance){
        if(a.ruler.equals(b.ruler)) return;
        policy.put(a.ruler+"/"+b.ruler,stance);
        if(b.owner==null && stance>=0) policy.put(b.ruler+"/"+a.ruler,stance);
        a.note(step,"与"+b.name+"的关系变为"+status(a,b));
        b.note(step,"与"+a.name+"的关系变为"+status(a,b));
    }
    String status(Town a,Town b) {
        if(a.ruler.equals(b.ruler)) return "境内";
        return switch(relation(a,b)) {
            case WAR -> "战争"; case EMBARGO -> "禁运"; case ALLY -> "同盟"; default -> "通商";
        };
    }
    /** Third towns control the portion of the overland corridor within 30 blocks of the city. */
    boolean open(Town from,Town to){
        if(from.ruler.equals(to.ruler)) return true;
        if(relation(from,to)<0) return false;
        double dx=to.x-from.x,dz=to.z-from.z, len=dx*dx+dz*dz;
        for(Town other:towns) {
            if(other.ruler.equals(from.ruler)||other.ruler.equals(to.ruler)) continue;
            double u=((other.x-from.x)*dx+(other.z-from.z)*dz)/len;
            if(u<=0||u>=1) continue;
            if(Math.hypot(other.x-(from.x+u*dx),other.z-(from.z+u*dz))<=30
                    && (!other.transit || relation(other,from)<0 || relation(other,to)<0)) return false;
        }
        return true;
    }
    int duration(Town from,Town to){
        int speed=relation(from,to)==ALLY?100:65;
        return 1+(distance(from,to)+speed-1)/speed;
    }
    Dock dock(UUID player,int town,int mode){return docks.get(player+"/"+town+"/"+mode);}
    boolean permitted(UUID player,Town t,int mode) {
        return t.governs(player)||(t.autoTrade && (mode!=2||t.berth));
    }
    boolean route(Dock from,Dock to){
        if(from==null||to==null||from.town==to.town||!from.operator.equals(to.operator)||from.mode!=to.mode
                ||docks.get(from.key())!=from||docks.get(to.key())!=to)return false;
        Town a=towns.get(from.town),b=towns.get(to.town);
        if(!permitted(from.operator,a,from.mode)||!permitted(to.operator,b,to.mode)||!open(a,b))return false;
        for(Town base:towns) if(base.owns(from.operator)||from.operator.equals(base.marshal)||from.operator.equals(base.envoy))
            if(relation(base,a)<0||relation(base,b)<0)return false;
        return true;
    }
    boolean cleared(Manifest m){
        Dock from=dock(m.operator,m.src,m.mode),to=dock(m.operator,m.dst,m.mode);
        return dispatch.get(m.vehicle)==m&&route(from,to)&&m.destinationSeal.equals(to.seal);
    }
    boolean mayBook(UUID operator,UUID vehicle,Dock from,Dock to){
        return route(from,to)&&operator.equals(from.operator)&&!dispatch.containsKey(vehicle)&&!lines.containsKey(vehicle)
            && dispatch.size()<256 && dispatch.values().stream().filter(m->operator.equals(m.operator)).count()<8;
    }
    Manifest issue(UUID operator,UUID vehicle,Dock from,Dock to,Goods g,int count){
        if(!mayBook(operator,vehicle,from,to)||count<1||count>64)throw new IllegalStateException("Invalid departure");
        Manifest m=new Manifest();m.id=++serial;m.operator=operator;m.vehicle=vehicle;m.good=g;m.count=count;
        m.src=from.town;m.dst=to.town;m.destinationSeal=to.seal;m.mode=from.mode;m.departed=step;
        dispatch.put(vehicle,m);return m;
    }
    boolean closeManifest(Manifest m,UUID operator,Dock at,int physicalCount){
        if(!m.operator.equals(operator)||at!=dock(operator,m.dst,m.mode)||physicalCount!=m.count||!cleared(m))return false;
        dispatch.remove(m.vehicle);return true;
    }
    void advance(long now){
        long stop=Math.min(now/PERIOD,step+8); // bounded catch-up, no elapsed world time discarded
        while(step<stop) {
            ++step;
            for(Town t:towns) produce(t);
            processOrders();
            if(step%2==0) postOrders();
            WarFront.advance(this);
            if(step%40==0) diplomacy();
            for(Iterator<Letter> it=mail.iterator();it.hasNext();) {
                Letter l=it.next();
                if(l.due>step) continue;
                List<String> box=inbox.computeIfAbsent(l.to,k->new ArrayList<>());
                box.add(0,l.body);
                if(box.size()>12) box.remove(box.size()-1);
                it.remove();
            }
            if(step%4==0) for(Squad s:squads.values()) s.supplies=Math.max(0,s.supplies-s.troops.size());
        }
    }
    private void produce(Town t){
        if(t.people==0) return; // founded outposts never conjure workers or production
        if(step%4==0){
            int need=Math.max(1,(t.people+t.guards+t.prisoners+7)/8);
            int meal=Math.min(need,t.units(Goods.WHEAT));
            t.add(Goods.WHEAT,-meal);
            if(meal<need){
                if(++t.hunger>=3) {
                    if(t.guards>0) t.guards--; else if(t.people>1) t.people--;
                    t.note(step,"饥荒引发逃亡。"); t.hunger=0;
                }
            } else t.hunger=0;
        }
        if(t.hunger>0) return;
        Goods product=GOODS[t.type];
        // Local gardens feed part of the population. Export agriculture needs a dedicated workforce.
        if(step%4==1 && t.type!=0 && t.units(Goods.WHEAT)<t.target(Goods.WHEAT)) t.add(Goods.WHEAT,1);
        int capacity=t.units(product)>=t.target(product)+44 ? 0 : Math.min(t.tier+WarFront.production(this,t),Math.max(1,t.people/5));
        for(int i=0;i<capacity;i++) {
            if(t.type==0){t.add(Goods.WHEAT,2);continue;}
            if(t.type<=2){
                if(t.ore<=0) break;
                t.ore--; t.add(product,1); continue;
            }
            Goods input=t.type==5?Goods.BLANK:Goods.IRON;
            if(t.units(input)==0 || t.units(Goods.COAL)==0) break;
            t.add(input,-1); t.add(Goods.COAL,-1); t.add(product,1);
        }
        if(step%40==0 && t.owner==null && t.guards<t.tier+2 && t.people>5 && t.units(Goods.BLADE)>0 && t.units(Goods.WHEAT)>=4){
            t.people--; t.guards++; t.add(Goods.WHEAT,-4); t.add(Goods.BLADE,-1);
        }
        if(step%120==0 && t.owner==null && t.tier<3 && t.units(Goods.PLATE)>=3){
            t.add(Goods.PLATE,-3); t.tier++; t.note(step,"当地工艺升级至 "+t.tier+" 级。");
        }
        if(step%480==0 && t.owner==null){ t.succession++; t.note(step,"第 "+(t.succession+1)+" 代执政者继任。"); }
    }
    private void postOrders(){
        for(Town dst:towns) {
            if(!dst.autoTrade) continue;
            List<Order> current=orders.stream().filter(o->o.dst==dst.id).toList();
            if(current.size()>=2) continue;
            for(Goods g:GOODS) {
                int need=dst.target(g)-dst.units(g);
                if(need<2 || current.stream().anyMatch(o->o.good==g)) continue;
                Town source=null; int best=Integer.MAX_VALUE;
                for(Town candidate:towns) {
                    if(candidate==dst || !candidate.autoTrade || candidate.units(g)<=candidate.target(g)) continue;
                    int d=distance(candidate,dst);
                    if(d>3200 || !open(candidate,dst))continue;
                    int score=d+candidate.ask(g)*50-(relation(candidate,dst)==ALLY?80:0);
                    if(score<best){best=score;source=candidate;}
                }
                if(source==null) continue;
                int rate=source.ask(g)+1+Math.min(3,distance(source,dst)/280);
                int n=Math.min(Math.min(need,6),dst.treasury/rate);
                if(n<1) continue;
                Order o=new Order(); o.id=++serial; o.src=source.id; o.dst=dst.id; o.good=g;
                o.rate=rate; o.left=n; o.posted=step; o.expires=step+28;
                o.escrow=n*rate; dst.treasury-=o.escrow;
                orders.add(o); dst.note(step,"公会悬赏 #"+o.id+" 求购 "+n+" "+g.label);
                break;
            }
        }
    }
    boolean claim(Order o, UUID who){
        Town a=towns.get(o.src),b=towns.get(o.dst);
        if(!orders.contains(o)||o.carrier!=null||o.moving()||step>=o.expires||!open(a,b)
                || a.governs(who)||b.governs(who)||orders.stream().anyMatch(v->who.equals(v.carrier))) return false;
        o.carrier=who;
        return true;
    }
    int deliver(Order o,UUID who,int count){
        if(!orders.contains(o)||!who.equals(o.carrier)||count<=0||count>o.left||step>=o.expires) return 0;
        Town dst=towns.get(o.dst);
        if(!open(towns.get(o.src),dst)||dst.governs(who)||towns.get(o.src).governs(who)) return 0;
        int payout=o.rate*count;
        o.escrow-=payout; o.left-=count;
        dst.add(o.good,count);
        dst.note(step,"#"+o.id+" 到货 "+count+" "+o.good.label);
        if(o.left==0) orders.remove(o);
        return payout;
    }
    private void processOrders(){
        for(Iterator<Order> it=orders.iterator();it.hasNext();){
            Order o=it.next(); Town src=towns.get(o.src),dst=towns.get(o.dst);
            if(o.moving()){
                if(!open(src,dst)){o.eta++;continue;} // no expiry, dumping, duplication, or retroactive movement
                if(o.eta>step) continue;
                dst.add(o.good,o.cargo);
                src.treasury+=o.payment;
                dst.treasury+=o.escrow-o.payment;
                src.note(step,"商队 #"+o.id+" 收到 "+o.payment+" 绿宝石。");
                dst.note(step,"商队 #"+o.id+" 入库 "+o.cargo+" "+o.good.label);
                it.remove(); continue;
            }
            if(step>=o.expires || !dst.autoTrade || !src.autoTrade
                    || (o.carrier!=null&&(dst.governs(o.carrier)||src.governs(o.carrier)))) {
                dst.treasury+=o.escrow; it.remove(); continue;
            }
            if(o.carrier!=null || !open(src,dst) || step-o.posted<(relation(src,dst)==ALLY?4:7)) continue;
            int load=Math.min(o.left,src.units(o.good)-src.target(o.good));
            if(load<=0) continue;
            o.cargo=load; o.payment=load*o.rate;
            src.add(o.good,-load);
            o.eta=step+duration(src,dst);
            src.note(step,"商队 #"+o.id+" 携 "+load+" "+o.good.label+" 前往"+dst.name);
        }
    }
    private void diplomacy(){
        // NPC conflicts are limited to NPC settlements, never take a player's claims while offline.
        for(Town a:towns){
            if(a.owner!=null||a.siegeLeader!=null||WarFront.engaged(this,a))continue;
            Town b=towns.stream().filter(t->t.owner==null&&t.siegeLeader==null&&!WarFront.engaged(this,t)&&!a.ruler.equals(t.ruler))
                    .min(Comparator.comparingInt(t->distance(a,t))).orElse(null);
            if(b==null)continue;
            if(relation(a,b)==WAR){
                if(a.guards>b.guards && a.units(Goods.WHEAT)>=4){
                    a.add(Goods.WHEAT,-4); a.guards--;
                    if(b.guards>0){ b.guards--; b.losses++; }
                    if(b.guards==0 && a.guards>0){a.guards--; take(a,b,1);}
                }else orderPolicy(a,b,NEUTRAL);
            } else if(a.units(Goods.WHEAT)<a.target(Goods.WHEAT)/2 && b.units(Goods.WHEAT)>a.target(Goods.WHEAT) && a.guards>=2){
                orderPolicy(a,b,WAR);
            } else if(relation(a,b)==NEUTRAL && b.type!=a.type) orderPolicy(a,b,ALLY);
        }
    }
    void take(Town a,Town b,int newGuards){
        b.prisoners+=b.guards; b.guards=newGuards;
        b.owner=a.owner; b.steward=null; b.ruler=a.ruler;
        b.lastBattle=step;
        b.note(step,"改隶"+a.name+"，保留原有城库与人口。");
        a.note(step,"取得"+b.name+"管辖权。");
    }
    void report(Town origin, Town target,UUID recipient){
        Letter l=new Letter(); l.to=recipient;l.src=origin.id;l.dst=target.id;
        boolean relay=open(origin,target) && origin.station>0 && target.station>0;
        l.due=Math.max(origin.nextMail,step)+(relay?1:duration(origin,target)*2L);
        origin.nextMail=Math.max(origin.nextMail,step)+1;
        l.body=target.name+" · 第"+(step/40+1)+"日第"+(step%40+1)+"班 "+(relay?"电报":"驿报")
                +"，人口 "+target.people+"，小麦 "+target.units(Goods.WHEAT)+"，铁锭 "+target.units(Goods.IRON)
                +"，驻军 "+target.guards+"。";
        mail.add(l);
    }
}
