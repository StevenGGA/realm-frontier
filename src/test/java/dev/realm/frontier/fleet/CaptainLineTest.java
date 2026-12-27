package dev.realm.frontier.fleet;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

public final class CaptainLineTest {
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static PortRegistry.End endpoint(BlockPos p){return new PortRegistry.End(p,UUID.randomUUID(),UUID.randomUUID());}
    public static void main(String[] args){
        var a=new BlockPos(-360,65,567);
        var first=endpoint(a);
        check(new PortRegistry.Route(null,null).issue()!=null,"missing");
        for(var bad:List.of(a,a.above().north(50),a.north(23),a.north(513),a.south(100),a.west().north(100)))
            check(new PortRegistry.Route(first,endpoint(bad)).issue()!=null,"invalid "+bad);
        for(int n:new int[]{24,60,512})
            check(new PortRegistry.Route(first,endpoint(a.north(n))).issue()==null,"valid "+n);
        check(!endpoint(a).equals(first)&&first.barrel().equals(a.east(2).above()),"seal and position");
        int peak=0;
        for(var rig:FreightRig.all())for(int x=-16;x<16;x++)for(int z=-16;z<16;z++){
            var set=new HashSet<ChunkPos>();
            var centre=new BlockPos(x,62,z);
            var size=rig.size();
            CaptainLine.cover(set,centre,size.halfBeam()+7,size.halfLength()+32);
            for(int side:new int[]{1,-1}){
                var end=centre.offset(size.halfBeam()+1,4,side*240);
                CaptainLine.cover(set,end.east(2),6,3);
                check(set.contains(new ChunkPos(end.east(8)))&&set.contains(new ChunkPos(end.north(2).west(2))),"terminal");
                check(set.contains(new ChunkPos(centre.offset(side*size.halfBeam(),0,side*(size.halfLength()+21)))),"horizon");
            }
            peak=Math.max(peak,set.size());
            check(set.size()<=CaptainLine.MAX_CHUNKS,"lease cap");
        }
        System.out.println("PASS captain routes, sealed endpoints, negative coordinates, 2048 windows peak="+peak);
    }
}
