package dev.realm.frontier.city;

import dev.realm.frontier.Panel;
import dev.realm.frontier.world.Port;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.gameevent.BlockPositionSource;
import net.minecraft.world.phys.*;

import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;

/** Local routes carry no inventory. Source and destination barrels are the only stores.
 * A foot courier holds a revocable reservation. Mechanical transfers run after a physical
 * hopper has delivered the product. Native Create packages are handed off exactly once. */
final class PlantLogistics {
    private PlantLogistics() {}
    static final int AUTO=-2, PORT=-1, HOLD=-3;
    private static final String KEY="RealmPlantDispatch", SEAL="RealmFreightSeal";
    private static final int[] LOTS={1,4,8,16,32}, STOCK={16,32,64,128,256};
    private static final Map<Town,Board> BOARDS=new WeakHashMap<>();

    enum Filter {
        ALL("全部"), ROCK("石与土"), DUST("金属粉矿"), PIECES("金属粒"), BARS("金属锭"), SHEET("板材"), EXACT("指定货物");
        final String title;
        Filter(String label){title=label;}
        boolean allows(Item item,String sample){
            var key=BuiltInRegistries.ITEM.getKey(item);
            String name=key.getPath();
            return switch(this){
                case ALL->true;
                case ROCK->Set.of("cobblestone","andesite","granite","terracotta","clay","clay_ball","sand",
                    "red_sand","soul_sand","gravel","tuff","diorite","stone","deepslate","calcite",
                    "crimsite","veridium","asurine","ochrum").contains(name);
                case DUST->name.startsWith("crushed_raw_")||name.startsWith("raw_")||name.endsWith("_dust");
                case PIECES->name.endsWith("_nugget");
                case BARS->name.endsWith("_ingot");
                case SHEET->name.endsWith("_sheet")||name.endsWith("_plate");
                case EXACT->key.toString().equals(sample);
            };
        }
    }

    /** Persist the dispatch desk on its own output barrel. No stale rediscovery by coordinates. */
    static final class Policy {
        int target=AUTO,lot=8,stock=64,slot,turn,feedSlot,secondary=HOLD;
        boolean fair,feed,preferFeed,othersToTown,secondFirst;
        UUID seal;
        BlockPos port;
        Filter filter=Filter.ALL;
        String sample="";
        static Policy read(CompoundTag n){
            Policy r=new Policy();
            if(n.isEmpty())return r;
            r.target=n.contains("Target",Tag.TAG_INT)?n.getInt("Target"):HOLD;
            if(r.target<HOLD||r.target>=SIZE)r.target=HOLD;
            r.lot=allowed(n.getInt("Lot"),LOTS,8);
            r.stock=allowed(n.getInt("Stock"),STOCK,64);
            r.slot=Math.floorMod(n.getInt("Slot"),27); r.feedSlot=Math.floorMod(n.getInt("FeedSlot"),27);
            r.turn=Math.floorMod(n.getInt("Turn"),SIZE);
            r.fair=n.getBoolean("Fair");r.preferFeed=n.getBoolean("PreferFeed");
            try{r.filter=Filter.valueOf(n.getString("Filter"));}
            catch(IllegalArgumentException ex){r.target=HOLD;}
            r.sample=n.getString("Sample");
            r.othersToTown=n.getBoolean("OthersToTown");
            if(n.contains("SideHub",Tag.TAG_INT)){
                int hub=n.getInt("SideHub");
                r.secondary=valid(hub)&&hub!=CENTRE?hub:HOLD;
                r.othersToTown=false;
                r.secondFirst=n.getBoolean("SideFirst");
            }
            if(r.filter==Filter.EXACT&&r.sample.isBlank())r.target=HOLD;
            if(n.hasUUID("Seal")&&n.contains("Port",Tag.TAG_LONG)){
                r.seal=n.getUUID("Seal");r.port=BlockPos.of(n.getLong("Port"));r.feed=n.getBoolean("Feed")&&r.target!=PORT;
            }
            return r;
        }
        CompoundTag save(){
            var n=new CompoundTag();
            n.putInt("Target",target);n.putInt("Lot",lot);n.putInt("Stock",stock);
            n.putInt("Slot",slot);n.putInt("Turn",turn);n.putInt("FeedSlot",feedSlot);
            n.putBoolean("Fair",fair);n.putBoolean("PreferFeed",preferFeed);
            n.putString("Filter",filter.name());n.putString("Sample",sample);
            n.putBoolean("OthersToTown",othersToTown);
            if(secondary>=0){n.putInt("SideHub",secondary);n.putBoolean("SideFirst",secondFirst);}
            if(seal!=null&&port!=null){
                n.putUUID("Seal",seal);n.putLong("Port",port.asLong());n.putBoolean("Feed",feed);
            }
            return n;
        }
        void store(BarrelBlockEntity out){
            out.getPersistentData().put(KEY,save());out.setChanged();
        }
        void only(Item item){
            filter=Filter.EXACT;sample=BuiltInRegistries.ITEM.getKey(item).toString();
        }
        int route(Item item){
            if(target==HOLD)return HOLD;
            if(filter.allows(item,sample))return target;
            return secondary>=0?secondary:othersToTown?CENTRE:HOLD;
        }
        private static int allowed(int v,int[] options,int fallback){
            for(int n:options)if(n==v)return v;
            return fallback;
        }
        void advance(boolean fromPort,int movedSlot,int dest){
            preferFeed=!fromPort;
            if(fromPort){feedSlot=(movedSlot+1)%27;return;}
            slot=(movedSlot+1)%27;
            if(secondary>=0)secondFirst=dest!=secondary;
            if(target==AUTO&&dest>=0&&dest!=CENTRE){
                if(fair)turn=(dest+1)%SIZE;
                fair=!fair;
            }
        }
    }

