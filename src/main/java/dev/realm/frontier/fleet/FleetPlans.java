package dev.realm.frontier.fleet;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Immutable ship-frame coordinates, always bow north. One source for the slip, helm and route. */
public final class FleetPlans {
    private FleetPlans(){}
    private static final Map<String,Map<BlockPos,BlockState>> plans=new ConcurrentHashMap<>();
    private static final Map<String,Size> bounds=new ConcurrentHashMap<>();
    public record Size(int halfBeam,int halfLength,int top){}
    public static List<Hulls.Design> all(){return Hulls.all();}
    public static Hulls.Design get(String id){
        for(var d:all())if(d.id().equals(id))return d;
        return null;
    }
    public static boolean advanced(Hulls.Design d){return !d.id().equals("lu_ying");}
    public static Size size(Hulls.Design d){
        return bounds.computeIfAbsent(d.id(),id->{
            int w=0,l=0,h=0;
            for(var pos:d.blocks().keySet()){
                w=Math.max(w,Math.abs(pos.getX()));l=Math.max(l,Math.abs(pos.getZ()));h=Math.max(h,pos.getY());
            }
            return new Size(w,l,h);
        });
    }
    public static BlockPos origin(BlockPos berth,Direction sea,Hulls.Design d){
        if(sea.getAxis().isVertical())throw new IllegalArgumentException("vertical slip");
        Size size=size(d);
        return berth.relative(sea,4+(sea.getAxis()==Direction.Axis.X?size.halfBeam:size.halfLength)).above(2);
    }
    private static BlockState machine(String name){
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("simulated",name)).orElseThrow().defaultBlockState();
    }
    public static Map<BlockPos,BlockState> blocks(Hulls.Design d){
        return plans.computeIfAbsent(d.id(),id->{
            var b=new LinkedHashMap<>(d.blocks());
            if(b.put(d.assembler(),machine("physics_assembler")
                .setValue(BlockStateProperties.ATTACH_FACE,AttachFace.FLOOR)
                .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH))!=null)throw new IllegalStateException(id);
            if(advanced(d)&&!b.put(d.helm().east(2),machine("navigation_table")
                .setValue(BlockStateProperties.FACING,Direction.UP)).is(Blocks.CARTOGRAPHY_TABLE))
                throw new IllegalStateException("nav missing "+id);
            Map<BlockPos,BlockState> sorted=new LinkedHashMap<>();
            b.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e->sorted.put(e.getKey(),e.getValue()));
            return Collections.unmodifiableMap(sorted);
        });
    }
}
