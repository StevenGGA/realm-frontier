package dev.realm.frontier.city;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Walkable rear maintenance runs with two bearing platforms below each chain wheel.
 * The work decks have priority. These supports never pass through a machine, package
 * socket or conveyor. The east and west runs meet over a three-step transfer bridge. */
final class UnionGallery {
    private final Map<BlockPos,BlockState> plan;
    private final BlockPos base;
    private UnionGallery(BlockPos base,Map<BlockPos,BlockState> out){this.base=base;plan=out;}
    private void put(int x,int y,int z,BlockState b){plan.put(base.offset(x,y,z),b);}
    private void put(int x,int y,int z,Block b){put(x,y,z,b.defaultBlockState());}
    static void add(BlockPos origin,Map<BlockPos,BlockState> plan){
        var m=new UnionGallery(origin,plan);
        m.span(25,25,12,YELLOW_TERRACOTTA);
        m.span(59,25,9,LIME_TERRACOTTA);
        m.span(25,42,3,RED_TERRACOTTA);
        m.span(59,42,6,CYAN_TERRACOTTA);
        m.span(59,59,0,PURPLE_TERRACOTTA);
        m.bridge(25,21,-1);
        m.bridge(42,12,1);
    }
    private void bridge(int z,int left,int step){
        for(int x=47;x<=53;x++){
            int y=left+step*Math.clamp(x-48,0,3);
            for(int v=-6;v<=-4;v++){
                if(x>=49&&x<=51&&v!=-6)
                    put(x,step<0?y+1:y,z+v,POLISHED_ANDESITE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,step<0?Direction.WEST:Direction.EAST));
                else put(x,y,z+v,POLISHED_ANDESITE);
            }
            put(x,y+1,z-6,IRON_BARS);
            if(x==48||x==52)put(x,y-1,z-5,CHISELED_TUFF_BRICKS);
        }
    }
    private void span(int x,int z,int h,Block stripe){
        int a=h+9;
        for(int u=-5;u<=21;u++){
            int k=x+u;
            boolean post=u==-5||u==8||u==21;
            if(post){
                for(int y=h+1;y<a;y++)
                    put(k,y,z-6,y==h+1?TUFF_BRICKS:y==h+2||y==a-1?CHISELED_TUFF_BRICKS:y==h+5?stripe:POLISHED_DEEPSLATE);
                for(int j:new int[]{-1,1}){
                    put(k+j,a-1,z-6,POLISHED_DEEPSLATE);
                    put(k+2*j,a-1,z-6,DEEPSLATE_BRICK_SLAB);
                }
            }
            put(k,a,z-6,post?CHISELED_TUFF_BRICKS:POLISHED_DEEPSLATE);
            put(k,a,z-5,POLISHED_ANDESITE);
            put(k,a,z-4,Math.floorMod(u,5)==0?stripe:TUFF_BRICKS);
            put(k,a+1,z-6,post?POLISHED_TUFF:IRON_BARS);
            if(u>2&&u<15)put(k,a+1,z-4,IRON_BARS);
            if(u==3||u==13)put(k,a-1,z-5,LANTERN.defaultBlockState().setValue(HANGING,true));
        }
        // A solid column backs the ladder continuously. Step off to the east.
        for(int y=h+1;y<=a;y++)put(x-5,y,z-5,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH));
        for(int drive:new int[]{x,x+17}){
            for(int dx=-2;dx<=2;dx++){
                for(int v=-3;v<=-1;v++){
                    if(dx==0&&v==-1)continue;
                    put(drive+dx,a,z+v,Math.abs(dx)==2?POLISHED_DEEPSLATE:POLISHED_ANDESITE);
                }
                if(Math.abs(dx)==2){
                    for(int v=-3;v<=-1;v++)put(drive+dx,a+1,z+v,IRON_BARS);
                    put(drive+dx,a-1,z-3,CHISELED_TUFF_BRICKS);
                }
                if(Math.abs(dx)==1)put(drive+dx,a,z,CHISELED_TUFF_BRICKS);
            }
            // Brackets straddle the real shaft. The chain and the frog port
            // stay in the open at z=0 and z=1.
            for(int v=-4;v<=-2;v++)put(drive,a-1,z+v,POLISHED_DEEPSLATE);
            for(int j:new int[]{-1,1}){
                put(drive+j,a+1,z,stripe);
                put(drive+j,a+2,z,POLISHED_DEEPSLATE);
            }
        }
    }
}
