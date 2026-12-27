package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.nbt.*;

/** A 30x30 charter. Inner 25 plot IDs are stable, including existing factory addresses. */
final class Charter {
    final LinkedHashMap<Integer,Site> sites=new LinkedHashMap<>();
    final Map<Integer,Integer> reservations=new HashMap<>();
    final Map<UUID,Long> attending=new HashMap<>();
    boolean running,creative;
    int limit=3;
    long nextSettler;int rounds;
    String note="请先在镇仓旁画路，然后划住宅、口粮田和小作坊。";
    static final class Site {
        final int key,w,d;
        final String id,brush;
        int stage,cursor,raised;
        boolean routed,paid,paused;
        boolean terraces=true;
        UUID crew;
        final Map<UUID,Long> retryAfter=new HashMap<>();
        long lastMove,delay;
        String status="待开工";
        List<Map.Entry<BlockPos,BlockState>> work;
        Site(int key,String id,String brush,int w,int d){
            this.key=key;this.id=id;this.brush=brush;this.w=w;this.d=d;
        }
        BlockPos base(Town t){return t.origin(key).offset(-8,raised,-8);}
        int inner(int a,int b){return cell(x(key)/5+a,z(key)/5+b);}
        int[] chain(){return terraces?new int[]{inner(1,1),inner(3,1),inner(3,2),inner(1,2),inner(3,3)}:new int[]{inner(1,2),inner(3,2),inner(3,1),inner(1,1),inner(3,3)};}
        boolean union(){return id.equals("UNION");}
        int goal(){return Borough.cap(id);}
        boolean harbor(){return Borough.zone(id)==Zone.WHARF;}
        boolean locked(){return stage!=0||cursor!=0||paid;}
        String name(){return Borough.names.get(id);}
    }
    void save(CompoundTag root){
        if(sites.isEmpty()&&!running)return;
        var tag=new CompoundTag();
        tag.putInt("Ceiling",limit);tag.putBoolean("Auto",running);tag.putBoolean("Endowed",creative);tag.putLong("Next",nextSettler);
        var list=new ListTag();
        for(var s:sites.values()){
            var v=new CompoundTag();
            v.putInt("Cell",s.key);v.putString("Use",s.id);v.putString("Group",s.brush);
            v.putInt("Width",s.w);v.putInt("Depth",s.d);
            v.putInt("Stage",s.stage);v.putInt("Cursor",s.cursor);v.putInt("Raise",s.raised);
            v.putBoolean("Routed",s.routed);v.putBoolean("Terraces",s.terraces);v.putBoolean("Paid",s.paid);v.putBoolean("Paused",s.paused);
            list.add(v);
        }
        tag.put("Plans",list);root.put("Charter30",tag);
    }
    void load(CompoundTag root){
        if(!root.contains("Charter30"))return;
        var tag=root.getCompound("Charter30");limit=tag.contains("Ceiling")?Math.clamp(tag.getInt("Ceiling"),1,3):3;running=tag.getBoolean("Auto");creative=tag.getBoolean("Endowed");nextSettler=tag.getLong("Next");
        for(Tag entry:tag.getList("Plans",Tag.TAG_COMPOUND)){
            var v=(CompoundTag)entry;
            Site s=new Site(v.getInt("Cell"),v.getString("Use"),v.getString("Group"),v.getInt("Width"),v.getInt("Depth"));
            s.stage=v.getInt("Stage");s.cursor=v.getInt("Cursor");s.raised=v.getInt("Raise");
            s.routed=v.getBoolean("Routed");s.terraces=v.getBoolean("Terraces");s.paid=v.getBoolean("Paid");s.paused=v.getBoolean("Paused");
            if(!Borough.names.containsKey(s.id)||s.w<1||s.w>8||s.d<1||s.d>8||s.stage<0||s.stage>3||s.cursor<0||s.cursor>250000||Math.abs(s.raised)>16||
               s.w!=Borough.span(s.id,true)||s.d!=Borough.span(s.id,false)||!valid(s.key))
                throw new IllegalStateException("Bad district "+s.id);
            reserve(s);
        }
    }
    private void reserve(Site s){
        for(int i=0;i<s.w;i++)for(int j=0;j<s.d;j++){
            int k=s.inner(i,j);
            if(!valid(k)||reservations.putIfAbsent(k,s.key)!=null)throw new IllegalStateException("Overlapping charter");
        }
        sites.put(s.key,s);
    }
    Site at(int key){return sites.get(reservations.get(key));}
    boolean claimed(UUID who,long now){return running&&attending.getOrDefault(who,-1L)>=now;}
    boolean protectedAt(Town t,BlockPos pos){
        if(t.stride!=17||sites.isEmpty())return false;
        int k=parcel(pos.getX()-t.centre.getX(),pos.getZ()-t.centre.getZ(),17);
        var s=at(k);int y=pos.getY()-t.centre.getY();
        return s!=null&&s.locked()&&y>=s.raised-1&&y<=s.raised+80;
    }
    boolean overlaps(Town self,Town other,BlockPos pos){
        if(other==self)return false;
        int u=pos.getX()-other.centre.getX(),v=pos.getZ()-other.centre.getZ();
        int margin=other.stride*5/2+8;
        if(Math.abs(u)<=margin&&Math.abs(v)<=margin)return true;
        int k=parcel(u,v,other.stride);
        if(k<0)return false;
        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            int n=cell(x(k)/5+dx,z(k)/5+dz);
            if((other.charter.at(n)!=null||other.claim(n)>=0)&&Math.abs(other.origin(n).getX()-pos.getX())<17&&Math.abs(other.origin(n).getZ()-pos.getZ())<17)return true;
        }
        return false;
    }
    static String open(ServerPlayer p,Town t,boolean creative){
        if(!City.local(p,t)||!t.owner.equals(p.getUUID())||t.stride!=17||creative&&!p.isCreative())return "须由领主在镇仓附近启用";
        var a=t.charter;var w=p.serverLevel();var depot=Works.depot(w,t);
        if(depot==null)return "找不到镇仓";
        if(!Works.campReady(w,t)&&t.living()==0){
            if(creative)topUp(depot,Map.of(Items.WHITE_BED,1,Items.BREAD,48));
            String issue=Works.shelter(p,t);if(!Works.campReady(w,t))return issue;
        }
        a.running=true;a.creative=creative;t.autonomy=false;t.migration=false;
        t.log(w.getGameTime(),creative?"领主已启用创造营造 · 自动备工程材料":"领主已委托居民规划 · 实物从镇仓领取");
        TownBook.get(p.server).setDirty();return null;
    }
    static boolean topUp(net.minecraft.world.Container box,Map<Item,Integer> costs){
        List<ItemStack> supplies=new ArrayList<>();
        for(var e:costs.entrySet()){
            int missing=e.getValue()-Works.stock(box,e.getKey());
            if(missing>4096)return false;
            while(missing>0){
                var item=new ItemStack(e.getKey());int n=Math.min(missing,item.getMaxStackSize());
                item.setCount(n);supplies.add(item);missing-=n;
            }
        }
        return supplies.isEmpty()||Works.tradeBundle(box,Map.of(),supplies);
    }
    static String nextUse(Town t,String brush,int n){
        // An automatic district can bootstrap a village without individually picking
        // a cottage, a subsistence field and a hand workshop from the catalogue.
        String starter=switch(brush){case "LIVING"->"HOUSE";case "RURAL"->"FOOD";case "INDUSTRY"->"SHOP";default->null;};
        if(starter==null)return Borough.resolve(brush,n);
        int supplied=0,prefix=0;
        for(Site s:t.charter.sites.values())if(starter.equals(s.id)){
            supplied++;if(brush.equals(s.brush))prefix++;
        }
        if(supplied<(brush.equals("LIVING")?2:1))return starter;
        return Borough.resolve(brush,Math.max(0,n-prefix));
    }
    static String paint(ServerPlayer p,Town t,int key,String brush){
        if(!City.local(p,t)||!t.owner.equals(p.getUUID())||!valid(key)||t.stride!=17)return "无权或超出领地";
        Charter a=t.charter;
        if("ERASE".equals(brush)){
            Site site=a.at(key);if(site==null||site.locked()||t.claim(site.key)>=0)return "已开工的地块不可擦除";
            a.sites.remove(site.key);a.reservations.values().removeIf(k->k==site.key);
            TownBook.get(p.server).setDirty();return null;
        }
        if(!Borough.names.containsKey(brush))return "未登记用途";
        int count=(int)a.sites.values().stream().filter(s->s.brush.equals(brush)).count();
        String id=nextUse(t,brush,count);
        Site s=new Site(key,id,brush,Borough.span(id,true),Borough.span(id,false));
        for(int i=0;i<s.w;i++)for(int j=0;j<s.d;j++){
            int n=s.inner(i,j);
            if(!valid(n)||a.at(n)!=null||t.occupied(n)||t.districts.containsKey(n))return s.name()+" 需东南连续 "+s.w+"×"+s.d+" 格空地，避开镇仓";
            BlockPos pos=t.origin(n);
            for(var other:TownBook.get(p.server).towns.values())if(a.overlaps(t,other,pos))return "与另一座城镇重叠";
            if(!p.serverLevel().getWorldBorder().isWithinBounds(pos))return "超出世界边界";
        }
        a.reserve(s);
        a.note="规划 "+s.name()+" · "+s.w+"×"+s.d+" 格";
        TownBook.get(p.server).setDirty();return null;
    }
    int complete(){return (int)sites.values().stream().filter(s->s.stage==s.goal()).count();}
    private void invite(ServerLevel w,Town t,long now,BarrelBlockEntity box){
        if(now<nextSettler||t.living()>=LIMIT)return;
        nextSettler=now+(creative?40:600);
        if(creative&&Works.stock(box,Items.BREAD)<9)topUp(box,Map.of(Items.BREAD,40));
        if(Residents.beds(w,t).size()<=t.living())return;
        long due=t.nextArrival;t.nextArrival=now;
        String problem=Residents.arrive(w,t,null);
        if(problem!=null){t.nextArrival=due;note=problem;}
    }
    static void advance(ServerLevel w,Town t,long now){
        var a=t.charter;
        if(!a.running||t.stride!=17||!w.isPositionEntityTicking(t.centre))return;
        var owner=w.getServer().getPlayerList().getPlayer(t.owner);
        var box=Works.depot(w,t);
        if(owner==null||owner.serverLevel()!=w||!owner.mayBuild()||owner.isFakePlayer()||box==null||!Works.free(w,t.centre))return;
        if(a.creative&&!owner.isCreative()){a.note="切回生存供料模式后继续";return;}
        a.invite(w,t,now,box);
        a.attending.clear();int level=Works.level(t);
        List<Person> crew=new ArrayList<>();
        for(Person person:t.people.values()){
            if(person.alive()&&!person.sick&&person.missed==0&&person.age(now)>=18&&working(w.getDayTime(),person.night)
                &&!TownShops.busy(t,person)&&Residents.present(w,t,person)!=null)crew.add(person);
        }
        if(crew.isEmpty())return;
        var pending=new ArrayList<Site>();
        for(var site:a.sites.values()){
            if(a.limit<3&&(Borough.unlock(site.id)>a.limit||site.stage>=a.limit&&!(site.id.equals("D07")&&a.limit==2)&&!site.harbor()))continue;
            if(site.paused||site.delay>now||level<Borough.unlock(site.id))continue;
            if(site.stage>=site.goal()&&!site.harbor())continue;
            if(site.stage>=Math.min(site.goal(),level)&&!site.harbor()&&!site.id.equals("D07"))continue;
            if(site.harbor()){
                Plot mooring=t.plots.get(site.key);
                if(site.stage>=site.goal()&&mooring!=null&&!mooring.upgrading&&!Dock.pending(mooring)
                   &&(site.goal()<3||HarborSteward.complete(t,site.key)||mooring.dock!=null&&mooring.dock.ordered&&mooring.ship==null))continue;
            }
            var b=site.base(t);
            if(!w.hasChunksAt(b,b.offset(site.w*17-1,0,site.d*17-1))){site.status="区块未加载";continue;}
            pending.add(site);
        }
        pending.sort(Comparator.comparingInt(s->s.harbor()?0:s.crew!=null?1:s.union()?2:
            Borough.zone(s.id)!=null?3:s.id.equals("H10")||s.id.equals("G05")||s.id.equals("G13")?4:s.stage>0?5:6));
        int visits=0;
        for(var s:pending){
            if(crew.isEmpty()||visits>=14)break;
            Person person=null;
            if(s.crew!=null)for(var p:crew)if(p.id.equals(s.crew)){person=p;break;}
            BlockPos corner=s.base(t);
            BlockPos dest=corner.offset(s.w*17/2,0,s.d*17/2);
            if(person==null){
                person=crew.stream().filter(p->s.retryAfter.getOrDefault(p.id,0L)<=now)
                    .min(Comparator.comparingDouble(p->Residents.present(w,t,p).distanceToSqr(dest.getCenter()))).orElse(null);
                if(person==null)continue;
                s.crew=person.id;s.lastMove=now;
            }
            crew.remove(person);a.attending.put(person.id,now+19);
            var v=Residents.present(w,t,person);if(v==null)continue;
            if(v.isSleeping())v.stopSleeping();
            person.job=Job.BUILD;
            boolean dock=s.harbor()&&t.plots.containsKey(s.key)&&t.plots.get(s.key).built;
            if(!dock&&!approach(v,corner,s.w*17,s.d*17,now-s.lastMove)){
                person.task="前往"+s.name();s.status=person.name+" 在路上";
                if(now-s.lastMove>Math.max(400,1000-crew.size()*30)){s.retryAfter.put(person.id,now+1500);s.crew=null;s.delay=now+20;s.status="道路不通，请检查入口";}
                continue;
            }
            if(!dock)v.getNavigation().stop();
            visits++;int old=s.stage;
            person.task="营造 · "+s.name();
            String problem;
            if(s.union())problem=UnionWorks.step(owner,t,s,v,a.creative);
            else if(Borough.zone(s.id)!=null)problem=a.core(owner,t,s,v,box);
            else problem=SiteBuild.step(owner,t,s,v,a.creative);
            if(problem!=null){
                s.status=problem;a.note=s.name()+" · "+problem;
                if(!dock){s.delay=now+80;s.crew=null;}
            }else if(s.stage!=old){
                String line=person.name+" 建成 "+s.name()+" "+s.stage+"级 · "+t.origin(s.key).toShortString();
                t.log(now,line);a.note=line;s.status="建成 "+s.stage+" 级";s.lastMove=now;
                person.experience.merge(Job.BUILD,1,Integer::sum);
                if(!s.harbor()&&s.stage>=s.goal())s.crew=null;
            }else if(!s.harbor()&&!s.union())s.status="施工中 · "+s.cursor;
        }
        if(!crew.isEmpty()&&now%80==0&&!a.sites.isEmpty()){
            var farms=a.sites.values().stream().filter(s->s.stage>0&&!s.paused&&Borough.estate(s.id)).toList();
            if(!farms.isEmpty()){
                Site s=farms.get(Math.floorMod(a.rounds++,farms.size()));
                BlockPos b=s.base(t);int width=s.w*17,depth=s.d*17;
                if(w.hasChunksAt(b,b.offset(width-1,0,depth-1))){
                    var person=crew.get(0);var v=Residents.present(w,t,person);
                    if(approach(v,b,width,depth,0)){
                        if(a.creative&&s.id.equals("A01")&&Works.stock(box,Items.WHEAT_SEEDS)<8)topUp(box,Map.of(Items.WHEAT_SEEDS,32));
                        if(EstatePlans.work(w,t,s.id,s.stage,b,width,depth,Borough.style(t),v))person.task="照管"+s.name();
                    }else a.attending.put(person.id,now+79);
                }
            }
        }
    }
    private static boolean approach(Villager v,BlockPos b,int width,int depth,long waited){
        return CrewPath.approach(v,b,width,depth,waited);
    }
    private String core(ServerPlayer owner,Town t,Site s,Villager v,BarrelBlockEntity box){
        var w=owner.serverLevel();int k=s.key;
        var plot=t.plots.get(k);
        if(s.harbor()&&plot!=null&&plot.built&&!plot.upgrading){
            if(plot.dock==null||Dock.pending(plot)||plot.stage==3||plot.stage>=Math.min(limit,s.goal())){
                if(creative&&!topUp(box,HarborSteward.needed(t,k)))return "船坞备料需要镇仓空位";
                s.status=HarborSteward.tick(w,t,v,k);s.stage=plot.stage;
                return null;
            }
        }
        if(!s.harbor()&&plot!=null&&plot.built&&!plot.pending()&&plot.stage>s.stage){
            s.stage=plot.stage;return null;
        }
        String issue=construct(owner,t,v,k,Borough.zone(s.id),Borough.plant(s.id),creative);
        if(issue==null)s.stage=t.plots.get(k).stage;
        return issue;
    }
    static String construct(ServerPlayer owner,Town t,Villager v,int k,Zone z,Plant machine,boolean creative){
        ServerLevel w=owner.serverLevel();
        Plot p=t.plots.get(k);
        if(p==null){
            if(t.occupied(k))return "地块已占用";
            p=Works.draft(t,k,z);
            if(machine!=null){
                p.plant=machine;p.quarterTurns=0;p.autoGrow=false;
                if(!creative){
                    IndustrialTech.demonstrate(owner,t);
                    if(!IndustrialTech.known(w,t,machine))return IndustrialTech.requirement(machine);
                }
            }
            String fault=Works.prepare(w,t,k,p,owner);if(fault!=null)return fault;
            t.plots.put(k,p);
        }else if(p.zone!=z||p.plant!=machine)return "用途冲突";
        else if(!p.pending()){
            String issue=Works.upgrade(w,t,k,owner);
            if(issue!=null)return issue;
        }
        return Works.build(w,t,k,v,creative);
    }
}
