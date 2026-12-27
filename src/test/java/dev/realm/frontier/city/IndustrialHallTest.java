package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

/** No server or world. Validate every regional variant, additive expansion and the frame around moving parts. */
public final class IndustrialHallTest {
    private static void check(boolean ok,String problem) {
        if(!ok)throw new AssertionError(problem);
    }
    public static void main(String[] args) {
        WharfTest.bootstrap();
        technology();
        var kinds=List.of(Plant.QUARRY,Plant.MILL,Plant.WASH,Plant.PACK,Plant.POWER);
        Set<Map<BlockPos,BlockState>> variants=new HashSet<>();
        for(var r:Architecture.Region.values()) {
            Map<Integer,Set<Set<BlockPos>>> silhouettes=new HashMap<>();
            for(var kind:kinds) {
                Map<BlockPos,BlockState> old=Map.of();
                for(int stage=1;stage<=3;stage++) {
                    var shell=IndustrialHall.shell(r,kind,stage);
                    String name=r+" "+kind+" "+stage;
                    check(variants.add(shell),"identical design "+name);
                    check(shell.size()>old.size() && shell.entrySet().containsAll(old.entrySet()),"altered prior work "+name);
                    check(silhouettes.computeIfAbsent(stage,k->new HashSet<>()).add(shell.keySet()),"identical geometry "+name);
                    geometry(shell,old,stage,name);
                    old=shell;
                }
            }
        }
        check(variants.size()==90,"incomplete regional catalogue");
        System.out.println("IndustrialHallTest passed 90 distinct shells, 60 additive expansions and industrial knowledge checks.");
    }

    private static void technology() {
        var keys=Map.of("minecraft:gravel",Plant.WASH,"minecraft:iron_nugget",Plant.PACK,"create:iron_sheet",Plant.POWER);
        var tag=new CompoundTag();
        var town=new TownBook.Town(UUID.randomUUID(),UUID.randomUUID(),BlockPos.ZERO,"云川");
        check(IndustrialTech.unlocks(0,Plant.QUARRY)&&IndustrialTech.unlocks(0,Plant.MILL),"starter plants");
        check(IndustrialTech.proof("minecraft:iron_ingot")==0 && IndustrialTech.proof("fake:iron_sheet")==0,"unrelated sample");
        for(var entry:keys.entrySet()) {
            int bit=IndustrialTech.proof(entry.getKey());
            for(var plant:keys.values()) {
                check(!IndustrialTech.unlocks(0,plant),"missing prerequisite");
                check(IndustrialTech.unlocks(bit,plant)==(entry.getValue()==plant),"independent samples");
            }
            check(IndustrialTech.remember(tag,town.seal,bit),"new sample");
            check(!IndustrialTech.remember(tag,town.seal,bit),"repeated sample");
        }
        int history=IndustrialTech.history(tag.copy(),town.seal);
        check(Integer.bitCount(history)==3 && !IndustrialTech.unlocks(history,Plant.CRUSH),"persisted knowledge");
        check(IndustrialTech.history(tag,UUID.randomUUID())==0,"foreign seal");
        var plot=new TownBook.Plot(CivicRules.Zone.MILL);
        plot.plant=Plant.PACK;
        town.plots.put(11,plot);
        check(IndustrialTech.completed(town)==0,"blueprint is not a finished factory");
        plot.built=true;
        int restored=IndustrialTech.completed(town);
        check(IndustrialTech.unlocks(restored,Plant.PACK) && Integer.bitCount(restored)==1,"restored plant");
        var replacement=new CompoundTag();
        check(IndustrialTech.remember(replacement,town.seal,restored),"recover at replacement depot");
        check(IndustrialTech.history(replacement,town.seal)==restored,"restore only demonstrated skills");
        plot.legacyPlant=true;
        check(IndustrialTech.completed(town)==0,"legacy plan is not evidence");
    }

    private static void geometry(Map<BlockPos,BlockState> shell,Map<BlockPos,BlockState> old,int stage,String name) {
        var grounded=new HashSet<BlockPos>();
        var todo=new ArrayDeque<BlockPos>();
        int newFloor=0,high=0,lights=0;
        for(var entry:shell.entrySet()) {
            BlockPos p=entry.getKey();
            BlockState state=entry.getValue();
            int x=p.getX(),z=p.getZ(),y=p.getY();
            int a=Math.abs(x<9?x:x-17),b=Math.abs(z);
            if(x < -8 || x>(stage==1?8:25) || b>8 || y<0 || y>=12)
                throw new AssertionError(name+" plot or aerial chain obstruction "+p);
            if(state.isAir() || state.hasBlockEntity() || state.getBlock() instanceof FallingBlock || !state.getFluidState().isEmpty())
                throw new AssertionError(name+" unstable decoration "+state);
            if(y==0) {
                if(!state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE,p) || (a==0 && z>=-2 && z<=0))
                    throw new AssertionError(name+" floor "+p);
                if(!old.containsKey(p))newFloor++;
                grounded.add(p);
                todo.add(p);
                continue;
            }
            if((a<=1 && b<=1) || (y<=5 && b<=4 && (x>=-5&&x<=5 || x>=11&&x<=22))
                || (y<=3 && (a<=1 || b<=1 || a==4&&z>=3)))
                throw new AssertionError(name+" machine, door or shaft obstruction "+p);
            if(y>=8)high++;
            if(state.is(Blocks.OCHRE_FROGLIGHT)||state.is(Blocks.SEA_LANTERN)||state.is(Blocks.PEARLESCENT_FROGLIGHT))lights++;
        }
        check(newFloor>0 && high>=8 && lights>=4,"missing foundation, landmark or lamps "+name);
        for(int center=0;center<=(stage==1?0:17);center+=17) {
            for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++) {
                boolean hole=x==0 && z>=-2 && z<=0;
                if(shell.containsKey(new BlockPos(center+x,0,z))==hole)
                    throw new AssertionError(name+" unexpected footprint "+x+","+z);
            }
        }
        if(stage>1)for(int x=8;x<=9;x++)for(int z=-1;z<=1;z++)
            check(shell.containsKey(new BlockPos(x,0,z)),"disconnected bays "+name);
        while(!todo.isEmpty()) {
            var p=todo.removeFirst();
            for(var d:Direction.values()) {
                var next=p.relative(d);
                if(shell.containsKey(next) && grounded.add(next))todo.add(next);
            }
        }
        check(grounded.size()==shell.size(),"detached blocks "+name);
    }
}
