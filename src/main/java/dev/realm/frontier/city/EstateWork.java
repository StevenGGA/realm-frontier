package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import static net.minecraft.world.level.block.Blocks.*;

/** One bounded interaction per visit. There is no accrued yield or virtual herd. */
final class EstateWork {
    final EstatePlans a;
    final ServerLevel w;
    final TownBook.Town town;
    final BarrelBlockEntity depot;
    final Villager worker;
    private EstateWork(EstatePlans a,ServerLevel w,TownBook.Town t,BarrelBlockEntity depot,Villager v){
        this.a=a;this.w=w;this.town=t;this.depot=depot;this.worker=v;
    }
    static boolean perform(EstatePlans a,ServerLevel w,TownBook.Town t,BarrelBlockEntity depot,Villager v){
        EstateWork job=new EstateWork(a,w,t,depot,v);
        return switch(a.id){
            case "A01","A02","A03","A04","A05","A06"->job.farm();
            case "A07"->job.forest();
            case "A08","A09","A10","A11","A12"->job.herd();
            case "A13"->job.honey();
            case "A15"->job.compost();
            case "A16"->false; // Only Plant.QUARRY may draw stone.
            default->EstateKitchen.visit(job);
        };
    }
    boolean may(BlockPos p){return EstatePlans.permitted(w,p);}
    int stock(Item i){return Works.stock(depot,i);}
    boolean exchange(Map<Item,Integer> take,List<ItemStack> give){return Works.tradeBundle(depot,take,give);}
    private boolean fits(Map<Item,Integer> take,List<ItemStack> give){
        SimpleContainer copy=new SimpleContainer(depot.getContainerSize());
        for(int i=0;i<copy.getContainerSize();i++)copy.setItem(i,depot.getItem(i).copy());
        return Works.tradeBundle(copy,take,give);
    }
    private boolean change(BlockPos pos,BlockState before,BlockState after,Map<Item,Integer> take,List<ItemStack> give){
        if(!may(pos)||!fits(take,give)||w.getBlockState(pos)!=before||!w.setBlock(pos,after,3))return false;
        if(exchange(take,give))return true;
        w.setBlock(pos,before,3);
        return false;
    }
    private record Seed(Block plant,Item item){}
    private Seed seed(BlockPos pos){
        return switch(a.id){
            case "A02"->(pos.getX()-a.base.getX())%2==0?new Seed(CARROTS,Items.CARROT):new Seed(POTATOES,Items.POTATO);
            case "A03"->new Seed(SWEET_BERRY_BUSH,Items.SWEET_BERRIES);
            case "A04"->new Seed(SUGAR_CANE,Items.SUGAR_CANE);
            case "A05"->new Seed(NETHER_WART,Items.NETHER_WART);
            case "A06"->new Seed(BEETROOTS,Items.BEETROOT_SEEDS);
            default->new Seed(WHEAT,Items.WHEAT_SEEDS);
        };
    }
    private boolean mature(BlockState b){
        if(b.getBlock() instanceof CropBlock crop)return crop.isMaxAge(b);
        if(b.is(NETHER_WART))return b.getValue(NetherWartBlock.AGE)==3;
        return b.is(SWEET_BERRY_BUSH)&&b.getValue(SweetBerryBushBlock.AGE)==3;
    }
    private boolean farm(){
        var beds=a.beds();
        // Rotate the starting bed without storing an artificial growth clock.
        Collections.rotate(beds,w.getRandom().nextInt(Math.max(1,beds.size())));
        for(BlockPos pos:beds){
            if(!may(pos))continue;
            Seed seed=seed(pos);
            BlockState old=w.getBlockState(pos);
            if(!old.is(seed.plant))continue;
            if(old.is(SUGAR_CANE)){
                BlockPos top=pos.above();
                if(!w.getBlockState(top).is(SUGAR_CANE))continue;
                if(w.getBlockState(top.above()).is(SUGAR_CANE))top=top.above();
                if(w.getBlockState(top.above()).is(SUGAR_CANE))continue;
                BlockState stem=w.getBlockState(top);
                return change(top,stem,AIR.defaultBlockState(),Map.of(),Block.getDrops(stem,w,top,null,worker,ItemStack.EMPTY));
            }
            if(!mature(old))continue;
            if(old.is(SWEET_BERRY_BUSH))
                return change(pos,old,old.setValue(SweetBerryBushBlock.AGE,1),Map.of(),
                    List.of(new ItemStack(Items.SWEET_BERRIES,2+w.random.nextInt(2))));
            List<ItemStack> drops=new ArrayList<>();
            boolean reserved=false;
            for(ItemStack stack:Block.getDrops(old,w,pos,null,worker,ItemStack.EMPTY)){
                var drop=stack.copy();
                if(!reserved&&drop.is(seed.item)&&PlantLogistics.plain(drop)){drop.shrink(1);reserved=true;}
                if(!drop.isEmpty())drops.add(drop);
            }
            // A poor roll has to borrow a real seed from the warehouse to replant.
            if(drops.isEmpty()&&!reserved)continue;
            return change(pos,old,seed.plant.defaultBlockState(),reserved?Map.of():Map.of(seed.item,1),drops);
        }
        for(BlockPos pos:beds){
            if(!may(pos)||!w.isEmptyBlock(pos))continue;
            Seed seed=seed(pos);
            var young=seed.plant.defaultBlockState();
            if(young.canSurvive(w,pos)&&stock(seed.item)>0)
                return change(pos,w.getBlockState(pos),young,Map.of(seed.item,1),List.of());
        }
        return false;
    }