    private record Node(int tile,Plot plot,BarrelBlockEntity in,BarrelBlockEntity out,Policy policy){}
    private record Load(int dest,BarrelBlockEntity from,int slot,BarrelBlockEntity to,int amount,boolean feed){}
    private static final class Board {
        final Map<Integer,String> notes=new HashMap<>();
        final Map<Integer,Trip> trips=new LinkedHashMap<>();
        final Map<Integer,Long> retry=new HashMap<>();
        // Timeouts only. Unshipped material stays in the barrel throughout.
        final Map<Integer,Long> filling=new HashMap<>();
        final Map<UUID,Long> rest=new HashMap<>();
        int next;
        long checked=Long.MIN_VALUE;
    }
    private static final class Trip {
        final WeakReference<BarrelBlockEntity> from,to;
        final int tile,dest,slot,amount;
        final ItemStack sample;
        final boolean feed;
        final long start;
        UUID porter;
        boolean collected;
        int failures;
        Trip(int tile,Load load,long now){
            this.tile=tile;from=new WeakReference<>(load.from);to=new WeakReference<>(load.to);
            dest=load.dest;slot=load.slot;amount=load.amount;feed=load.feed;start=now;
            sample=load.from.getItem(slot).copyWithCount(1);
        }
    }

    private static boolean live(ServerLevel w,BlockPos pos){
        return w.hasChunkAt(pos)&&w.isPositionEntityTicking(pos)&&Works.free(w,pos);
    }
    private static boolean plant(Plot p){return p!=null&&p.zone==Zone.MILL&&p.plant!=null&&p.plant!=Plant.IRONWORKS;}
    static BarrelBlockEntity barrel(ServerLevel w,Town t,BlockPos pos){
        if(pos==null||!live(w,pos)||!(w.getBlockEntity(pos) instanceof BarrelBlockEntity b)
            ||b.isRemoved()||b.getLootTable()!=null)return null;
        var data=b.getPersistentData();
        if(data.contains(Works.STAMP)&&(!data.hasUUID(Works.STAMP)||!t.seal.equals(data.getUUID(Works.STAMP))))return null;
        if(data.contains("RealmFreightOwner")&&(!data.hasUUID("RealmFreightOwner")
            ||!t.owner.equals(data.getUUID("RealmFreightOwner"))))return null;
        return b;
    }
    private static Node node(ServerLevel w,Town t,int tile){
        var p=t.plots.get(tile);
        if(!plant(p)||p.pending()||!live(w,t.spot(tile))||!PlantMachines.ready(w,t,tile))return null;
        var out=barrel(w,t,PlantMachines.output(t,tile));
        var in=barrel(w,t,PlantMachines.input(t,tile));
        if(out==null||in==null||in==out)return null;
        return new Node(tile,p,p.plant==Plant.QUARRY?null:in,out,Policy.read(out.getPersistentData().getCompound(KEY)));
    }
    private static BarrelBlockEntity station(ServerLevel w,Town t,Node n){
        Policy r=n.policy;
        if(r.seal==null||r.port==null||!live(w,r.port))return null;
        var port=r.feed?n.in:n.out;
        if(port==null||port.getBlockPos().distSqr(r.port)>64)return null;
        var owner=w.getServer().getPlayerList().getPlayer(t.owner);
        if(owner==null||owner.serverLevel()!=w)return null;
        var b=Port.barrel(owner,r.port,false);
        return b!=null&&b!=n.in&&b!=n.out&&r.seal.equals(b.getPersistentData().getUUID(SEAL))?b:null;
    }

