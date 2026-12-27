package dev.realm.frontier.world;

import static dev.realm.frontier.world.WorldLedger.*;
import static dev.realm.frontier.world.WorldLife.*;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import dev.realm.frontier.Frontier;
import dev.realm.frontier.Panel;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Player-operated docks. The only item owners are physical vanilla containers.
 * The world ledger never contains another redeemable copy of the cargo. */
public final class Port {
    private Port() {}
    static final String OWNER="RealmFreightOwner", SEAL="RealmFreightSeal";
    static void placed(BlockEvent.EntityPlaceEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!(e.getLevel() instanceof ServerLevel l)
            || l!=p.server.overworld()||p.isFakePlayer()||!e.getPlacedBlock().is(Blocks.BARREL))return;
        if(l.getBlockEntity(e.getPos()) instanceof BarrelBlockEntity b && b.getLootTable()==null
                && !b.getPersistentData().hasUUID(OWNER)&&!b.getPersistentData().hasUUID("RealmFrontierTown")) {
            b.getPersistentData().putUUID(OWNER,p.getUUID());
            b.getPersistentData().putUUID(SEAL,UUID.randomUUID());
            b.setChanged();
        }
    }
    private static String kind(int mode){return mode==1?"货站":"码头";}
    static BlockPos at(Dock d){return new BlockPos(d.x,d.y,d.z);}
    static BlockPos bin(Dock d){return new BlockPos(d.bx,d.by,d.bz);}
    private static boolean rail(ServerLevel l,BlockPos p){return l.hasChunkAt(p)&&l.getBlockState(p).is(BlockTags.RAILS);}
    /** Called only after payment and successful construction. Never claim an existing stockpile. */
    public static void commission(BarrelBlockEntity b,UUID owner){
        if(b.isRemoved()||b.getLootTable()!=null||!b.isEmpty()||b.getPersistentData().hasUUID("RealmFrontierTown"))return;
        b.getPersistentData().putUUID(OWNER,owner);
        b.getPersistentData().putUUID(SEAL,UUID.randomUUID());
        b.setChanged();
    }
    public static boolean inRange(BlockPos hub,BlockPos point){
        long dx=(long)hub.getX()-point.getX(), dz=(long)hub.getZ()-point.getZ();
        return dx*dx+dz*dz<=RANGE*RANGE;
    }
    public static boolean water(ServerLevel l,BlockPos p){
        if(!l.hasChunkAt(p)||!l.getFluidState(p.below()).is(FluidTags.WATER))return false;
        // Surface patch must be navigable, not waterlogged blocks or a single bucket.
        for(BlockPos k:BlockPos.betweenClosed(p.offset(-1,0,-1),p.offset(1,0,1)))
            if(!l.hasChunkAt(k)||!l.getBlockState(k).is(Blocks.WATER)||!l.isEmptyBlock(k.above()))return false;
        return true;
    }
    static boolean access(ServerPlayer p,BlockPos pos) {
        if(!Frontier.allowed(p,pos))return false;
        var c=IColonyManager.getInstance().getColonyByPosFromWorld(p.serverLevel(),pos);
        return c==null||c.getPermissions().hasPermission(p,Action.OPEN_CONTAINER);
    }
    private static BarrelBlockEntity own(ServerPlayer p,BlockPos pos){
        return barrel(p,pos,true);
    }
    public static BarrelBlockEntity barrel(ServerPlayer p,BlockPos pos,boolean local){
        if(!p.serverLevel().hasChunkAt(pos)||!(p.serverLevel().getBlockEntity(pos) instanceof BarrelBlockEntity b)
            ||b.getLootTable()!=null||b.isRemoved()||(local&&!b.stillValid(p))||b.getPersistentData().hasUUID("RealmFrontierTown")
            ||!b.getPersistentData().hasUUID(SEAL)||!b.getPersistentData().hasUUID(OWNER)
            ||!p.getUUID().equals(b.getPersistentData().getUUID(OWNER))||!access(p,pos)||!b.canOpen(p))return null;
        return b;
    }
    static BarrelBlockEntity verify(ServerPlayer p,Dock d){
        WorldLedger a=sim(p);
        if(d==null||!p.getUUID().equals(d.operator)||a.docks.get(d.key())!=d)return null;
        Town t=a.towns.get(d.town);
        if(!a.permitted(p.getUUID(),t,d.mode)||!admitted(a,p,t)||at(d).distSqr(p.blockPosition())>64
                ||!Frontier.allowed(p,at(d))||!(d.mode==1?rail(p.serverLevel(),at(d)):water(p.serverLevel(),at(d))))return null;
        var b=own(p,bin(d));
        return b!=null&&d.seal.equals(b.getPersistentData().getUUID(SEAL))?b:null;
    }
    public static void registerWharf(ServerPlayer p,BlockPos bin,BlockPos stop){
        Town t=sim(p).nearest(p.getBlockX(),p.getBlockZ());
        if(t==null||!near(p,t)||distance2(t,bin.getX(),bin.getZ())>RANGE*RANGE
            ||distance2(t,stop.getX(),stop.getZ())>RANGE*RANGE){
            say(p,"木桶、泊位和领主须在同一商站的 28 格内。货亭仍可手动收发货。");return;
        }
        register(p,t,2,bin,stop);
    }
    private static void register(ServerPlayer p,Town t,int mode){
        register(p,t,mode,null,null);
    }
    private static void register(ServerPlayer p,Town t,int mode,BlockPos requestedBin,BlockPos requestedStop){
        WorldLedger a=sim(p);
        if(!a.permitted(p.getUUID(),t,mode)||!admitted(a,p,t)){say(p,"当地未许可这项业务。");return;}
        if(a.lines.values().stream().anyMatch(r->p.getUUID().equals(r.operator)&&r.mode==mode&&(r.src==t.id||r.dst==t.id))){
            say(p,"该站仍有自动班次，先撤销再迁址。");return;
        }
        if(a.dispatch.values().stream().anyMatch(m->p.getUUID().equals(m.operator)&&m.mode==mode&&(m.src==t.id||m.dst==t.id))){
            say(p,"有未结运单，不能迁址。");return;
        }
        if(a.dock(p.getUUID(),t.id,mode)==null && a.docks.size()>=1024){say(p,"驿站数量已达上限。");return;}
        var l=p.serverLevel();var c=p.blockPosition();
        BlockPos holder=null;double best=Double.MAX_VALUE;
        for(BlockPos k:BlockPos.betweenClosed(c.offset(-4,-2,-4),c.offset(4,2,4))){
            if(requestedBin!=null&&!requestedBin.equals(k))continue;
            if(!l.hasChunkAt(k)||!l.getBlockState(k).is(Blocks.BARREL)||distance2(t,k.getX(),k.getZ())>RANGE*RANGE)continue;
            double dist=k.distSqr(c);
            if(dist<best&&own(p,k)!=null){holder=k.immutable();best=dist;}
        }
        if(holder==null){say(p,requestedBin!=null?"请站在货亭靠水的装货台上。检查桶的归属和权限。":"请靠近自己刚放的普通木桶。镇仓、旧桶、上锁和无权限的桶不可登记。");return;}
        BlockPos stop=null;best=Double.MAX_VALUE;
        for(BlockPos k:BlockPos.betweenClosed(holder.offset(-4,-2,-4),holder.offset(4,2,4))){
            if(requestedStop!=null&&!requestedStop.equals(k))continue;
            double dist=k.distSqr(c);
            if(dist>=best||dist>36||distance2(t,k.getX(),k.getZ())>RANGE*RANGE)continue;
            if((mode==1?rail(l,k):water(l,k)) && Frontier.allowed(p,k)){stop=k.immutable();best=dist;}
        }
        if(stop==null){say(p,mode==1?"木桶旁 4 格内需有原版铁轨。":"木桶旁 4 格内需有 3×3 开阔水面，中心至少两格深。");return;}
        var box=own(p,holder);
        if(box==null)return;
        Dock d=new Dock();d.town=t.id;d.mode=mode;d.operator=p.getUUID();
        d.x=stop.getX();d.y=stop.getY();d.z=stop.getZ();
        d.bx=holder.getX();d.by=holder.getY();d.bz=holder.getZ();
        d.seal=box.getPersistentData().getUUID(SEAL);
        a.docks.put(d.key(),d);dirty(p);
        say(p,t.name+kind(mode)+"已登记，站位 "+stop.toShortString()+"，转运桶 "+holder.toShortString());
    }
    static boolean myVehicle(Entity e,UUID player,int type){
        return e!=null && e.isAlive() && (type==1?e instanceof MinecartChest:e instanceof ChestBoat)
            && e.getPersistentData().hasUUID(OWNER)&&player.equals(e.getPersistentData().getUUID(OWNER));
    }
    private static boolean beside(Dock d,Entity e){
        return myVehicle(e,d.operator,d.mode) && e.distanceToSqr(Vec3.atCenterOf(at(d)))<=12.25;
    }
    private static void deploy(ServerPlayer p,Dock d){
        var l=p.serverLevel();var pos=at(d);
        if(verify(p,d)==null)return;
        Item cost=d.mode==1?Items.CHEST_MINECART:Items.OAK_CHEST_BOAT;
        if(count(p,cost)<1){say(p,"背包中缺少对应的原版载具。");return;}
        Entity e=d.mode==1?EntityType.CHEST_MINECART.create(l):EntityType.CHEST_BOAT.create(l);
        if(e==null)return;
        e.moveTo(d.x+.5,d.y+(d.mode==1?.1:1.0),d.z+.5,0,0);
        if(!l.noCollision(e)||!l.getEntities(e,e.getBoundingBox().inflate(.12)).isEmpty()){say(p,"站位被占用，请先移开人物或载具。");return;}
        e.getPersistentData().putUUID(OWNER,p.getUUID());
        e.setCustomName(Component.literal(sim(p).towns.get(d.town).name+" · "+(d.mode==1?"货车":"货船")));
        if(l.addFreshEntity(e))consume(p,cost,1);
    }
    private static List<Entity> vehicles(ServerPlayer p,Dock d){
        return p.serverLevel().getEntities(p,new AABB(at(d)).inflate(4),e->beside(d,e))
            .stream().sorted(Comparator.comparingDouble(e->e.distanceToSqr(Vec3.atCenterOf(at(d))))).toList();
    }
    private static int quantity(ItemStack s,ItemStack wanted){
        return s.isEmpty()?0:ItemStack.isSameItemSameComponents(s,wanted)?s.getCount():-1;
    }
    /** Only plain items, one stack to one slot. A full destination leaves the entire source untouched. */
    static boolean move(Container from,Container to,Item item,int n){
        if(from==to||item==Items.AIR||n<=0)return false;
        ItemStack stack=new ItemStack(item,n);
        Transfer plan=Transfer.plan(n,Math.min(stack.getMaxStackSize(),to.getMaxStackSize()),
            from.getContainerSize(),to.getContainerSize(), i->quantity(from.getItem(i),stack),
            i->to.canPlaceItem(i,stack)?quantity(to.getItem(i),stack):-1);
        if(plan==null)return false;
        from.setItem(plan.source(),stack.copyWithCount(plan.remaining()));
        to.setItem(plan.target(),stack.copyWithCount(plan.received()));
        from.setChanged();to.setChanged();
        return true;
    }
    static int lot(Container c,Goods g){
        if(item(g)==Items.AIR)return 0;
        int max=0;ItemStack example=new ItemStack(item(g));
        for(int i=0;i<c.getContainerSize();i++){
            var s=c.getItem(i);
            if(ItemStack.isSameItemSameComponents(example,s))max=Math.max(max,s.getCount());
        }
        return Math.min(16,max);
    }
    static void menu(ServerPlayer player,Town town) {
        Panel.open(player,town.name+" · 货站与港口",(p,u)->{
            back(u);WorldLedger a=sim(p);
            u.add(Items.CLOCK,"定期班次","查看公共班次，管理自动往返、回程货和市集结算。",s->Transit.board(s,town,0));
            if(!admitted(a,p,town)){u.info(Items.BARRIER,"边境关闭","请确认距离与通商政策。");return;}
            u.info(Items.BARREL,"开通一条线路","两端各放自己的木桶，旁边铺铁轨或留 3×3 水面，分别登记。在发站部署背包内的载具，把货放入木桶后装车。");
            u.add(Items.PAPER,"我的运单","查看车船和边境许可。",Port::list);
            for(int mode:List.of(1,2)){
                Dock d=a.dock(p.getUUID(),town.id,mode);
                String type=kind(mode);
                local(u,mode==1?Items.RAIL:Items.OAK_BOAT,d==null?"登记"+type:"迁移"+type,
                    "选择最近的本人木桶及旁边"+(mode==1?"铁轨。":"水域。")+"可在同一木桶同时登记两种站。",town,s->register(s,town,mode));
                if(d==null)continue;
                u.add(Items.BARREL,"办理"+type+"装卸","木桶 "+bin(d).toShortString()+"，站位 "+at(d).toShortString()+"。",s->station(s,d));
            }
            u.add(Items.WRITABLE_BOOK,"冒险公会","接单后可从目的地木桶按实物结算。",s->Guild.open(s,town));
        });
    }
    private static void station(ServerPlayer player,Dock d){
        Panel.open(player,kind(d.mode)+" · 站台",(p,u)->{
            WorldLedger a=sim(p);Town t=a.towns.get(d.town);
            u.add(Items.MAP,"返回站务","",s->menu(s,t));
            var box=verify(p,d);
            if(box==null){u.info(Items.BARRIER,"站位不可用","请核对许可、木桶 "+bin(d).toShortString()+"、轨道或水面 "+at(d).toShortString()+"，并站在两者 8 格内。");return;}
            u.add(d.mode==1?Items.CHEST_MINECART:Items.OAK_CHEST_BOAT,d.mode==1?"部署运输矿车":"部署橡木运输船",
                "将背包里的同型载具放到站位 "+at(d).toShortString()+"。仅经此部署的本人载具可以装卸。",s->deploy(s,d));
            var waiting=vehicles(p,d);
            if(waiting.isEmpty())u.info(Items.CLOCK,"等待到站","载具中心须在站位 3.5 格内。");
            for(var e:waiting.stream().limit(8).toList()){
                Manifest m=a.dispatch.get(e.getUUID());
                String label="车船 #"+e.getId();
                if(a.lines.containsKey(e.getUUID())){
                    u.add(Items.CLOCK,label+" · 自动班次","查看或暂停班次。",s->Transit.board(s,t,0));continue;
                }
                if(m==null)u.add(Items.HOPPER,"装货 · "+label,"选目的地与原料，扣除木桶内实物并放入当前车船。",s->choose(s,d,e,0));
                else if(m.dst==d.town)u.add(item(m.good),"卸货 · "+label,
                    "运单 #"+m.id+"，需一叠至少 "+m.count+" "+m.good.label+"。缺货或满仓时保留运单。",s->unload(s,d,e,m));
                else u.info(Items.PAPER,label+"已装货","运单 #"+m.id+" 前往"+a.towns.get(m.dst).name+"，需真实移动载具。");
            }
            for(Order o:a.orders)if(p.getUUID().equals(o.carrier)&&o.dst==t.id) {
                u.add(item(o.good),"从木桶履约 #"+o.id,"交付最多 "+o.left+" "+o.good.label+"，每件 "+o.rate+" 绿宝石。",s->settle(s,d,o));
            }
            u.info(Items.LEAD,"联运方法","点装货选目的站，可单次人工运输或设置平直往返班次。用同一桶换装或接入 Create 漏斗与传送带。");
        });
    }
    private static void choose(ServerPlayer player,Dock d,Entity e,int page){
        Panel.open(player,"装运 · 选择同类站点",(p,u)->{
            WorldLedger a=sim(p);
            u.add(Items.MAP,"返回站台","",s->station(s,d));
            var options=a.docks.values().stream().filter(other->other.operator.equals(d.operator)&&other.mode==d.mode&&other.town!=d.town).toList();
            if(options.isEmpty())u.info(Items.BARRIER,"无目的地","先去另一座城市登记同类站点。");
            if(page>0)u.add(Items.ARROW,"上一页","",s->choose(s,d,e,page-1));
            if((page+1)*30<options.size())u.add(Items.ARROW,"下一页","",s->choose(s,d,e,page+1));
            for(Dock to:options.stream().skip(page*30L).limit(30).toList()){
                Town t=a.towns.get(to.town);
                if(!a.route(d,to))u.info(Items.BARRIER,t.name,"边境、泊位或过境许可未通过。");
                else u.add(Items.COMPASS,t.name+" · "+kind(to.mode),"站位 "+at(to).toShortString()+"。需自备连续轨道或航道。",s->loadMenu(s,d,to,e));
            }
        });
    }
    static boolean authorized(ServerPlayer p,Dock d,Entity e) {
        return beside(d,e)&&e.level()==p.serverLevel()&&p.serverLevel().getEntity(e.getUUID())==e
            &&access(p,e.blockPosition())&&e.getPassengers().stream().allMatch(r->r==p);
    }
    private static void loadMenu(ServerPlayer player,Dock d,Dock to,Entity e){
        Panel.open(player,"货种 · 单批最多 16 件",(p,u)->{
            u.add(Items.MAP,"返回站台","",s->station(s,d));
            var box=verify(p,d);
            if(box==null||!authorized(p,d,e))return;
            Transit.offer(u,p,d,to,e);
            for(Goods g:GOODS){
                int n=lot(box,g);
                if(n==0){u.info(item(g),g.label+" · 缺货","先放入本人登记的木桶。");continue;}
                u.add(item(g),"装 "+n+" "+g.label,"装入 #"+e.getId()+"，运往"+sim(p).towns.get(to.town).name+"。",s->{
                    WorldLedger a=sim(s);var src=verify(s,d);
                    if(src==null||!authorized(s,d,e)||a.lines.containsKey(e.getUUID())||!a.mayBook(s.getUUID(),e.getUUID(),d,to)){
                        say(s,"车船不在、运单已满、已有货物或通行受限。");return;
                    }
                    if(!move(src,(Container)e,item(g),n)){say(s,"货物变动或车船已满，未装货。");return;}
                    Manifest m=a.issue(s.getUUID(),e.getUUID(),d,to,g,n);
                    dirty(s);say(s,"运单 #"+m.id+" 已装 "+n+" "+g.label+"。请将车船送到 "+at(to).toShortString());
                    s.closeContainer();
                });
            }
        });
    }
    private static void unload(ServerPlayer p,Dock d,Entity e,Manifest m){
        WorldLedger a=sim(p);var dst=verify(p,d);
        if(dst==null||!authorized(p,d,e)||!m.vehicle.equals(e.getUUID())||!a.cleared(m)||!d.operator.equals(m.operator)
                ||a.dock(m.operator,m.dst,m.mode)!=d){say(p,"未通过车船、站点或边境复核。");return;}
        if(!move((Container)e,dst,item(m.good),m.count)){say(p,"货物不足或木桶没有可用格。");return;}
        if(!a.closeManifest(m,p.getUUID(),d,m.count))throw new IllegalStateException("Validated receipt changed within one server action");
        a.towns.get(m.dst).note(a.step,"运单 #"+m.id+" 卸入"+kind(d.mode)+"私人货桶。");
        dirty(p);say(p,"运单 #"+m.id+" 已卸货。货物仍在木桶内，可交公会或转运。");
    }
    private static void settle(ServerPlayer p,Dock d,Order o){
        var box=verify(p,d);
        if(box==null||d.town!=o.dst)return;
        int n=Math.min(o.left,lot(box,o.good));
        if(n==0||!fits(p,Items.EMERALD,n*o.rate)){say(p,"木桶存货不足或背包已满。");return;}
        int source=-1;
        ItemStack wanted=new ItemStack(item(o.good));
        for(int i=0;i<box.getContainerSize();i++)if(quantity(box.getItem(i),wanted)>=n){source=i;break;}
        if(source<0)return;
        int amount=sim(p).deliver(o,p.getUUID(),n);
        if(amount==0){say(p,"订单或许可已失效，未取货。");return;}
        box.removeItem(source,n);box.setChanged();give(p,Items.EMERALD,amount);dirty(p);
        say(p,"公会核销 "+n+" 件，已付 "+amount+" 绿宝石。");
    }
    static void list(ServerPlayer player){
        Panel.open(player,"车船 · 在途单",(p,u)->{
            back(u);var a=sim(p);
            for(Manifest m:a.dispatch.values())if(p.getUUID().equals(m.operator)){
                Town t=a.towns.get(m.dst);Dock dock=a.dock(m.operator,m.dst,m.mode);
                String status=a.cleared(m)?"准行":"封锁";
                u.add(item(m.good),"#"+m.id+" · "+status+" · "+t.name,
                    m.count+" "+m.good.label+"，目的站 "+(dock==null?"不可用":at(dock).toShortString())+"。点击导航。",s->navigate(s,t));
                u.add(Items.BARRIER,"放弃 #"+m.id,"车船若损毁或货物丢失可撤单。不会补给、扣除或远程转移任何货物。",s->{
                    if(m.operator.equals(s.getUUID())&&a.dispatch.remove(m.vehicle,m))dirty(s);
                });
            }
        });
    }
    /** Only a vehicle under an active, suspended waybill is braked. Keep occupied boats
     * responsive for safe dismount. Final delivery always rechecks permissions independently. */
    static void border(EntityTickEvent.Pre event){
        Entity e=event.getEntity();
        if(!(e instanceof MinecartChest || e instanceof ChestBoat) || !(e.level() instanceof ServerLevel l)
                || l!=l.getServer().overworld())return;
        WorldLedger a=WorldStore.get(l.getServer()).sim;
        Line line=a.lines.get(e.getUUID());
        if(line!=null&&myVehicle(e,line.operator,line.mode)){
            Transit.tick(event,l,a,e,line);return;
        }
        Manifest m=a.dispatch.get(e.getUUID());
        if(m==null||!myVehicle(e,m.operator,m.mode)||a.cleared(m))return;
        Vec3 v=e.getDeltaMovement();
        if(v.horizontalDistanceSqr()>0){e.setDeltaMovement(0,v.y,0);e.hurtMarked=true;}
        if(!e.isVehicle() && (rail(l,e.blockPosition())||rail(l,e.blockPosition().below())||e.isInWater()))event.setCanceled(true);
    }
}
