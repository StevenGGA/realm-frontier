package dev.realm.frontier.city;

import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.AABB;
import static dev.realm.frontier.city.CivicRules.*;
import static dev.realm.frontier.city.TownBook.*;

/** Disposable-world smoke check. Run once per load, after the centre's entities have joined. */
public final class TownProof {
    private static void click(ServerPlayer p,int id){
        require(p.containerMenu instanceof dev.realm.frontier.Panel&&p.containerMenu.clickMenuButton(p,id),"menu button "+id);
    }
    public static void zone(ServerPlayer p){
        Town t=TownBook.get(p.server).towns.values().iterator().next();
        var box=Works.depot(p.serverLevel(),t);
        require(box.isEmpty()&&!t.autonomy,"starting conditions");
        Town copy=new Town(t.seal,t.owner,t.centre,t.name);copy.region=t.region;
        copy.plots.put(SOUTH,t.plots.get(SOUTH));
        success(Works.survey(p.serverLevel(),copy,16,Zone.HOME,p),"housing site");
        require(Works.reserve(p.serverLevel(),copy,16,Zone.HOME,p)!=null,"estimate");
        var home=Works.plan(copy,16,Zone.HOME);
        clearFixture(p.serverLevel(),t,home,Residents.present(p.serverLevel(),t,t.people.get(t.governor)));
        supply(box,home);
        dev.realm.frontier.Frontier.tab(p,1);
        click(p,1);click(p,16);
        require(t.districts.get(16)==Zone.HOME&&!t.plots.containsKey(16),"reserve district only");
        // Opening a fresh panel preserves the one-action-per-tick guard on each menu.
        dev.realm.frontier.Frontier.tab(p,1);click(p,1);click(p,29);click(p,11);
        dev.realm.frontier.Frontier.tab(p,1);click(p,1);click(p,28);click(p,7);
        require(t.districts.get(11)==Zone.FIELD&&t.districts.get(7)==Zone.MILL,"plan field and workshop");
        City.government(p,t);click(p,0);require(t.autonomy,"self-government");
        dev.realm.frontier.Frontier.tab(p,1);click(p,1);
    }
    public static boolean complete(ServerPlayer p,boolean last){
        Town t=TownBook.get(p.server).towns.values().iterator().next();
        var box=Works.depot(p.serverLevel(),t);
        var r=t.people.get(t.governor);
        var home=t.plots.get(16);
        if(home==null||!home.built){
            require(!last,"autonomy: home="+(home!=null)+" job="+r.job+" task="+r.task+" status="+t.notice);
            return false;
        }
        require(Works.intact(p.serverLevel(),t,16,Zone.HOME)&&Residents.beds(p.serverLevel(),t).size()==3
            &&box.isEmpty()&&r.experience.getOrDefault(Job.BUILD,0)>0,"built house, payment and skill gain");
        require(home.quarterTurns==3 && home.stage==1 && Works.level(t)==1,"street facing and opening rank");
        t.autonomy=false;
        int x=t.centre.getX(),z=t.centre.getZ();
        box.setItem(0,new ItemStack(Items.WHEAT,12));
        require(City.transferGrain(p.serverLevel(),p.getUUID(),x+1,z,0,1)==0,"no cross-site transfer");
        require(City.transferGrain(p.serverLevel(),p.getUUID(),x,z,0,1)==3&&Works.stock(box,Items.WHEAT)==9,"surplus");
        require(City.transferGrain(p.serverLevel(),p.getUUID(),x,z,3,1)==0,"reserve protection");
        require(Works.trade(box,java.util.Map.of(Items.WHEAT,3),null,0),"consume wheat");
        require(City.transferGrain(p.serverLevel(),p.getUUID(),x,z,3,2)==-3&&Works.stock(box,Items.WHEAT)==9,"replenish");
        System.out.println("REALM_LAB grain owner and site + reserve + export and replenish");
        require(Works.trade(box,java.util.Map.of(Items.WHEAT,9),null,0),"return test grain");
        p.closeContainer();return true;
    }
    private static void supply(BarrelBlockEntity box,Works.Design d){
        require(box.isEmpty(),"fixture must not replace resources");
        int slot=0;
        for(var entry:d.cost().entrySet()){
            var item=entry.getKey();
            if(item==Items.OAK_LOG)item=Items.SPRUCE_LOG;
            if(item==Items.OAK_PLANKS)item=Items.SPRUCE_PLANKS;
            for(int left=entry.getValue();left>0;){
                int n=Math.min(left,item.getDefaultMaxStackSize());
                require(slot<box.getContainerSize(),"budget overflow");
                box.setItem(slot++,new ItemStack(item,n));left-=n;
            }
        }
        box.setChanged();
    }
    // Only in the temporary lab. Keep the actor in place and move incidental occupants of
    // the exact work cells to dry, unoccupied ground in the central, non-buildable lot.
    private static void clearFixture(ServerLevel w,Town t,Works.Design plan,Entity actor){
        for(var pos:plan.blocks().keySet()){
            var cell=new AABB(pos);
            for(var e:w.getEntities((Entity)null,cell,Entity::isAlive)){
                if(e==actor)continue; // the production occupancy check still applies to the builder
                require((e instanceof Mob || e instanceof ItemEntity || e instanceof ExperienceOrb)
                    &&!e.isPassenger()&&!e.isVehicle(),"unexpected occupant "+e.getType()+" at "+pos);
                var target=waitingSpace(w,t.centre,e);
                require(target!=null,"no safe waiting space for "+e.getType()+" at "+pos);
                if(e instanceof Mob mob)mob.getNavigation().stop();
                e.teleportTo(target.getX()+.5,target.getY(),target.getZ()+.5);
                require(!e.getBoundingBox().intersects(cell),"occupant did not move at "+pos);
                System.out.println("REALM_LAB moved "+e.getType()+" off work cell "+pos+" to "+target);
            }
        }
    }
    private static BlockPos waitingSpace(ServerLevel w,BlockPos centre,Entity e){
        for(int dy:new int[]{0,1,-1,2,-2})for(int dx=-6;dx<=6;dx++)for(int dz=-6;dz<=6;dz++){
            if(Math.max(Math.abs(dx),Math.abs(dz))<4)continue;
            var feet=centre.offset(dx,dy,dz);
            var base=feet.below();
            if(!w.hasChunkAt(feet)||!w.getBlockState(base).isFaceSturdy(w,base,Direction.UP))continue;
            var bounds=e.getBoundingBox().move(feet.getX()+.5-e.getX(),feet.getY()-e.getY(),feet.getZ()+.5-e.getZ());
            if(w.noCollision(e,bounds)&&!w.containsAnyLiquid(bounds)&&w.getEntities(e,bounds,Entity::isAlive).isEmpty())
                return feet;
        }
        return null;
    }
    private static void handBuild(ServerPlayer p,Town t,int tile,Zone z,int step){
        var w=p.serverLevel();
        var box=Works.depot(w,t);
        if(!t.plots.containsKey(tile)){
            success(Works.survey(w,t,tile,z,p),"manual lot "+tile);
            require(Works.reserve(w,t,tile,z,p)!=null,"reserve "+tile);
        }
        Plot plot=t.plots.get(tile);
        require(plot.zone==z&&plot.stage==step-1,"requested stage "+tile);
        if(step>1) {
            success(Works.upgrade(w,t,tile,p),"upgrade "+tile);
            require(Works.intact(w,t,tile,z),"old building remains in use");
        }
        var plan=Works.plan(t,tile,z);
        var pos=t.spot(tile).east(10).north(3);
        p.teleportTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5);
        if(step>1){
            var before=Works.completed(t,tile);
            require(Residents.operate(w,t,tile,Job.BUILD,p)!=null&&plot.stage==step-1&&plot.upgrading,"reject unpaid upgrade");
            for(var old:before.blocks().keySet())require(!plan.blocks().containsKey(old),"overlap");
        }
        supply(box,plan);
        clearFixture(w,t,plan,p);
        if(tile==16&&step==3) {
            // The eastern face of a rotated tower includes this point. Never wall in a player.
            var inside=t.spot(tile).east(7).north(6);
            require(plan.blocks().containsKey(inside),"rotated tower footprint");
            p.teleportTo(inside.getX()+.5,inside.getY(),inside.getZ()+.5);
            require(Residents.operate(w,t,tile,Job.BUILD,p)!=null&&plot.stage==2&&Works.canAfford(box,plan)
                &&w.getBlockState(inside).isAir(),"blocked tower must not charge");
            p.teleportTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5);
            System.out.println("REALM_LAB PASS occupied tower refused without debit");
        }
        success(Residents.operate(w,t,tile,Job.BUILD,p),"build "+tile+" phase "+step);
        if(z==Zone.FIELD)require(Works.trade(box,java.util.Map.of(Items.BUCKET,1),null,0),"one bucket returned");
        require(plot.stage==step&&plot.built&&!plot.upgrading&&box.isEmpty()&&Works.intact(w,t,tile,z),"intact and paid "+tile);
        System.out.println("REALM_LAB paid build "+tile+" "+z+" stage="+step+" debit="+plan.cost());
    }
    public static void grow(ServerPlayer p) {
        var w=p.serverLevel(); TownBook book=TownBook.get(p.server);
        Town t=book.towns.values().iterator().next();
        require(Works.upgrade(w,t,16,p)!=null,"locked upgrade at town level 1");
        handBuild(p,t,11,Zone.FIELD,1);
        handBuild(p,t,7,Zone.MILL,1);
        require(Works.level(t)==2,"market town");
        handBuild(p,t,16,Zone.HOME,2);
        require(Residents.beds(w,t).size()==5,"two extra beds in annex");
        handBuild(p,t,13,Zone.ROAD,1);
        handBuild(p,t,18,Zone.HOME,1);
        require(t.plots.get(16).type!=t.plots.get(18).type&&Works.level(t)==3,"second model, chartered city");
        handBuild(p,t,16,Zone.HOME,3);
        handBuild(p,t,7,Zone.MILL,2);
        handBuild(p,t,7,Zone.MILL,3);
        var box=Works.depot(w,t);
        box.setItem(0,new ItemStack(Items.WHEAT,9));
        success(Residents.operate(w,t,7,Job.BAKE,p),"large mill");
        require(Works.stock(box,Items.BREAD)==3&&Works.stock(box,Items.WHEAT)==0,"three batches from nine wheat");
        book.setDirty();
        var data=book.save(new net.minecraft.nbt.CompoundTag(),w.registryAccess());
        var copy=TownBook.load(data,w.registryAccess()).towns.get(t.seal);
        require(copy.stride==17&&copy.region==t.region&&copy.plots.get(16).stage==3&&copy.plots.get(16).quarterTurns==3
            &&Works.level(copy)==3&&Residents.beds(w,copy).size()==9,"town layout and beds after save roundtrip");
        System.out.println("REALM_LAB PASS town stages 1/2/3 + two designs + 9 beds + 9 wheat -> 3 bread + NBT roundtrip");
    }
    private static final int SOUTH = 17;
    private TownProof() {}

    private static void require(boolean condition,String step) {
        if (!condition) throw new AssertionError("TownProof: "+step);
    }
    private static void success(String error,String step) {
        require(error==null,step+" / "+error);
    }

    // Use the exact server callbacks behind the folio without widening production visibility.
    private static void callback(String name,Class<?>[] types,Object... args) {
        try {
            Method method=City.class.getDeclaredMethod(name,types);
            method.setAccessible(true);
            method.invoke(null,args);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            throw new AssertionError("TownProof: "+name,ex);
        }
    }

    public static void check(ServerPlayer p,BlockPos centre,boolean reload) {
        require(p.server.isSameThread(),"server thread required");
        ServerLevel level=p.serverLevel();
        require(level==p.server.overworld() && level.isPositionEntityTicking(centre),"overworld not ticking at centre");
        TownBook book=TownBook.get(p.server);
        if (!reload) {
            require(book.towns.isEmpty(),"refusing to modify a world with existing towns");
            require(p.blockPosition().equals(centre.north(2)),"player must be two blocks north");
            success(Works.survey(level,centre,1,2,p),"camp clearance");
            BlueprintProof.verify();
            var inventory=p.getInventory();
            int slot=inventory.getFreeSlot();
            require(slot>=0 && slot<inventory.items.size() && inventory.getItem(slot).isEmpty(),"no free main slot");
            int initial=Works.stock(inventory,Items.BARREL);
            inventory.setItem(slot,new ItemStack(Items.BARREL));
            require(Works.stock(inventory,Items.BARREL)==initial+1,"supply one barrel");
            callback("found",new Class<?>[]{ServerPlayer.class,BlockPos.class,Town.class},p,centre,null);
            require(Works.stock(inventory,Items.BARREL)==initial,"barrel must be paid exactly once");
        }
        require(book.towns.size()==1 && City.home(p).filter(centre::equals).isPresent(),"one owned registered town");
        Town t=book.towns.values().iterator().next();
        require(t.owner.equals(p.getUUID()) && t.centre.equals(centre) && book.towns.get(t.seal)==t,"town identity");
        BarrelBlockEntity box=Works.depot(level,t);
        require(box!=null,"barrel and ledger seal must match");
        if (!reload) {
            require(box.isEmpty() && t.people.isEmpty() && t.plots.isEmpty(),"new depot and town must be empty");
            box.setItem(0,new ItemStack(Items.WHITE_BED));
            box.setItem(1,new ItemStack(Items.BREAD,3));

            box.setChanged();
            String message=Works.shelter(p,t);
            require(Works.campReady(level,t),"camp bed / "+message);
            require(Works.campReady(level,t) && Works.stock(box,Items.WHITE_BED)==0 && Works.stock(box,Items.BREAD)==3,
                "one real bed without charging bread");
            success(Residents.arrive(level,t,null),"first settler");
            require(Works.stock(box,Items.BREAD)==0 && box.isEmpty(),"settlement payment");
            callback("reserve",new Class<?>[]{ServerPlayer.class,Town.class,int.class,Zone.class},p,t,SOUTH,Zone.ROAD);
            require(t.plots.containsKey(SOUTH) && !t.plots.get(SOUTH).built && box.isEmpty(),
                "order recorded without prepayment");
        }
        require(Works.campReady(level,t) && Residents.beds(level,t).size()==1,"camp bed present");
        require(t.people.size()==1 && t.living()==1 && t.governor!=null,"one living governor");
        Person settler=t.people.get(t.governor);
        require(settler!=null && settler.job==Job.BUILD,"governor is a builder");
        Villager worker=Residents.present(level,t,settler);
        require(worker!=null && settler.id.equals(worker.getUUID()),"registered villager entity missing or not ticking");
        Plot road=t.plots.get(SOUTH);
        require(t.plots.size()==1 && road!=null && road.zone==Zone.ROAD,"one road order");
        if (!reload) {
            var plan=Works.plan(t,SOUTH,Zone.ROAD);
            supply(box,plan);
            BlockPos approach=t.spot(SOUTH).north(7).east(4);
            worker.teleportTo(approach.getX()+0.5,approach.getY(),approach.getZ()+0.5);
            clearFixture(level,t,plan,worker);
            success(Residents.operate(level,t,SOUTH,Job.BUILD,worker),"settler road construction");
            book.setDirty();
        }
        require(road.built && Works.intact(level,t,SOUTH,Zone.ROAD),"seventeen-block road and completion recorded");
        require(box.isEmpty() && Works.depot(level,t)==box,"no stock duplication or depot substitution");
    }
}