    /** One landing slot per transfer. Preserve room for other ingredients, even if one producer floods us. */
    record Space(int slot,int room,int present){}
    static Space space(Container sink,ItemStack sample,int cap,boolean input){
        if(sample.isEmpty()||cap<=0)return new Space(-1,0,0);
        int empty=-1,free=0,merge=-1,have=0;
        int limit=Math.min(sample.getMaxStackSize(),sink.getMaxStackSize(sample));
        for(int i=0;i<sink.getContainerSize();i++){
            var stack=sink.getItem(i);
            if(stack.isEmpty()){
                if(sink.canPlaceItem(i,sample)){if(empty<0)empty=i;free++;}
            }else if(ItemStack.isSameItemSameComponents(stack,sample)){
                have+=stack.getCount();
                if(merge<0&&stack.getCount()<limit&&sink.canPlaceItem(i,sample))merge=i;
            }
        }
        if(merge<0&&input&&have>0&&free<=2)empty=-1;
        int index=merge>=0?merge:empty;
        int room=index<0?0:Math.min(cap-have,limit-sink.getItem(index).getCount());
        return new Space(index,Math.max(0,room),have);
    }
    /** Called only on vanilla containers under the server thread. No world entities, no refund by spawning. */
    static int move(Container src,int slot,Container dst,ItemStack expected,int batch,int cap,boolean input){
        if(src==dst||batch<1||slot<0||slot>=src.getContainerSize())return 0;
        var item=src.getItem(slot);
        if(item.isEmpty()||!ItemStack.isSameItemSameComponents(item,expected))return 0;
        Space s=space(dst,item,cap,input);
        int count=Math.min(batch,Math.min(s.room,item.getCount()));
        if(count<1)return 0;
        var copy=item.copyWithCount(dst.getItem(s.slot).getCount()+count);
        var remainder=item.copyWithCount(item.getCount()-count);
        src.setItem(slot,remainder);
        dst.setItem(s.slot,copy);
        src.setChanged();dst.setChanged();
        return count;
    }
    // Alternate priority turns with round-robin turns. This prevents a permanently hungry
    // high-priority line from starving a lower-priority line consuming the same item.
    static int score(Policy policy,int dest,int rank,int level){
        int rotation=Math.floorMod(dest-policy.turn,SIZE);
        return policy.fair?rotation:Math.clamp(rank,-255,255)*300000+Math.min(level,256)*SIZE+rotation;
    }
    static boolean plain(ItemStack s){return !s.isEmpty()&&ItemStack.isSameItemSameComponents(s,new ItemStack(s.getItem()));}
    private static int quota(Node n){return n==null?Integer.MAX_VALUE:n.policy.stock;}
    /** Repeat the capacity check when a Create parcel arrives. Several may have been in flight. */
    static int room(ServerLevel w,Town t,int tile,ItemStack sample){
        if(!plain(sample)||!live(w,t.centre)||Works.depot(w,t)==null)return 0;
        Node n=node(w,t,tile);
        if(n==null||n.in==null||!FrogLine.accepts(t,tile,sample.getItem()))return 0;
        return space(n.in,sample,n.policy.stock,true).room;
    }
    // A press may have eight nuggets but need a ninth to make progress. An indivisible
    // parcel must still fit after another shipment left a partial recipe in the barrel.
    static int parcelSize(Plant target,int limit,int requested){
        return Math.max(0,Math.min(requested,limit-(target==Plant.PACK?8:0)));
    }
    private static boolean bulkFeed(Plant kind,Item item){
        return kind==Plant.QUARRY&&item==Items.COBBLESTONE||kind==Plant.MILL&&item==Items.GRAVEL;
    }
    static int fullLoads(int requested,int lot,long age){
        if(requested<=0)return 0;
        if(lot<16)return Math.min(requested,lot);
        int available=Math.min(requested,lot);
        if(available>=16)return available/16*16;
        return age>=80?available:0;
    }
    private static Load pick(ServerLevel w,Town t,Map<Integer,Node> active,Node n,boolean feed){
        var r=n.policy;
        var src=feed?station(w,t,n):n.out;
        if(src==null||src.isEmpty()||feed&&n.in==null)return null;
        int start=feed?r.feedSlot:r.slot;
        // A byproduct never borrows the primary receiver's slots. If both legs
        // have cargo, alternate opportunities and skip a full or missing hub.
        boolean split=!feed&&r.secondary>=0&&r.filter!=Filter.ALL;
        int slots=src.getContainerSize();
        for(int i=0;i<slots*(split?2:1);i++){
            int index=(start+i)%src.getContainerSize();
            var stack=src.getItem(index);
            if(!plain(stack))continue;
            boolean side=split&&!r.filter.allows(stack.getItem(),r.sample);
            if(split&&side!=(r.secondFirst^(i>=slots)))continue;
            int max=Math.min(stack.getCount(),r.lot);
            if(!feed&&n.plot.stage==3&&max<r.lot&&bulkFeed(n.plot.plant,stack.getItem()))
                max=Math.min(r.lot,PressShop.stock(src,stack.getItem()));
            if(feed){
                if(!n.plot.plant.accepts(stack.getItem()))continue;
                Space s=space(n.in,stack,r.stock,true);
                if(s.room>0)return new Load(n.tile,src,index,n.in,Math.min(s.room,max),true);
                continue;
            }
            int target=r.route(stack.getItem());
            if(target==HOLD)continue;
            if(side){
                var hub=active.get(target);
                if(n.plot.stage!=3||hub==null||hub.plot.stage!=3||hub.plot.plant!=Plant.POWER
                    ||hub.in==null||hub.in==src||!UnionFlow.tiered(t,n.tile)
                    ||t.charter.at(n.tile)!=t.charter.at(target))continue;
                Space room=space(hub.in,stack,hub.policy.stock,true);
                if(room.room>0)return new Load(target,src,index,hub.in,Math.min(max,room.room),false);
                continue;
            }
            boolean downstream=false;
            int best=Integer.MAX_VALUE;
            Load choice=null;
            if(target==AUTO||target>=0&&target!=CENTRE){
                for(var e:t.plots.entrySet()){
                    int key=e.getKey();
                    Plot p=e.getValue();
                    if(key==n.tile||!plant(p)||!p.built||target!=AUTO&&key!=target||!(p.plant.accepts(stack.getItem())||target==key&&p.plant==Plant.POWER&&p.stage>=3))continue;
                    downstream=true;
                    var dest=active.get(key);
                    if(dest==null||dest.in==null||dest.in==src)continue;
                    Space s=space(dest.in,stack,dest.policy.stock,true);
                    int weight=score(r,key,p.plant.rank(stack.getItem()),s.present);
                    if(s.room>0&&weight<best){
                        best=weight;choice=new Load(key,src,index,dest.in,Math.min(max,s.room),false);
                    }
                }
                if(choice!=null)return choice;
                if(downstream||target!=AUTO)continue;
            }
            if(target==AUTO&&n.plot.stage>=3&&n.plot.plant!=Plant.POWER){
                boolean hub=false;
                for(var dest:active.values()){
                    if(dest.plot.plant!=Plant.POWER||dest.plot.stage<3||dest.in==null)continue;
                    hub=true;
                    Space room=space(dest.in,stack,dest.policy.stock,true);
                    if(room.room>0)return new Load(dest.tile,src,index,dest.in,Math.min(max,room.room),false);
                }
                if(hub||UnionFlow.tiered(t,n.tile))continue;
            }
            var dst=target==PORT?station(w,t,n):Works.depot(w,t);
            if(dst==null||dst==src)continue;
            Space room=space(dst,stack,Integer.MAX_VALUE,false);
            if(room.room>0)return new Load(target==PORT?PORT:CENTRE,src,index,dst,Math.min(max,room.room),false);
        }
        return null;
    }

