package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A boardwalk is surveyed, never graded or supplied. Its reviewed heights survive tree growth and reload. */
final class NativePathPlanner {
    private NativePathPlanner(){}
    static List<Item> materials(){
        return List.of(Items.OAK_PLANKS,Items.SPRUCE_PLANKS,Items.BIRCH_PLANKS,Items.JUNGLE_PLANKS,
            Items.ACACIA_PLANKS,Items.DARK_OAK_PLANKS,Items.MANGROVE_PLANKS,Items.CHERRY_PLANKS,
            Items.BAMBOO_PLANKS,Items.CRIMSON_PLANKS,Items.WARPED_PLANKS);
    }
    static String id(Item item){
        if(item==null||!materials().contains(item))throw new IllegalArgumentException("选择一种原版木板");
        return "PATH_"+BuiltInRegistries.ITEM.getKey(item).getPath();
    }
    static Item plank(String id){
        for(Item i:materials())if(id(i).equals(id))return i;
        throw new IllegalArgumentException("木道材质无效");
    }
    static boolean path(String id){return id.startsWith("PATH_");}
    static boolean valid(String id){
        return path(id)&&materials().stream().anyMatch(i->id(i).equals(id));
    }
    static int radius(int stage){
        return switch(stage){case 0->-1;case 1->2;case 2->5;case 3->8;default->throw new IllegalArgumentException("木道期数无效");};
    }
    static boolean valid(byte[] heights,int stage){
        if(stage<0||stage>3||heights.length!=(stage==0?0:radius(stage)*2+1))return false;
        for(int j=0;j<heights.length;j++)
            if(Math.abs(heights[j])>2||j>0&&Math.abs(heights[j]-heights[j-1])>1)return false;
        return true;
    }
    static Map<BlockPos,BlockState> plan(String id,BlockPos center,int stage,byte[] heights){
        int radius=radius(stage);
        if(stage<=0||heights.length<radius*2+1||heights.length>17||heights.length%2==0)
            throw new IllegalArgumentException("木道标高不全");
        var state=net.minecraft.world.level.block.Block.byItem(plank(id)).defaultBlockState();
        Map<BlockPos,BlockState> out=new LinkedHashMap<>();
        for(int x=-radius;x<=radius;x++)
            out.put(center.offset(x,heights[x+heights.length/2],0),state);
        return Collections.unmodifiableMap(out);
    }
    private static boolean ground(ServerLevel w,BlockPos foot){
        var b=foot.below();var s=w.getBlockState(b);
        return (s.is(BlockTags.DIRT)||s.is(BlockTags.BASE_STONE_OVERWORLD)||s.is(Blocks.SAND)
            ||s.is(Blocks.GRAVEL)||s.is(Blocks.COBBLESTONE)||s.is(Blocks.CLAY))
            &&s.isFaceSturdy(w,b,Direction.UP)&&w.getBlockEntity(b)==null;
    }
    static byte[] survey(ServerLevel w,BlockPos center,int stage,byte[] old){
        int radius=radius(stage);
        var heights=new byte[2*radius+1];
        for(int x=-radius;x<=radius;x++){
            var base=center.offset(x,0,0);
            if(!w.hasChunkAt(base))throw new IllegalArgumentException("请先走近木道 · "+base.toShortString());
            if(Math.abs(x)<=radius(stage-1)){
                heights[x+radius]=old[x+old.length/2];continue;
            }
            boolean ok=false;
            for(int y:new int[]{0,1,-1,2,-2}){
                var pos=base.above(y);
                if(w.isOutsideBuildHeight(pos.above(2))||w.isOutsideBuildHeight(pos.below()))continue;
                if(!ground(w,pos)||!Works.clear(w.getBlockState(pos))||!Works.clear(w.getBlockState(pos.above()))
                    ||!Works.clear(w.getBlockState(pos.above(2))))continue;
                heights[x+radius]=(byte)y;ok=true;break;
            }
            if(!ok)throw new IllegalArgumentException("木道需自然地面和三格净空，避开树木与建筑 · "+base.toShortString());
        }
        if(!valid(heights,stage))throw new IllegalArgumentException("木道相邻地面高差不能超过一格，沿等高线改选路线");
        return heights;
    }
}
