package dev.realm.frontier.city;

import com.mojang.logging.LogUtils;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import dev.realm.frontier.Frontier;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

import static net.minecraft.world.level.block.Blocks.*;

/** A cursor counts stable blueprint entries, never the number of loaded/empty cells encountered. */
final class SiteBuild {
    private SiteBuild(){}
    private static final ThreadLocal<Boolean> BUSY=ThreadLocal.withInitial(()->false);
    private record Change(BlockPos getKey,BlockState getValue,BlockState prior) implements Map.Entry<BlockPos,BlockState>{
        @Override public BlockState setValue(BlockState ignored){throw new UnsupportedOperationException();}
        BlockPos anchor(){
            var b=getValue;
            if(b.getBlock() instanceof BedBlock&&b.getValue(BedBlock.PART)==BedPart.HEAD)
                return getKey.relative(b.getValue(BedBlock.FACING).getOpposite());
            if(b.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                &&b.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==DoubleBlockHalf.UPPER)return getKey.below();
            return getKey;
        }
        int phase(){
            if(getValue.isAir())return 0;
            if(getValue.getBlock() instanceof BedBlock||getValue.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF))return 3;
            if(getValue.getBlock() instanceof LadderBlock||getValue.getBlock() instanceof LanternBlock
                ||getValue.getBlock() instanceof TorchBlock||getValue.getBlock() instanceof BushBlock)return 2;
            return 1;
        }
    }

    /** Deterministic across reloads even when a template used a HashMap. Keep both bed halves together. */
    private static List<Map.Entry<BlockPos,BlockState>> schedule(TownBook.Town t,Charter.Site s){
        int next=s.union()?3:s.stage+1;
        BlockPos base=s.base(t);
        var after=s.union()&&!s.terraces?LegacyUnion.plan(base,Borough.style(t)):
            s.union()&&!s.paid?UnionDeck.plan(base,Borough.style(t)):
            Borough.draw(s.id,next,base,s.w*17,s.d*17,Borough.style(t));
        if(after.isEmpty())throw new IllegalArgumentException("empty plan "+s.id);
        Map<BlockPos,BlockState> before=s.stage==0||s.union()?Map.of():
            Borough.draw(s.id,s.stage,base,s.w*17,s.d*17,Borough.style(t));
        var changes=new ArrayList<Change>();
        for(var part:before.entrySet()){
            BlockPos pos=part.getKey();
            if(after.containsKey(pos))continue;
            // Keep the old paving, soil and water table. Never excavate a pit on expansion.
            if(pos.getY()==base.getY()-1)continue;
            if(part.getValue().hasBlockEntity()||!part.getValue().getFluidState().isEmpty())continue;
            changes.add(new Change(pos.immutable(),AIR.defaultBlockState(),part.getValue()));
        }
        for(var part:after.entrySet()){
            BlockPos pos=part.getKey();
            BlockState old=before.get(pos),wanted=part.getValue();
            if(old==wanted||old==null&&wanted.isAir())continue;
            if(old!=null&&old.hasBlockEntity()&&old.getBlock()==wanted.getBlock())continue;
            changes.add(new Change(pos.immutable(),wanted,old));
        }
        changes.sort(Comparator.comparingInt(Change::phase)
            .thenComparingInt(c->c.phase()==0?-c.getKey().getY():c.anchor().getY())
            .thenComparing(Change::anchor).thenComparingInt(c->c.anchor().equals(c.getKey())?0:1)
            .thenComparing(Change::getKey));
        if(changes.size()>250000)throw new IllegalArgumentException("district too large");
        for(Change c:changes){
            BlockPos p=c.getKey().subtract(base);
            if(p.getX()<0||p.getX()>=s.w*17||p.getZ()<0||p.getZ()>=s.d*17||p.getY()< -1||p.getY()>80)
                throw new IllegalArgumentException("outside reservation "+p);
        }
        return new ArrayList<>(changes);
    }

    private static boolean natural(BlockState b){
        return b.is(BlockTags.BASE_STONE_OVERWORLD)||b.is(GRASS_BLOCK)||b.is(DIRT)||b.is(COARSE_DIRT)
            ||b.is(PODZOL)||b.is(ROOTED_DIRT)||b.is(SAND)||b.is(RED_SAND)||b.is(GRAVEL)
            ||b.is(SANDSTONE)||b.is(RED_SANDSTONE)||b.is(CLAY)||b.is(MUD);
    }
    private static boolean permitted(ServerLevel w,ServerPlayer owner,BlockPos p){
        return Works.free(w,p)&&!Works.protectsSpawn(w,p)&&Frontier.allowed(owner,p);
    }
    private static boolean allowedOld(Change change,BlockState old,boolean ground){
        if(old.hasBlockEntity()||old.getBlock() instanceof AbstractCauldronBlock||!old.getFluidState().isEmpty()
            ||old.getBlock() instanceof CropBlock||old.is(FARMLAND)||old.is(NETHER_WART)||old.is(SUGAR_CANE)
            ||old.is(SWEET_BERRY_BUSH)||old.getBlock() instanceof SaplingBlock)return false;
        if(change.prior==null)return Works.clear(old)||ground&&natural(old);
        // Only the exact preceding material may be removed. Accept a previously cleared footprint.
        return old==change.prior||old.isAir();
    }
    private static boolean ready(ServerPlayer owner,TownBook.Town t,Charter.Site s,Villager v,boolean creative){
        var w=owner.serverLevel();
        if(owner.isFakePlayer()||!owner.isAlive()||owner.isSpectator()||!owner.mayBuild()||!owner.getUUID().equals(t.owner)
            ||w!=owner.server.overworld()||t.charter.at(s.key)!=s||creative&&(!owner.isCreative()||!t.charter.creative)
            ||v==null||v.level()!=w||!v.isAlive()||v.isSleeping()||v.isBaby()||v.isPassenger())return false;
        var d=v.blockPosition().subtract(s.base(t));
        return d.getX()>=-3&&d.getX()<s.w*17+3&&d.getZ()>=-3&&d.getZ()<s.d*17+3&&Math.abs(d.getY())<=6
            &&w.isPositionEntityTicking(v.blockPosition())&&permitted(w,owner,t.centre);
    }
    private static final class Bill {
        final Map<Item,Integer> take=new LinkedHashMap<>();
        int refunds;
        private void add(Item item,int n){take.merge(item,n,Integer::sum);}
        void count(Change c,BlockState old){
            BlockState b=c.getValue();
            if(b.isAir()||!c.anchor().equals(c.getKey()))return;
            if(b==old)return;
            if(b.is(WATER)||b.is(LAVA)){
                add(b.is(WATER)?Items.WATER_BUCKET:Items.LAVA_BUCKET,1);refunds++;
                return;
            }
            if(b.hasProperty(BlockStateProperties.WATERLOGGED)&&b.getValue(BlockStateProperties.WATERLOGGED)){
                add(Items.WATER_BUCKET,1);refunds++;
            }
            Item item=b.getBlock().asItem();
            if(b.is(FARMLAND)||b.is(DIRT_PATH))item=Items.DIRT;
            if(AllBlocks.GEARBOX.has(b)&&b.getValue(BlockStateProperties.AXIS)!=Direction.Axis.Y)item=AllItems.VERTICAL_GEARBOX.get();
            if(item==Items.AIR)throw new IllegalArgumentException("no supply for "+b);
            int units=b.getBlock() instanceof SlabBlock&&b.getValue(SlabBlock.TYPE)==SlabType.DOUBLE?2:1;
            if(b.getBlock()==old.getBlock()){
                int have=old.getBlock() instanceof SlabBlock&&old.getValue(SlabBlock.TYPE)==SlabType.DOUBLE?2:1;
                units=Math.max(0,units-have);
            }
            if(units>0)add(item,units);
        }
        List<ItemStack> returns(){return refunds==0?List.of():List.of(new ItemStack(Items.BUCKET,refunds));}
        String check(BarrelBlockEntity stock){
            var copy=new SimpleContainer(stock.getContainerSize());
            for(int i=0;i<stock.getContainerSize();i++)copy.setItem(i,stock.getItem(i).copy());
            if(Works.tradeBundle(copy,take,returns()))return null;
            for(var e:take.entrySet()){
                ItemStack wanted=new ItemStack(e.getKey());
                int need=e.getValue();
                for(int i=0;i<stock.getContainerSize();i++)
                    if(ItemStack.isSameItemSameComponents(stock.getItem(i),wanted))need-=stock.getItem(i).getCount();
                if(need>0)return "镇仓缺 "+wanted.getHoverName().getString()+" ×"+need;
            }
            return "请给返还的空桶留出仓位";
        }
    }

    /** Offer nearby safe waypoints. Wait for a normal walk, never teleport,
     * remove entities, handle a pet or interrupt an animal with a rider. */
    static void makeRoom(ServerLevel w,Villager builder,Entity blocked,BlockPos p){
        makeRoom(w,builder,blocked,p,Set.of());
    }
    static void makeRoom(ServerLevel w,Villager builder,Entity blocked,BlockPos p,Set<BlockPos> work){
        if(!(blocked instanceof net.minecraft.world.entity.Mob other)||other.isPassenger()||other.isVehicle()
            ||other.isLeashed()||other.isNoAi()||other.isSleeping()||!Works.free(w,p)||!EventHooks.canEntityGrief(w,builder))return;
        if(other instanceof Villager){
            if(!builder.getPersistentData().hasUUID(Works.STAMP)||!other.getPersistentData().hasUUID(Works.STAMP)
               ||!builder.getPersistentData().getUUID(Works.STAMP).equals(other.getPersistentData().getUUID(Works.STAMP)))return;
        }else if(!(other instanceof net.minecraft.world.entity.animal.Animal)||other.hasCustomName()
            ||other.isPersistenceRequired()||other instanceof net.minecraft.world.entity.OwnableEntity pet&&pet.getOwnerUUID()!=null)return;
        if(other.getNavigation().isInProgress())return;
        var clear=new LinkedHashSet<BlockPos>();
        for(int r:new int[]{3,5,7,10,13})for(Direction dir:Direction.Plane.HORIZONTAL){
            BlockPos at=p.relative(dir,r);
            for(BlockPos dest:List.of(at,at.above())){
                if(work.contains(dest)||work.contains(dest.above()))continue;
                if(w.hasChunkAt(dest)&&w.isPositionEntityTicking(dest)&&Works.free(w,dest)
                   &&w.getBlockState(dest.below()).isFaceSturdy(w,dest.below(),Direction.UP)
                   &&Works.clear(w.getBlockState(dest))&&Works.clear(w.getBlockState(dest.above())))
                   clear.add(dest);
            }
        }
        if(clear.isEmpty())return;
        var path=other.getNavigation().createPath(clear,0);
        if(path!=null&&path.canReach())other.getNavigation().moveTo(path,.87);
    }

    static String step(ServerPlayer owner,TownBook.Town t,Charter.Site s,Villager worker,boolean creative){
        ServerLevel w=owner.serverLevel();
        if(!w.getServer().isSameThread()||BUSY.get()||busy(w))return "另有施工，请稍候";
        BUSY.set(true);
        try{
            if(!ready(owner,t,s,worker,creative))return "请检查领主、工地、营造工与供给权限";
            if(!EventHooks.canEntityGrief(w,worker))return "此处禁止居民施工";
            var depot=Works.depot(w,t);
            if(depot==null)return "镇仓未加载或登记已变";
            if(s.stage>=s.goal())return null;
            if(s.work==null)s.work=schedule(t,s);
            if(s.cursor<0||s.cursor>s.work.size())return "工单进度与图纸不符";
            int start=s.cursor,end=Math.min(s.work.size(),start+(creative?600:48));
            if(end<s.work.size()&&end>start&&((Change)s.work.get(end)).anchor().equals(((Change)s.work.get(end-1)).anchor()))end--;
            var base=s.base(t);
            var bill=new Bill();
            var old=new LinkedHashMap<BlockPos,BlockState>();
            var next=new LinkedHashMap<BlockPos,BlockState>();
            for(int i=start;i<end;i++){
                var part=(Change)s.work.get(i);
                BlockPos p=part.getKey();
                if(!w.hasChunksAt(p.offset(-1,0,-1),p.offset(1,0,1)))return "请加载工地及边缘 · "+p.toShortString();
                if(!permitted(w,owner,p))return "工地进入受保护地界 · "+p.toShortString();
                var actual=w.getBlockState(p);
                if(!allowedOld(part,actual,p.getY()==base.getY()-1)||w.getBlockEntity(p)!=null)
                    return "请检查已有方块或容器 · "+p.toShortString()+" · "+actual.getBlock().getDescriptionId();
                if(part.getValue()==actual)continue;
                if(!part.getValue().isAir()){
                    var occupants=w.getEntities((Entity)null,new AABB(p),Entity::isAlive);
                    if(!occupants.isEmpty()){
                        // Don't shoo an animal into the very same pour. Retain the
                        // validated prefix, never half a bed or a paired block.
                        var excluded=new HashSet<BlockPos>();
                        for(int n=i;n<end;n++)excluded.add(s.work.get(n).getKey());
                        for(var e:occupants)makeRoom(w,worker,e,p,excluded);
                        if(i>start&&!part.anchor().equals(((Change)s.work.get(i-1)).anchor())){
                            end=i;
                            break;
                        }
                        return "请让开施工格 · "+p.toShortString()+" · "+occupants.getFirst().getType().getDescriptionId();
                    }
                }
                if(!creative){
                    bill.count(part,actual);
                    if(Works.slots(bill.take)>depot.getContainerSize()){
                        end=i;
                        bill=new Bill();
                        for(int prior=start;prior<end;prior++){
                            var c=(Change)s.work.get(prior);
                            if(old.containsKey(c.getKey()))bill.count(c,old.get(c.getKey()));
                        }
                        break;
                    }
                }
                old.put(p,actual);next.put(p,part.getValue());
            }
            if(end<=start&&start<s.work.size())return "本批材料超过仓容";
            if(!creative){
                String shortage=bill.check(depot);
                if(shortage!=null)return shortage;
            }
            for(var entry:old.entrySet()){
                BlockPos p=entry.getKey();
                BlockState b=entry.getValue();
                if(!b.isAir()&&(!b.canEntityDestroy(w,p,worker)||!EventHooks.onEntityDestroyBlock(worker,p,b)
                    ||CommonHooks.fireBlockBreak(w,owner.gameMode.getGameModeForPlayer(),owner,p,b).isCanceled()))
                    return "地界拒绝拆改 · "+p.toShortString();
            }
            if(!next.isEmpty()){
                String error=commit(owner,t,s,worker,creative,depot,old,next,bill);
                if(error!=null)return error;
            }
            s.cursor=end;
            if(end==s.work.size()){
                if(s.union()&&s.terraces&&!s.paid)s.paid=true;
                else s.stage=s.union()?3:s.stage+1;
                s.cursor=0;s.work=null;
            }
            TownBook.get(owner.server).setDirty();
            return null;
        }catch(RuntimeException ex){
            LogUtils.getLogger().error("District {} phase {} cursor {}",s.id,s.stage,s.cursor,ex);
            return "施工异常，检查图纸与地界 · "+s.id;
        }finally{BUSY.remove();}
    }
    private static boolean busy(ServerLevel w){
        return w.captureBlockSnapshots||w.restoringBlockSnapshots||!w.capturedBlockSnapshots.isEmpty();
    }
    private static String commit(ServerPlayer owner,TownBook.Town t,Charter.Site s,Villager v,boolean creative,
                                 BarrelBlockEntity depot,Map<BlockPos,BlockState> old,Map<BlockPos,BlockState> next,Bill bill){
        var w=owner.serverLevel();
        if(busy(w)||!ready(owner,t,s,v,creative)||Works.depot(w,t)!=depot)return "工地或镇仓已变化";
        var undo=new ArrayList<BlockSnapshot>();
        boolean paid=false;
        try{
            w.captureBlockSnapshots=true;
            try{
                for(var e:next.entrySet()){
                    var p=e.getKey();
                    if(!w.hasChunkAt(p)||w.getBlockState(p)!=old.get(p)||w.getBlockEntity(p)!=null
                        ||!w.setBlock(p,e.getValue(),Block.UPDATE_ALL|Block.UPDATE_KNOWN_SHAPE))
                        return "放置受阻 · "+p.toShortString();
                }
            }finally{
                w.captureBlockSnapshots=false;
                undo.addAll(w.capturedBlockSnapshots);
                w.capturedBlockSnapshots.clear();
            }
            if(undo.size()!=next.size())return "施工快照不符";
            for(var snap:undo){
                var p=snap.getPos();
                if(snap.getState()!=old.get(p)||snap.getCurrentState()!=next.get(p))return "施工格已变化";
                if(!snap.getCurrentState().isAir()&&(EventHooks.onBlockPlace(v,snap,Direction.UP)
                    ||EventHooks.onBlockPlace(owner,snap,Direction.UP)))return "领地禁止放置 · "+p.toShortString();
            }
            for(var e:next.entrySet()){
                var p=e.getKey();
                if(!w.hasChunkAt(p)||w.getBlockState(p)!=e.getValue())return "施工格已变化";
            }
            if(!ready(owner,t,s,v,creative)||Works.depot(w,t)!=depot)return "施工登记已变化";
            if(!creative&&!Works.tradeBundle(depot,bill.take,bill.returns()))return "镇仓物料已变化";
            paid=true;
        }finally{
            if(!paid){
                w.restoringBlockSnapshots=true;
                try{
                    for(var snap:undo.reversed())if(snap.getCurrentState()!=snap.getState()
                        &&!snap.restore(Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE))
                        LogUtils.getLogger().error("Cannot roll back district block {}",snap.getPos());
                }finally{w.restoringBlockSnapshots=false;}
            }
        }
        for(var snap:undo){
            var p=snap.getPos();
            try{
                var state=w.getBlockState(p);
                state.onPlace(w,p,snap.getState(),false);
                w.markAndNotifyBlock(p,w.getChunkAt(p),snap.getState(),state,snap.getFlags(),512);
            }catch(RuntimeException ex){
                LogUtils.getLogger().error("Post-commit notification failed at {}",p,ex);
            }
        }
        return null;
    }
}