    private static boolean terminal(int dest){return dest==CENTRE||dest==PORT;}
    private static String place(Town t,int id){
        if(id==CENTRE)return "镇仓";
        if(id==PORT)return "领主货桶";
        if(id==AUTO)return "自动分流";
        if(id==HOLD)return "手动取货";
        Plot p=t.plots.get(id);
        return (plant(p)?p.plant.title:"已失效地块")+" #"+(id+1);
    }

    private static void trail(ServerLevel w,Load load,ItemStack stack){
        var a=load.from.getBlockPos().getCenter().add(0,.64,0);
        var b=load.to.getBlockPos().above();
        int ticks=(int)Math.clamp(a.distanceTo(b.getCenter())*.6,6,32);
        // The vibration is purely a visual trace. Its arrival cannot redeem a second stack.
        w.sendParticles(new VibrationParticleOption(new BlockPositionSource(b),ticks),a.x,a.y,a.z,1,0,0,0,0);
        sparkle(w,a,stack);
    }
    private static void sparkle(ServerLevel w,Vec3 point,ItemStack stack){
        w.sendParticles(new ItemParticleOption(ParticleTypes.ITEM,stack.copyWithCount(1)),point.x,point.y,point.z,4,.14,.10,.14,.013);
    }
    private static void report(Board board,Town t,Node n,Load load,ItemStack sample,int count,String label){
        n.policy.advance(load.feed,load.slot,load.dest);
        n.policy.store(n.out);
        String name=sample.getHoverName().getString();
        board.notes.put(n.tile,label+" · "+name+" ×"+count+" → "+place(t,load.dest));
    }

