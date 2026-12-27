package dev.realm.frontier.city;

import com.mojang.logging.LogUtils;
import dev.realm.frontier.Frontier;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import static net.minecraft.world.level.block.Blocks.*;

/** One server-thread transaction for the pier ledger's already-owned cells. No loot or free drops. */
final class PierPlacement {
    private PierPlacement(){}
    private static final ThreadLocal<Set<BlockPos>> ACTIVE=new ThreadLocal<>();
    static boolean editing(){return ACTIVE.get()!=null;}
    static boolean editing(BlockPos pos){var cells=ACTIVE.get();return cells!=null&&cells.contains(pos);}

    private record Exchange(ItemStack[] before,ItemStack[] after,String issue){
        static Exchange failed(String why){return new Exchange(null,null,why);}
    }

    static String shortage(Container depot,Map<Item,Integer> take,Map<Item,Integer> give){
        return quote(depot,take,give).issue;
    }
    private static boolean valid(Map<Item,Integer> amounts){
        if(amounts==null)return false;
        for(var e:amounts.entrySet())
            if(e.getKey()==null||e.getKey()==Items.AIR||e.getValue()==null||e.getValue()<=0)return false;
        return true;
    }
    /** All stacks are detached copies. Empty the smallest matching stacks first to free return slots. */
    private static Exchange quote(Container box,Map<Item,Integer> take,Map<Item,Integer> give){
        if(box==null||box instanceof BarrelBlockEntity b&&(b.isRemoved()||b.getLootTable()!=null))
            return Exchange.failed("镇仓不可用");
        if(!valid(take)||!valid(give))return Exchange.failed("码头物料清单异常");
        var before=new ItemStack[box.getContainerSize()];
        var after=new ItemStack[before.length];
        for(int i=0;i<before.length;i++){
            var stack=box.getItem(i);
            if(!stack.isEmpty()&&stack.getCount()>box.getMaxStackSize(stack))return Exchange.failed("镇仓内有异常堆叠");
            before[i]=stack.copy();
            after[i]=stack.copy();
        }
        for(var e:take.entrySet()){
            var normal=new ItemStack(e.getKey());
            int left=e.getValue();
            var slots=new ArrayList<Integer>();
            for(int i=0;i<after.length;i++)
                if(ItemStack.isSameItemSameComponents(after[i],normal)&&box.canTakeItem(box,i,after[i]))slots.add(i);
            slots.sort(Comparator.comparingInt(i->after[i].getCount()));
            for(int i:slots){
                int n=Math.min(left,after[i].getCount());
                if(n==after[i].getCount())after[i]=ItemStack.EMPTY;
                else after[i].shrink(n);
                left-=n;
                if(left==0)break;
            }
            if(left>0)return Exchange.failed("镇仓缺 "+left+" "+e.getKey().getDescription().getString()+"（原样材料）");
        }
        for(var e:give.entrySet()){
            var normal=new ItemStack(e.getKey());
            int left=e.getValue();
            for(int pass=0;pass<2&&left>0;pass++)for(int i=0;i<after.length&&left>0;i++){
                var stack=after[i];
                if(stack.isEmpty()!=(pass==1)||!box.canPlaceItem(i,normal)
                    ||!stack.isEmpty()&&!ItemStack.isSameItemSameComponents(stack,normal))continue;
                int n=Math.min(left,box.getMaxStackSize(normal)-stack.getCount());
                if(n<=0)continue;
                if(stack.isEmpty())after[i]=normal.copyWithCount(n);
                else stack.grow(n);
                left-=n;
            }
            if(left>0)return Exchange.failed("镇仓还需留位返还 "+left+" "+e.getKey().getDescription().getString());
        }
        return new Exchange(before,after,null);
    }
    private static boolean matches(Container box,ItemStack[] contents){
        if(box.getContainerSize()!=contents.length)return false;
        for(int i=0;i<contents.length;i++)if(!ItemStack.matches(box.getItem(i),contents[i]))return false;
        return true;
    }
    private static void write(Container box,ItemStack[] contents){
        for(int i=0;i<contents.length;i++)if(!ItemStack.matches(box.getItem(i),contents[i]))
            box.setItem(i,contents[i].copy());
        box.setChanged();
    }
    private static boolean terrain(BlockState s){return s.isAir()||s==WATER.defaultBlockState();}
    private static boolean permitted(BlockState s){
        if(s==null||s.hasBlockEntity()||s.hasProperty(BlockStateProperties.WATERLOGGED)&&s.getValue(BlockStateProperties.WATERLOGGED))return false;
        if(terrain(s))return true;
        if(s.is(SPRUCE_SLAB)||s.is(POLISHED_BLACKSTONE_SLAB))return s.getValue(SlabBlock.TYPE)!=SlabType.DOUBLE;
        if(s.is(LANTERN))return !s.getValue(BlockStateProperties.HANGING);
        return s.is(OAK_PLANKS)||s.is(SPRUCE_STAIRS)||s.is(SPRUCE_LOG)||s.is(STRIPPED_SPRUCE_LOG)
            ||s.is(RED_WOOL)||s.is(LIME_WOOL)||s.is(WHITE_WOOL)||s.is(BLUE_WOOL);
    }
    /** Re-derive the signed bill independently of the caller's order and refund history. */
    static boolean balanced(Map<BlockPos,BlockState> before,Map<BlockPos,BlockState> after,
                            Map<Item,Integer> take,Map<Item,Integer> give){
        if(before==null||after==null||before.isEmpty()||before.size()>64||!before.keySet().equals(after.keySet())
            ||!valid(take)||!valid(give)||!Collections.disjoint(take.keySet(),give.keySet()))return false;
        var net=new HashMap<Item,Integer>();
        for(var p:before.keySet()){
            var a=before.get(p);
            var b=after.get(p);
            if(p==null||!permitted(a)||!permitted(b)||a==b||terrain(a)&&terrain(b))return false;
            if(!terrain(a))net.merge(a.getBlock().asItem(),-1,Integer::sum);
            if(!terrain(b))net.merge(b.getBlock().asItem(),1,Integer::sum);
        }
        net.values().removeIf(n->n==0);
        if(net.size()!=take.size()+give.size())return false;
        for(var e:net.entrySet()){
            int n=e.getValue();
            if((n>0?take:give).getOrDefault(e.getKey(),0)!=Math.abs(n))return false;
        }
        return true;
    }

