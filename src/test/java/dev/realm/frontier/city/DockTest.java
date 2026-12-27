package dev.realm.frontier.city;

import static dev.realm.frontier.city.CivicRules.Zone;
import static net.minecraft.world.level.block.Blocks.LANTERN;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Bootstrap-only replay, using actual vanilla block states and no world or inventory side effects. */
public final class DockTest {
    private DockTest(){}
    private static final int[] BEAM={0,10,15,23};
    private static final int[] AFT={0,30,65,108};
    private static final int[] BOW={0,30,59,100};
    private static final Direction[] SEA={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST};

    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }

    public static void main(String[] args)throws java.io.IOException{
        WharfTest.bootstrap();
        int cases=0,batches=0;
        for(int turn=0;turn<4;turn++)for(int drop=0;drop<=1;drop++){
            for(int to=1;to<=3;to++)for(int from=0;from<=to;from++){
                try{
                    batches+=replay(from,to,turn,drop);
                    cases++;
                }catch(RuntimeException|AssertionError e){
                    throw new AssertionError("Dock "+from+" -> "+to+" face="+turn+" drop="+drop,e);
                }
            }
            ledger(turn,drop);
        }
        check(cases==72,"transition matrix");
        report();
        System.out.println("DockTest OK "+cases+" plans (48 changes + 24 no-ops), "+batches+" batches and 8 ledger round trips");
    }

    private static void report()throws java.io.IOException{
        var folder=java.nio.file.Path.of("build/reports/realm/shipyards");
        java.nio.file.Files.createDirectories(folder);
        var lines=new ArrayList<String>();
        lines.add("sea,water_below_land,from_grade,to_grade,batch,item,withdraw,return");
        for(int face=0;face<4;face++)for(int drop=0;drop<=1;drop++)for(int to=1;to<=3;to++){
            for(int from=0;from<to;from++){
                var plan=DockPlan.of(from,to,face,drop);
                for(int i=0;i<plan.steps.size();i+=DockPlan.LIMIT){
                    var part=plan.batch(i);
                    String prefix=SEA[face].getName()+","+drop+","+from+","+to+","+(1+i/DockPlan.LIMIT)+",";
                    var items=net.minecraft.core.registries.BuiltInRegistries.ITEM;
                    part.take().forEach((item,n)->lines.add(prefix+items.getKey(item)+","+n+",0"));
                    part.give().forEach((item,n)->lines.add(prefix+items.getKey(item)+",0,"+n));
                }
            }
        }
        java.nio.file.Files.write(folder.resolve("pier_batches.csv"),lines);
    }
    private static boolean shipSpace(BlockPos pos,int stage,int turn){
        // FleetPlans places the assembly origin forward of the berth by four plus the larger
        // half-extent on that axis. The bow always points north, even when the sea is south.
        int gap=14+((turn&1)==0?AFT[stage]:BEAM[stage]);
        int x=pos.getX()-SEA[turn].getStepX()*gap;
        int z=pos.getZ()-SEA[turn].getStepZ()*gap;
        return Math.abs(x)<=BEAM[stage]+1&&z>=-BOW[stage]-1&&z<=AFT[stage]+1;
    }

    private static Map<Item,Integer> count(Map<BlockPos,BlockState> parts){
        var counts=new HashMap<Item,Integer>();
        for(var block:parts.values()){
            var item=block.getBlock().asItem();
            check(item!=Items.AIR,"unbillable pier part");
            counts.merge(item,1,Integer::sum);
        }
        return counts;
    }

    /** Count whole structures independently of the planner's step accounting. */
    private static void bill(DockPlan.Batch batch,Map<Item,Integer> before,Map<Item,Integer> after){
        var items=new HashSet<>(before.keySet());items.addAll(after.keySet());
        var want=new HashMap<Item,Integer>();
        var back=new HashMap<Item,Integer>();
        for(var item:items){
            int delta=after.getOrDefault(item,0)-before.getOrDefault(item,0);
            if(delta>0)want.put(item,delta);
            if(delta<0)back.put(item,-delta);
        }
        check(batch.take().equals(want)&&batch.give().equals(back),"incorrect material exchange");
    }

    private static void cursor(DockPlan plan,Map<BlockPos,BlockState> world,int done,Set<BlockPos> all){
        for(var pos:all){
            if(world.get(pos)!=plan.built(pos,done))throw new AssertionError("cursor drift at "+done+" "+pos);
        }
    }

    private static int replay(int from,int to,int turn,int drop){
        var plan=DockPlan.of(from,to,turn,drop);
        var source=PierPlan.blocks(from,turn,drop);
        var target=PierPlan.blocks(to,turn,drop);
        check(source.equals(plan.old)&&target.equals(plan.target),"wrong endpoints");
        var all=new HashSet<>(source.keySet());all.addAll(target.keySet());
        var expected=new HashSet<BlockPos>();
        var encroaching=new HashSet<BlockPos>();
        for(var p:all){
            if(source.get(p)!=target.get(p))expected.add(p);
            if(shipSpace(p,to,turn)){
                check(!target.containsKey(p),"new pier in ship envelope "+p);
                encroaching.add(p);
            }
        }
        check(from==0||from==to||!encroaching.isEmpty(),"no old narrow arm in enlarged ship envelope");
        check(expected.size()==plan.steps.size()&&expected.equals(plan.index.keySet()),"non-minimal diff");
        var world=new HashMap<>(source);
        var finalCount=count(target);
        int done=0,batches=0;
        boolean installing=false;
        cursor(plan,world,done,all);
        while(done<plan.steps.size()){
            var before=count(world);
            bill(plan.remaining(done),before,finalCount);
            var batch=plan.batch(done);
            check(batch.steps().size()==Math.min(64,plan.steps.size()-done),"batch boundary");
            check(batch.steps().equals(plan.steps.subList(done,done+batch.steps().size())),"unexpected batch order");
            for(var step:batch.steps()){
                var p=step.pos();
                check(expected.remove(p)&&step.from()!=step.to(),"duplicate or unchanged cell "+p);
                check(world.get(p)==step.from()&&target.get(p)==step.to(),"incorrect before/after "+p);
                check(plan.index.get(p)==done&&plan.built(p,done)==step.from(),"bad resume slot "+p);
                var over=world.get(p.above());
                check(over==null||!over.is(LANTERN),"support removed before lantern "+p);
                if(step.to()==null){
                    check(!installing,"late demolition");
                    encroaching.remove(p);
                    world.remove(p);
                }else{
                    check(encroaching.isEmpty(),"installing new pier before clearing old arms");
                    installing=true;
                    if(step.to().is(LANTERN)){
                        var base=world.get(p.below());
                        check(base!=null&&base.isFaceSturdy(EmptyBlockGetter.INSTANCE,p.below(),Direction.UP),
                            "lantern placed before support "+p);
                    }
                    world.put(p,step.to());
                }
                done++;
                check(plan.built(p,done)==step.to(),"incorrect progress "+p);
            }
            bill(batch,before,count(world));
            cursor(plan,world,done,all);
            batches++;
        }
        check(encroaching.isEmpty()&&expected.isEmpty()&&world.equals(target),"wrong completed dock");
        check(plan.batch(done).steps().isEmpty()&&plan.remaining(done).steps().isEmpty(),"work after completion");
        bill(plan.batch(done),finalCount,finalCount);
        bill(plan.remaining(done),finalCount,finalCount);
        return batches;
    }

    private static TownBook.Plot yard(int turn){
        var p=new TownBook.Plot(Zone.WHARF);
        p.built=true;p.stage=2;p.quarterTurns=turn;
        return p;
    }

    private static void reject(int turn,CompoundTag invalid){
        var p=yard(turn);
        Dock.load(p,invalid);
        check(p.dock!=null&&p.dock.invalid&&p.dock.paused&&Dock.needed(p).isEmpty(),"unsafe job not quarantined");
    }

    private static void ledger(int turn,int drop){
        var p=yard(turn);
        Dock.load(p,new CompoundTag());
        check(p.dock==null&&!Dock.pending(p)&&Dock.needed(p).isEmpty(),"legacy wharf claimed");
        p.dock=new Dock.Job(0,drop);
        var fresh=DockPlan.of(0,2,turn,drop).batch(0);
        check(!fresh.take().isEmpty()&&Dock.needed(p).equals(fresh.take()),"direct-build quote");
        var plan=DockPlan.of(1,2,turn,drop);
        p.dock=new Dock.Job(1,drop);
        p.dock.done=DockPlan.LIMIT;p.dock.paused=true;
        for(var pos:plan.old.keySet()){
            if(plan.built(pos,p.dock.done)==null)continue;
            if(pos.getY()<=-drop&&p.dock.water.isEmpty())p.dock.water.add(pos);
            if(pos.getY()==1&&p.dock.lost.isEmpty())p.dock.lost.add(pos);
        }
        check(p.dock.water.size()==1&&p.dock.lost.size()==1,"missing migration samples");
        var tag=new CompoundTag();
        Dock.save(p,tag);
        var restored=yard(turn);
        Dock.load(restored,tag);
        var job=restored.dock;
        check(job!=null&&!job.invalid&&job.stage==1&&job.waterDrop==drop&&job.done==DockPlan.LIMIT&&job.paused
            &&job.water.equals(p.dock.water)&&job.lost.equals(p.dock.lost),"lost pause or substrate record");
        check(Dock.pending(restored)&&Dock.needed(restored).equals(plan.batch(job.done).take()),"wrong resumed bill");

        var badStamp=tag.copy();
        badStamp.getCompound("Pier").putInt("Plan",plan.stamp^1);
        reject(turn,badStamp);
        var badCursor=tag.copy();
        badCursor.getCompound("Pier").putInt("Done",DockPlan.LIMIT-1);
        reject(turn,badCursor);
        var duplicate=tag.copy();
        long pos=p.dock.lost.iterator().next().asLong();
        duplicate.getCompound("Pier").putLongArray("Lost",new long[]{pos,pos});
        reject(turn,duplicate);
        p.dock=new Dock.Job(2,drop);
        Dock.save(p,tag);
        Dock.load(restored,tag);
        check(restored.dock!=null&&!restored.dock.invalid&&!Dock.pending(restored)&&Dock.needed(restored).isEmpty(),
            "completed pier restarted");
        p.dock=null;p.detached=true;
        Dock.save(p,tag);
        Dock.load(restored,tag);
        check(restored.detached&&restored.dock==null&&!Dock.pending(restored),"detached pier reclaimed");
    }
}