    static void tick(ServerLevel w,Town t,long now){
        if(!w.getServer().isSameThread()||w!=w.getServer().overworld()||!live(w,t.centre)||Works.depot(w,t)==null)return;
        Board board=BOARDS.computeIfAbsent(t,k->new Board());
        if(now>=board.checked&&board.checked!=Long.MIN_VALUE&&now-board.checked<20)return;
        board.checked=now;
        Map<Integer,Node> active=new TreeMap<>();
        for(var e:t.plots.entrySet()){
            int id=e.getKey();
            if(!plant(e.getValue()))continue;
            var n=node(w,t,id);
            if(n==null){board.notes.put(id,"停工、缺件或区块未加载");continue;}
            active.put(id,n);
        }
        board.trips.values().removeIf(j->{
            Node n=active.get(j.tile);
            Person p=j.porter==null?null:t.people.get(j.porter);
            return n==null||n.plot.stage!=1||now<j.start||now-j.start>1800
                ||j.porter!=null&&(p==null||!p.alive()||p.missed>0||p.sick||!working(w.getDayTime(),p.night)
                ||TownShops.busy(t,p)||Residents.present(w,t,p)==null);
        });
        board.rest.values().removeIf(until->until<=now);
        for(Node n:active.values()){
            Policy r=n.policy;
            int id=n.tile;
            if(n.plot.stage==3&&PlantMachines.rpm(w,t,id)==0){
                board.notes.put(id,"等待动力恢复 · 物资留在原位");continue;
            }
            if(r.target==HOLD){
                board.trips.remove(id);board.notes.put(id,"手动 · 等待领主或外接设备取货");continue;
            }
            if(board.trips.containsKey(id)||board.retry.getOrDefault(id,0L)>now)continue;
            Load load=r.feed&&r.preferFeed?pick(w,t,active,n,true):null;
            if(load==null)load=pick(w,t,active,n,false);
            if(load==null&&r.feed&&!r.preferFeed)load=pick(w,t,active,n,true);
            if(load==null){
                board.notes.put(id,(r.feed||r.target==PORT)&&station(w,t,n)==null?"货桶未连接 · 核对领主在线及桶标记":
                    n.out.isEmpty()?"待出货":"未发 · 检查筛选、下游开工、库容和限额");
                continue;
            }
            if(n.plot.stage==1){
                board.trips.put(id,new Trip(id,load,now));
                board.notes.put(id,"人力 · 待搬至"+place(t,load.dest)+"，也可自行搬运");
                continue;
            }
            var receiver=active.get(load.dest);
            var sample=load.from.getItem(load.slot).copyWithCount(1);
            boolean frog=!load.feed&&n.plot.stage>=3&&receiver!=null&&receiver.plot.stage>=3;
            int dispatch=load.amount;
            if(frog&&bulkFeed(n.plot.plant,sample.getItem())
                &&(receiver.plot.plant==Plant.MILL||receiver.plot.plant==Plant.WASH)){
                long since=board.filling.computeIfAbsent(id,unused->now);
                dispatch=fullLoads(dispatch,r.lot,now>=since?now-since:80);
                if(dispatch==0){
                    board.notes.put(id,"蛙港合批 · "+load.amount+"/16，尾货最多等 4 秒");
                    // Keep the lane available for other products during coalescing.
                    r.slot=(load.slot+1)%27;r.secondFirst=r.secondary>=0;r.store(n.out);
                    continue;
                }
            }
            int moved=frog?FrogLine.send(w,t,id,load.dest,load.from,load.slot,load.to,
                    parcelSize(receiver.plot.plant,quota(receiver),dispatch))
                :move(load.from,load.slot,load.to,sample,load.amount,quota(receiver),receiver!=null);
            if(moved==0){
                // Retry other stacks and eligible recipients before the same stalled package.
                if(frog){
                    r.slot=(load.slot+1)%27;r.preferFeed=true;
                    if(r.secondary>=0)r.secondFirst=load.dest!=r.secondary;
                    if(r.target==AUTO){r.fair=true;r.turn=(load.dest+1)%SIZE;}
                    r.store(n.out);
                }
                board.notes.put(id,frog?"蛙港候发 · 检查地址、链路与余量":"收货端满，保留原货");
                continue;
            }
            if(frog&&bulkFeed(n.plot.plant,sample.getItem()))board.filling.remove(id);
            if(!frog)trail(w,load,sample);
            report(board,t,n,load,sample,moved,frog?"蛙港发包":load.feed?"货桶供料":"机械中转");
        }
    }

