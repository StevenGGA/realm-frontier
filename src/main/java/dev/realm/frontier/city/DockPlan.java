package dev.realm.frontier.city;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

/** Deterministic relative work list. A job stores only the cursor and its observed substrates. */
final class DockPlan {
    record Step(BlockPos pos,BlockState from,BlockState to){}
    record Batch(List<Step> steps,Map<Item,Integer> take,Map<Item,Integer> give){}
    private record Key(int from,int to,int face,int drop){}
    private static final Map<Key,DockPlan> CACHE=new ConcurrentHashMap<>();
    static final int LIMIT=64;
    final Map<BlockPos,BlockState> old,target;
    final List<Step> steps;
    final Map<BlockPos,Integer> index;
    final int stamp;
    final BlockPos low,high;

    static DockPlan of(int from,int to,int face,int drop){
        if(from<0||from>to||to<1||to>3)throw new IllegalArgumentException("Invalid dock progression");
        return CACHE.computeIfAbsent(new Key(from,to,face,drop),DockPlan::new);
    }
    private DockPlan(Key k){
        old=PierPlan.blocks(k.from,k.face,k.drop);
        target=PierPlan.blocks(k.to,k.face,k.drop);
        var changes=new ArrayList<Step>();
        // Dismantle the narrow arms from the lanterns down. Leave all common timbers in place.
        old.forEach((pos,state)->{if(!target.containsKey(pos))changes.add(new Step(pos,state,null));});
        Collections.reverse(changes);
        target.forEach((pos,state)->{
            var prior=old.get(pos);
            if(prior!=state)changes.add(new Step(pos,prior,state));
        });
        steps=List.copyOf(changes);
        var slots=new HashMap<BlockPos,Integer>();
        for(int i=0;i<steps.size();i++)slots.put(steps.get(i).pos,i);
        index=Map.copyOf(slots);
        int h=1;
        int x=0,y=0,z=0,X=0,Y=0,Z=0;
        for(var map:List.of(old,target))for(var e:map.entrySet()){
            var b=e.getKey();
            x=Math.min(x,b.getX());X=Math.max(X,b.getX());
            y=Math.min(y,b.getY());Y=Math.max(Y,b.getY());
            z=Math.min(z,b.getZ());Z=Math.max(Z,b.getZ());
            h=31*h+Long.hashCode(b.asLong());
            h=31*h+e.getValue().toString().hashCode();
        }
        low=new BlockPos(x,y,z);high=new BlockPos(X,Y,Z);
        stamp=h;
    }
    BlockState built(BlockPos local,int done){
        var i=index.get(local);
        return i!=null&&i<done?target.get(local):old.get(local);
    }
    Batch batch(int done){return bill(done,Math.min(steps.size(),done+LIMIT));}
    Batch remaining(int done){return bill(done,steps.size());}
    private Batch bill(int done,int end){
        var rows=steps.subList(done,end);
        var balance=new LinkedHashMap<Item,Integer>();
        for(var s:rows){
            if(s.from!=null)balance.merge(s.from.getBlock().asItem(),-1,Integer::sum);
            if(s.to!=null)balance.merge(s.to.getBlock().asItem(),1,Integer::sum);
        }
        var take=new LinkedHashMap<Item,Integer>();
        var give=new LinkedHashMap<Item,Integer>();
        balance.forEach((item,n)->{if(n>0)take.put(item,n);else if(n<0)give.put(item,-n);});
        return new Batch(rows,Collections.unmodifiableMap(take),Collections.unmodifiableMap(give));
    }
}