    private static boolean ready(ServerLevel w,ServerPlayer owner,Entity actor,BarrelBlockEntity box){
        if(owner==null||actor==null||box==null||owner.serverLevel()!=w||actor.level()!=w||!actor.isAlive()
            ||w!=w.getServer().overworld()||w.getServer().getPlayerList().getPlayer(owner.getUUID())!=owner
            ||box.isRemoved()||box.getLevel()!=w||box.getLootTable()!=null||!box.getPersistentData().hasUUID(Works.STAMP)
            ||!Frontier.allowed(owner,box.getBlockPos()))return false;
        var t=TownBook.get(w.getServer()).towns.get(box.getPersistentData().getUUID(Works.STAMP));
        if(t==null||!t.owner.equals(owner.getUUID())||Works.depot(w,t)!=box)return false;
        return actor==owner||actor instanceof Villager v&&t.people.containsKey(v.getUUID())
            &&v.getPersistentData().hasUUID(Works.STAMP)&&v.getPersistentData().getUUID(Works.STAMP).equals(t.seal);
    }
    private static String inspect(ServerLevel w,ServerPlayer owner,Entity actor,Map<BlockPos,BlockState> expected){
        for(var e:expected.entrySet()){
            var p=e.getKey();
            if(!Works.free(w,p)||!w.hasChunksAt(p.offset(-1,0,-1),p.offset(1,0,1))||!Frontier.allowed(owner,p)
                ||actor!=owner&&Works.protectsSpawn(w,p))return "码头边界未加载或无施工权限 · "+p.toShortString();
            if(w.getBlockState(p)!=e.getValue()||w.getBlockEntity(p)!=null)return "码头实物有变动 · "+p.toShortString();
            if(!w.getEntities((Entity)null,new AABB(p),Entity::isAlive).isEmpty())
                return "施工格有人、动物或掉落物 · "+p.toShortString();
        }
        return null;
    }
    /** Check the proposed world before releasing any neighbour notification. */
    private static String supports(ServerLevel w,Map<BlockPos,BlockState> after){
        for(var p:after.keySet()){
            var now=after.get(p);
            if(!now.canSurvive(w,p))return "请先装好码头支撑 · "+p.toShortString();
            for(var dir:Direction.values()){
                var q=p.relative(dir);
                if(after.containsKey(q))continue;
                var other=w.getBlockState(q);
                if(other.isAir()||other.is(Blocks.WATER))continue;
                if(!other.canSurvive(w,q)||dir==Direction.UP&&other.getBlock() instanceof Fallable&&FallingBlock.isFree(now))
                    return "请先移走附着物或落沙 · "+q.toShortString();
            }
            if(!w.getEntities((Entity)null,new AABB(p).inflate(1),e->e instanceof BlockAttachedEntity a&&!a.survives()).isEmpty())
                return "请先移走码头旁的悬挂物 · "+p.toShortString();
        }
        return null;
    }
    private static boolean busy(ServerLevel w){
        return w.captureBlockSnapshots||w.restoringBlockSnapshots||!w.capturedBlockSnapshots.isEmpty();
    }
    static String apply(ServerLevel w,ServerPlayer owner,Entity actor,BarrelBlockEntity depot,
                        Map<BlockPos,BlockState> before,Map<BlockPos,BlockState> after,
                        Map<Item,Integer> take,Map<Item,Integer> give){
        if(w==null||!w.getServer().isSameThread()||editing()||busy(w))return "另有施工进行中，请稍后再试";
        if(!balanced(before,after,take,give))return "码头工程量与领退料不符";
        var old=new LinkedHashMap<BlockPos,BlockState>();
        var next=new LinkedHashMap<BlockPos,BlockState>();
        after.forEach((p,s)->{old.put(p.immutable(),before.get(p));next.put(p.immutable(),s);});
        ACTIVE.set(next.keySet());
        try{
            if(!ready(w,owner,actor,depot))return "领主、居民或镇仓登记有变动";
            var trade=quote(depot,take,give);
            if(trade.issue!=null)return trade.issue;
            String issue=inspect(w,owner,actor,old);
            if(issue!=null)return issue;
            if(actor!=owner&&!EventHooks.canEntityGrief(w,actor))return "此处禁止居民施工";
            // Break protection is evaluated with the original state still present, even for swaps.
            for(var e:old.entrySet()){
                var p=e.getKey();
                var state=e.getValue();
                if(terrain(state))continue;
                if(!state.canEntityDestroy(w,p,actor)
                    ||actor instanceof Villager v&&!EventHooks.onEntityDestroyBlock(v,p,state)
                    ||CommonHooks.fireBlockBreak(w,owner.gameMode.getGameModeForPlayer(),owner,p,state).isCanceled())
                    return "领地拒绝拆改 · "+p.toShortString();
            }
            // A listener could have replaced the barrel, changed inventory or touched another cell.
            if(busy(w)||!ready(w,owner,actor,depot)||!matches(depot,trade.before))return "镇仓或施工环境已变化";
            issue=inspect(w,owner,actor,old);
            if(issue!=null)return issue;
            return commit(w,owner,actor,depot,old,next,trade);
        }catch(RuntimeException ex){
            LogUtils.getLogger().error("Could not complete pier batch at {}",old.keySet().iterator().next(),ex);
            return "码头保护或结算异常，请检查镇仓和施工区域";
        }finally{ACTIVE.remove();}
    }
    private static String commit(ServerLevel w,ServerPlayer owner,Entity actor,BarrelBlockEntity depot,
                                 Map<BlockPos,BlockState> old,Map<BlockPos,BlockState> next,Exchange trade){
        var undo=new ArrayList<BlockSnapshot>();
        boolean complete=false,writing=false;
        try{
            w.captureBlockSnapshots=true;
            try{
                for(var e:next.entrySet())
                    if(!w.setBlock(e.getKey(),e.getValue(),Block.UPDATE_ALL))return "码头施工受阻";
            }finally{
                w.captureBlockSnapshots=false;
                undo.addAll(w.capturedBlockSnapshots);
                w.capturedBlockSnapshots.clear();
            }
            if(undo.size()!=next.size())return "码头施工引起额外改动，已撤回";
            for(var snap:undo){
                var p=snap.getPos();
                if(snap.getState()!=old.get(p)||snap.getCurrentState()!=next.get(p))return "码头快照不匹配，已撤回";
                // NeoForge exposes the replaced state for non-player events. Check the owner's
                // placement separately so player-only claims see the new state as well.
                if(!snap.getCurrentState().isAir()&&(EventHooks.onBlockPlace(actor,snap,Direction.UP)
                    ||actor!=owner&&EventHooks.onBlockPlace(owner,snap,Direction.UP)))
                    return "领地拒绝放置 · "+p.toShortString();
            }
            String issue=inspect(w,owner,actor,next);
            if(issue==null)issue=supports(w,next);
            if(issue!=null)return issue;
            if(!ready(w,owner,actor,depot)||!matches(depot,trade.before))return "结算前镇仓有变动，已撤回";
            writing=true;
            write(depot,trade.after);
            if(!matches(depot,trade.after))return "镇仓结算失败，已撤回";
            complete=true;
        }finally{
            if(!complete){
                w.restoringBlockSnapshots=true;
                try{
                    try{if(writing)write(depot,trade.before);}
                    finally{
                        for(var snap:undo.reversed()){
                            if(snap.getCurrentState()!=snap.getState()
                                &&!snap.restore(Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE))
                                LogUtils.getLogger().error("Could not restore pier cell {}",snap.getPos());
                        }
                    }
                }finally{w.restoringBlockSnapshots=false;}
            }
        }
        for(var snap:undo){
            var p=snap.getPos();
            try{
                var s=w.getBlockState(p);
                s.onPlace(w,p,snap.getState(),false);
                w.markAndNotifyBlock(p,w.getChunkAt(p),snap.getState(),s,snap.getFlags(),512);
            }catch(RuntimeException ex){
                // Inventory and terrain are already committed. Never retry a paid batch.
                LogUtils.getLogger().error("Pier update listener failed at {}",p,ex);
            }
        }
        return null;
    }
}