    private static boolean clearPath(ServerLevel w,Villager v,Vec3 eye,BlockPos block){
        if(eye.distanceToSqr(block.getCenter())>9||!w.hasChunksAt(block.offset(-3,0,-3),block.offset(3,0,3)))return false;
        var hit=w.clip(new ClipContext(eye,block.getCenter(),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,v));
        return hit.getType()==HitResult.Type.MISS||hit.getBlockPos().equals(block);
    }
    private static boolean walk(ServerLevel w,Villager v,BlockPos target){
        var gates=new LinkedHashSet<BlockPos>();
        for(int r=1;r<=2;r++)for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=r)continue;
            for(int dy=-2;dy<=1;dy++){
                BlockPos feet=target.offset(x,dy,z);
                if(!w.hasChunkAt(feet)||w.isOutsideBuildHeight(feet.above())||
                    !Works.clear(w.getBlockState(feet))||!w.isEmptyBlock(feet.above())||
                    !w.getBlockState(feet.below()).isFaceSturdy(w,feet.below(),Direction.UP))continue;
                Vec3 eye=Vec3.atBottomCenterOf(feet).add(0,v.getEyeHeight(),0);
                if(clearPath(w,v,eye,target))gates.add(feet);
            }
        }
        return Residents.travel(v,gates);
    }

    /** Validate both original endpoints and the exact reservation again on arrival. */
    private static Load check(ServerLevel w,Town town,Node n,Trip j){
        if(n==null||n.plot.stage!=1||n.policy.target==HOLD)return null;
        var src=j.feed?station(w,town,n):n.out;
        if(src==null||src!=j.from.get()||!live(w,src.getBlockPos()))return null;
        var stack=src.getItem(j.slot);
        if(!ItemStack.isSameItemSameComponents(stack,j.sample)||stack.getCount()<j.amount)return null;
        int target=n.policy.route(stack.getItem());
        if(j.feed?!n.policy.feed:target!=AUTO&&target!=j.dest)return null;
        Node peer=terminal(j.dest)?null:j.feed?n:node(w,town,j.dest);
        var dst=j.dest==PORT?station(w,town,n):j.dest==CENTRE?Works.depot(w,town):peer==null?null:peer.in;
        if(dst==null||dst!=j.to.get()||!live(w,dst.getBlockPos())||dst==src)return null;
        if(peer!=null&&peer.plot.plant!=Plant.POWER&&!peer.plot.plant.accepts(j.sample.getItem()))return null;
        if(space(dst,j.sample,quota(peer),peer!=null).room<j.amount)return null;
        return new Load(j.dest,src,j.slot,dst,j.amount,j.feed);
    }
    private static Trip assign(Board board,Town t,Person worker,long now){
        for(var j:board.trips.values())if(worker.id.equals(j.porter))return j;
        if(board.rest.containsKey(worker.id)||worker.pinned&&worker.job!=Job.REST)return null;
        // Give building orders first refusal. An idle builder can carry while waiting for missing supplies.
        if(worker.job==Job.BUILD&&worker.nextWork<=now
            &&t.plots.values().stream().anyMatch(p->p.pending()||p.ship!=null||Dock.pending(p)))return null;
        for(var tile:t.plots.keySet())if(Residents.worker(t,tile)==worker)return null;
        for(int i=0;i<SIZE;i++){
            var j=board.trips.get((board.next+i)%SIZE);
            if(j!=null&&j.porter==null&&now>=j.start&&now-j.start<=1800){
                j.porter=worker.id;board.next=(j.tile+1)%SIZE;return j;
            }
        }
        return null;
    }

    static boolean work(ServerLevel w,Town t,Person p,Villager v,long now){
        var board=BOARDS.get(t);
        if(board==null||board.trips.isEmpty()||!w.getServer().isSameThread()
            ||w!=w.getServer().overworld()||!p.alive()||p.sick||p.missed>0||!v.isAlive()||v.isPassenger()
            ||v.isSleeping()||v.isBaby()||!p.id.equals(v.getUUID())||!working(w.getDayTime(),p.night)
            ||t.people.get(p.id)!=p||TownShops.busy(t,p)||!live(w,t.centre)||Works.depot(w,t)==null)return false;
        Trip j=assign(board,t,p,now);
        if(j==null)return false;
        var n=node(w,t,j.tile);
        Load load=check(w,t,n,j);
        if(load==null||now-j.start>1800||now<j.start){
            board.trips.remove(j.tile);board.notes.put(j.tile,"货物或站点变化，已解除预约");
            v.getNavigation().stop();return false;
        }
        var next=(j.collected?load.to:load.from).getBlockPos();
        String job=(j.collected?"送往":"前往取货 · ")+next.toShortString()+" ×"+j.amount;
        if(!clearPath(w,v,v.getEyePosition(),next)){
            if(walk(w,v,next))j.failures=0;
            else if(++j.failures>=4){
                board.retry.put(j.tile,now+120);
                board.trips.remove(j.tile);v.getNavigation().stop();
                board.notes.put(j.tile,"通道堵塞 · 请清理 "+next.toShortString()+" 附近");return false;
            }
            if(j.collected)sparkle(w,v.getEyePosition().add(0,.25,0),j.sample);
            p.task=job;board.notes.put(j.tile,p.name+" · "+job);return true;
        }
        v.getNavigation().stop();v.swing(InteractionHand.MAIN_HAND);
        if(!j.collected){
            j.collected=true;
            p.task="已取货待送 · "+place(t,j.dest);
            board.notes.put(j.tile,p.name+" · "+p.task);
            sparkle(w,v.getEyePosition().add(0,.2,0),j.sample);
            return true;
        }
        int moved=move(load.from,j.slot,load.to,j.sample,j.amount,Integer.MAX_VALUE,!terminal(j.dest));
        board.trips.remove(j.tile);
        if(moved==0)return false;
        report(board,t,n,load,j.sample,moved,p.name+"送达");
        sparkle(w,next.getCenter().add(0,.7,0),j.sample);
        p.task=board.notes.get(j.tile);
        board.rest.put(p.id,now+80);
        return true;
    }
    static String status(Town t,int tile){
        Board board=BOARDS.get(t);
        return board==null?"等待分拣":board.notes.getOrDefault(tile,"等待分拣");
    }

    private static int next(int value,int[] options){
        for(int i=0;i<options.length;i++)if(value==options[i])return options[(i+1)%options.length];
        return options[0];
    }
    private static void apply(ServerPlayer player,Town town,Node snapshot,Consumer<Policy> change){
        City.act(town,true,p->{
            var current=node(p.serverLevel(),town,snapshot.tile);
            if(current==null||current.out!=snapshot.out||current.plot!=snapshot.plot||!current.out.canOpen(p)
                ||!p.serverLevel().mayInteract(p,current.out.getBlockPos())){
                City.say(p,"工厂或权限已变，请重新查看。");return;
            }
            change.accept(current.policy);current.policy.store(current.out);
            var board=BOARDS.get(town);
            if(board!=null){
                board.trips.remove(current.tile);board.retry.remove(current.tile);
                board.notes.put(current.tile,"设置已更新，等待新批次");
            }
        }).accept(player);
    }
    private static void bind(ServerPlayer p,Town town,Node n,boolean feed){
        BlockPos pos=p.blockPosition().below();
        var side=feed?n.in:n.out;
        if(side==null||side.getBlockPos().distSqr(pos)>64||!live(p.serverLevel(),pos)){
            City.say(p,"请站到离"+(feed?"进料":"出料")+"桶八格内的独立木桶上。");return;
        }
        var b=Port.barrel(p,pos,true);
        if(b==null||b==n.in||b==n.out){
            City.say(p,"请选本人放置的新普通木桶，工厂和镇仓的桶不能绑定。");return;
        }
        apply(p,town,n,r->{
            r.seal=b.getPersistentData().getUUID(SEAL);r.port=pos.immutable();r.feed=feed;
            if(!feed)r.target=PORT;
            else if(r.target==PORT||r.target==HOLD)r.target=AUTO;
        });
    }

    static void open(ServerPlayer player,Town t,int tile){
        Panel.open(player,"物流 · "+place(t,tile),(p,ui)->{
            Plot plot=t.plots.get(tile);
            if(!City.local(p,t)||!plant(plot)){City.back(ui);return;}
            ui.add(Items.COMPASS,"返回工厂","查看生产线和库存。",q->Factories.detail(q,t,tile));
            var n=node(p.serverLevel(),t,tile);
            if(n==null){
                ui.info(Items.BARRIER,"等待工厂开工","检查工厂开关、供能、建筑、桶和区块加载。停工期间物品保留在桶中。");
                return;
            }
            Policy r=n.policy;
            String tier=plot.stage==1?"人力搬运":plot.stage==2?"机械中转":"蛙港联运";
            String desc=switch(plot.stage){
                case 1->"当班居民到发货桶预约，再走到收货桶结算。途中货物仍在发货桶。无人时可直接开桶手搬。";
                case 2->"产出先经漏斗进入出料桶。每秒最多中转一批，按实际库存扣料，不强制加载。";
                default->"成品直入出料桶。三级厂之间由打包机和蛙港输送，断电或缺链时留货等候。低级厂、货桶和镇仓走机械中转。";
            };
            ui.info(Items.MINECART,tier+" → "+place(t,r.target),desc+"\n"+status(t,tile)+"\n出料 "+n.out.getBlockPos().toShortString()
                +(n.in!=null?"\n进料 "+n.in.getBlockPos().toShortString():"")+(r.port==null?"":"\n"+(r.feed?"供料":"出货")+"桶 "+r.port.toShortString()));
            if(!p.getUUID().equals(t.owner)){ui.info(Items.PAPER,"由领主设置线路","受委任者可以查看进度和库存。");return;}
            ui.add(Items.HOPPER,"自动分流","三级厂用蛙港，成品优先送三级动力总厂仓库，其余送镇仓。下游已满、停工或尚未加载时，保留在出料桶。",q->apply(q,t,n,c->c.target=AUTO));
            ui.add(Items.BARREL,"全部送镇仓","筛选通过的货物送镇仓，满仓等候。",q->apply(q,t,n,c->c.target=CENTRE));
            ui.add(Items.LEVER,"手动装卸","暂停本厂自动发货和主动从货桶取料。可接皮带、漏斗或自己搬运，其他厂仍可供料。",q->apply(q,t,n,c->c.target=HOLD));
            ui.add(Items.COMPARATOR,"每批上限 · "+r.lot,"循环 1、4、8、16、32 件。三级圆石和砂砾发往磨洗厂时，设为 16 或 32 可合批。尾货最多等 4 秒。",q->apply(q,t,n,c->c.lot=next(c.lot,LOTS)));
            if(n.in!=null)ui.add(Items.CHEST,"每种原料限存 · "+r.stock,"按本厂进料桶内每种原料分别计数。循环 16、32、64、128、256。仅限镇内自动供料。",q->apply(q,t,n,c->c.stock=next(c.stock,STOCK)));
            ui.add(Items.ITEM_FRAME,"发货筛选 · "+r.filter.title,"循环全部、石土、粉矿、金属粒、锭、板材。只发普通物品，带额外标记的货物留桶。\n"+r.sample,q->apply(q,t,n,c->{
                c.filter=c.filter==Filter.EXACT?Filter.ALL:Filter.values()[(c.filter.ordinal()+1)%Filter.EXACT.ordinal()];c.sample="";
                if(c.filter==Filter.ALL){c.othersToTown=false;c.secondary=HOLD;c.secondFirst=false;}
            }));
            ui.add(Items.NAME_TAG,"仅发副手样品","将想要发出的货物放在副手，点击登记种类。保留样品。",q->{
                if(!plain(q.getOffhandItem())){City.say(q,"副手请持普通货物样品。");return;}
                apply(q,t,n,c->c.only(q.getOffhandItem().getItem()));
            });
            if(r.filter!=Filter.ALL){
                int hub=plot.stage==3&&plot.plant!=Plant.POWER&&UnionFlow.tiered(t,tile)?t.charter.at(tile).chain()[4]:HOLD;
                ui.add(Items.DROPPER,"未选中的货 · "+(r.secondary>=0?"蛙港送动力仓":r.othersToTown?"送镇仓":"留桶"),
                    (hub>=0?"留桶 → 蛙港送动力仓 → 送镇仓。":"留桶或送镇仓。")+"仅限筛选外的普通副产品。主线堵塞时原料留在出料桶。",q->apply(q,t,n,c->{
                        if(c.secondary>=0){c.secondary=HOLD;c.othersToTown=true;}
                        else if(c.othersToTown)c.othersToTown=false;
                        else if(hub>=0)c.secondary=hub;
                        else c.othersToTown=true;
                        c.secondFirst=false;
                    }));
            }
            String stationHelp="请站上领主本人放置的独立普通木桶，距离对应工厂桶不超过八格。可在商站另行登记班次。领主在线时生效。供料、出货二选一。";
            ui.add(Items.CHEST_MINECART,"发往脚下货桶",stationHelp,q->bind(q,t,n,false));
            if(n.in!=null)ui.add(Items.RAIL,"从脚下货桶取料",stationHelp+"\n只取本厂所需材料，和发货轮流执行。",q->bind(q,t,n,true));
            if(r.port!=null)ui.add(Items.SHEARS,"解除货桶","断开此货桶，原先发往货桶的线路转为手动。",q->apply(q,t,n,c->{
                c.seal=null;c.port=null;c.feed=false;if(c.target==PORT)c.target=HOLD;
            }));
            for(var entry:t.plots.entrySet()){
                int dest=entry.getKey();var other=entry.getValue();
                if(dest==tile||!plant(other)||other.plant==Plant.QUARRY||other.plant==Plant.POWER&&other.stage<3||!other.built)continue;
                ui.add(other.plant.icon(),"指定 → "+place(t,dest),other.plant.help+"\n仅发这家工厂可处理的普通原料，其余货品留在出料桶。目标 "+
                    t.spot(dest).toShortString(),q->{
                        if(t.plots.get(dest)==other&&other.built)apply(q,t,n,c->c.target=dest);
                    });
            }
        });
    }
}