    private ItemStack tool(boolean axe){
        for(int slot=0;slot<depot.getContainerSize();slot++){
            var stack=depot.getItem(slot);
            if((axe?stack.is(ItemTags.AXES):stack.is(Items.SHEARS))&&stack.isDamageableItem()
                &&!stack.isEnchanted()&&!stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME))return stack;
        }
        return ItemStack.EMPTY;
    }
    private void wear(ItemStack tool,int amount){
        tool.hurtAndBreak(amount,w,worker,item->{});depot.setChanged();
    }
    private boolean natural(BlockState st){
        return st.is(BIRCH_LEAVES)&&!st.getValue(LeavesBlock.PERSISTENT);
    }
    private boolean fell(BlockPos root,ItemStack axe){
        List<BlockState> trunk=new ArrayList<>();
        for(int i=0;i<9;i++){
            BlockPos p=root.above(i);
            BlockState b=w.getBlockState(p);
            if(!b.is(BIRCH_LOG))break;
            if(!may(p)||b.getValue(RotatedPillarBlock.AXIS)!=net.minecraft.core.Direction.Axis.Y)return false;
            trunk.add(b);
        }
        int n=trunk.size();
        if(n<4||n>8||axe.getMaxDamage()-axe.getDamageValue()<n||!natural(w.getBlockState(root.above(n))))return false;
        // Refuse attached beams, treehouses, adjacent trunks and hand-placed leaves.
        int foliage=0;
        for(int dy=0;dy<=n;dy++)for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            if(dx==0&&dz==0)continue;
            BlockState side=w.getBlockState(root.offset(dx,dy,dz));
            if(natural(side))foliage++;
            else if(!side.isAir()&&!side.is(SHORT_GRASS)&&!side.is(FERN))return false;
        }
        if(foliage<5)return false;
        var logs=new ArrayList<ItemStack>();
        for(int i=0;i<n;i++)logs.addAll(Block.getDrops(trunk.get(i),w,root.above(i),null,worker,axe));
        var cost=Map.of(Items.BIRCH_SAPLING,1);
        if(logs.isEmpty()||!fits(cost,logs))return false;
        int done=0;
        for(int i=n-1;i>=0;i--){
            var p=root.above(i);
            var next=i==0?BIRCH_SAPLING.defaultBlockState():AIR.defaultBlockState();
            if(w.getBlockState(p)!=trunk.get(i)||!w.setBlock(p,next,3))break;
            done++;
        }
        if(done!=n||!exchange(cost,logs)){
            for(int i=n-done;i<n;i++)w.setBlock(root.above(i),trunk.get(i),3);
            return false;
        }
        wear(axe,n);
        return true;
    }
    private boolean forest(){
        var roots=a.trees();
        var axe=tool(true);
        for(BlockPos root:roots)
            if(!axe.isEmpty()&&may(root)&&w.getBlockState(root).is(BIRCH_LOG)&&fell(root,axe))return true;
        if(pickup(Items.BIRCH_SAPLING))return true;
        if(stock(Items.BIRCH_SAPLING)==0)return false;
        for(BlockPos p:roots){
            var sapling=BIRCH_SAPLING.defaultBlockState();
            if(may(p)&&w.isEmptyBlock(p)&&sapling.canSurvive(w,p))
                return change(p,w.getBlockState(p),sapling,Map.of(Items.BIRCH_SAPLING,1),List.of());
        }
        return false;
    }
    private AABB bounds(){
        return new AABB(a.base.getX(),a.base.getY()-0.1,a.base.getZ(),
            a.base.getX()+a.width,a.base.getY()+2.5,a.base.getZ()+a.depth);
    }
    private boolean pickup(Item item){
        var region=bounds();
        for(ItemEntity e:w.getEntitiesOfClass(ItemEntity.class,region)){
            var stack=e.getItem();
            if(!region.contains(e.position())||!e.isAlive()||e.getOwner()!=null||e.getTarget()!=null||!may(e.blockPosition())
                ||!stack.is(item)||!PlantLogistics.plain(stack))continue;
            if(a.id.equals("A11")&&!a.inPen(e.blockPosition()))continue;
            if(!exchange(Map.of(),List.of(stack.copy())))return false;
            e.discard();return true;
        }
        return false;
    }
    private boolean accepts(Animal animal){
        if(!animal.isAlive()||animal.isBaby()||animal.isVehicle()||animal.isPassenger()||animal.isLeashed()||!may(animal.blockPosition()))return false;
        return switch(a.id){
            case "A08"->animal instanceof Cow;
            case "A09"->animal instanceof Sheep;
            case "A10"->animal instanceof Pig;
            case "A11"->animal instanceof Chicken;
            case "A12"->animal instanceof Horse h&&h.isTamed()&&town.owner.equals(h.getOwnerUUID())&&h.getHealth()>=h.getMaxHealth();
            default->false;
        };
    }
    private boolean herd(){
        for(BlockPos p:a.fenceLine()){
            if(!may(p))return false;
            var b=w.getBlockState(p);
            if(p.equals(a.at(a.x,0,a.rail()))){
                if(!b.is(OAK_FENCE_GATE)||b.getValue(FenceGateBlock.OPEN))return false;
            }else if(!b.is(BlockTags.FENCES))return false;
        }
        if(a.id.equals("A11")&&pickup(Items.EGG))return true;
        var herd=w.getEntitiesOfClass(Animal.class,bounds(),animal->a.inPen(animal.blockPosition()));
        var brood=new ArrayList<Animal>();
        long now=w.getGameTime();
        for(Animal animal:herd){
            if(!accepts(animal))continue;
            if(animal instanceof Cow){
                var data=animal.getPersistentData();
                if(data.getLong("RealmNextMilk")<=now&&exchange(Map.of(Items.BUCKET,1),List.of(new ItemStack(Items.MILK_BUCKET)))){
                    data.putLong("RealmNextMilk",now+1200);return true;
                }
            }
            if(animal instanceof Sheep sheep&&sheep.readyForShearing()){
                ItemStack shears=tool(false);
                if(!shears.isEmpty()&&freeSlot()){
                    var wool=sheep.onSheared(null,shears,w,sheep.blockPosition());
                    if(wool.isEmpty())continue;
                    if(!exchange(Map.of(),wool))for(ItemStack stack:wool)sheep.spawnAtLocation(stack);
                    wear(shears,1);return true;
                }
            }
            if(animal.getAge()==0&&animal.canFallInLove())brood.add(animal);
        }
        if(herd.size()>=4+2*a.stage||brood.size()<2||herd.stream().anyMatch(Animal::isInLove))return false;
        Item feed=switch(a.id){
            case "A10"->Items.CARROT;case "A11"->Items.WHEAT_SEEDS;case "A12"->Items.GOLDEN_CARROT;default->Items.WHEAT;};
        Animal first=brood.getFirst(),second=brood.get(1);
        if(first.getType()!=second.getType()||!first.isFood(new ItemStack(feed))||!second.isFood(new ItemStack(feed))
            ||!exchange(Map.of(feed,2),List.of()))return false;
        first.setInLove(null);second.setInLove(null);
        return true;
    }
    private boolean freeSlot(){
        for(int slot=0;slot<depot.getContainerSize();slot++)if(depot.getItem(slot).isEmpty())return true;
        return false;
    }
    private boolean honey(){
        for(BlockPos station:a.stations()){
            var pos=station.above(2);
            if(!may(pos))continue;
            var b=w.getBlockState(pos);
            if(!b.is(BEEHIVE)||b.getValue(BeehiveBlock.HONEY_LEVEL)!=5||!CampfireBlock.isSmokeyPos(w,pos))continue;
            var empty=b.setValue(BeehiveBlock.HONEY_LEVEL,0);
            if(stock(Items.GLASS_BOTTLE)>0)
                return change(pos,b,empty,Map.of(Items.GLASS_BOTTLE,1),List.of(new ItemStack(Items.HONEY_BOTTLE)));
            var shears=tool(false);
            if(!shears.isEmpty()&&change(pos,b,empty,Map.of(),List.of(new ItemStack(Items.HONEYCOMB,3)))){
                wear(shears,1);return true;
            }
        }
        return false;
    }
    private boolean compost(){
        for(BlockPos pos:a.stations()){
            if(!may(pos))continue;
            var b=w.getBlockState(pos);
            if(!b.is(COMPOSTER))continue;
            int level=b.getValue(ComposterBlock.LEVEL);
            if(level==8)return change(pos,b,b.setValue(ComposterBlock.LEVEL,0),Map.of(),List.of(new ItemStack(Items.BONE_MEAL)));
            if(level>=7||stock(Items.WHEAT_SEEDS)<=24)continue;
            for(int i=0;i<depot.getContainerSize();i++){
                ItemStack seed=depot.getItem(i);
                if(!seed.is(Items.WHEAT_SEEDS)||!PlantLogistics.plain(seed))continue;
                int n=seed.getCount();
                ComposterBlock.insertItem(worker,b,w,seed,pos);
                if(seed.getCount()!=n){depot.setChanged();return true;}
            }
        }
        return false;
    }
}
