package dev.realm.frontier.city;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

/** No world access. Base is the NW standing block, local y=-1 is the pavement.
 * Each phase is laid onto the unoccupied cells of earlier phases. The final order
 * is stable bottom-up, supporting props, beds and stairs before their attachments. */
abstract class WardPlans {
    static final int[] BOTH={-1,1};
    private final Map<BlockPos,BlockState> complete=new LinkedHashMap<>();
    private final Map<BlockPos,BlockState> layer=new LinkedHashMap<>();
    private BlockPos base;
    int width,depth,style;
    Block beam,wall,tile,steps,stone,deck;

    static Map<BlockPos,BlockState> plan(String id,int stage,BlockPos base,int width,int depth,int style){
        if(id==null||id.isBlank()||stage<1||stage>3)throw new IllegalArgumentException("Invalid ward stage or code");
        WardPlans p=switch(id.charAt(0)){
            case 'H'->new WardHomes();
            case 'G'->new WardAcademy();
            case 'I','J'->new WardCivic();
            case 'K'->new WardStreets();
            default->throw new IllegalArgumentException("No ward blueprint for "+id);
        };
        int w=switch(id){
            case "G05","J08","J14"->51;
            case "H10","J15"->68;
            case "G07","G08","G12","G13","H04","H05","H06","H08","H09","H11","H13","I02","I03","I06","J02","J04","J06","J09","K05"->34;
            case "G01","I01","J13"->9;
            case "K06"->3;
            default->17;
        };
        int d=switch(id){
            case "H10","J15"->68;
            case "G05"->51;
            case "H05","H06","H08","H13","H17","G03","G12","G13","J02","J03","J04","J05","J08","J14","K05"->34;
            case "G01","I01","J13"->9;
            case "K06"->2;
            default->17;
        };
        if(width<w||depth<d)throw new IllegalArgumentException(id+" needs "+w+"x"+d+" blocks");
        p.width=w;p.depth=d;
        p.base=base.offset((width-w)/2,0,(depth-d)/2);
        p.palette(style);
        for(int phase=1;phase<=stage;phase++){
            p.draw(id,phase);
            p.layer.forEach(p.complete::putIfAbsent);
            p.layer.clear();
        }
        Map<BlockPos,BlockState> result=new LinkedHashMap<>();
        p.complete.entrySet().stream().sorted(Comparator.comparingInt(e->e.getKey().getY()))
            .forEach(e->result.put(e.getKey(),e.getValue()));
        return Collections.unmodifiableMap(result);
    }
    abstract void draw(String id,int phase);
    private void palette(int code){
        style=Math.floorMod(code,6);
        beam=switch(style){case 1->SPRUCE_LOG;case 2->ACACIA_LOG;case 3,4->OAK_LOG;default->DARK_OAK_LOG;};
        wall=switch(style){case 1->SPRUCE_PLANKS;case 2->SANDSTONE;case 3->OAK_PLANKS;case 5->STONE_BRICKS;default->BIRCH_PLANKS;};
        tile=switch(style){case 1,3->SPRUCE_PLANKS;case 2->SANDSTONE;case 4->OAK_PLANKS;case 5->COBBLESTONE;default->DEEPSLATE_TILES;};
        steps=switch(style){case 1,3->SPRUCE_STAIRS;case 2->SANDSTONE_STAIRS;case 4->OAK_STAIRS;case 5->COBBLESTONE_STAIRS;default->DEEPSLATE_TILE_STAIRS;};
        stone=switch(style){case 2->SANDSTONE;case 5->POLISHED_GRANITE;default->COBBLESTONE;};
        deck=style==1||style==3?SPRUCE_PLANKS:OAK_PLANKS;
    }
    final void put(int x,int y,int z,Block b){put(x,y,z,b.defaultBlockState());}
    final void put(int x,int y,int z,BlockState b){
        if(x<0||x>=width||z<0||z>=depth||y< -1)
            throw new IllegalArgumentException("Outside "+width+"x"+depth+" at "+x+","+y+","+z);
        layer.put(base.offset(x,y,z),b);
    }
    final void box(int x,int y,int z,int x2,int y2,int z2,Block b){
        for(int i=x;i<=x2;i++)for(int j=z;j<=z2;j++)for(int k=y;k<=y2;k++)put(i,k,j,b);
    }
    final void post(int x,int z,int y,int top,Block b){box(x,y,z,x,top,z,b);}
    final void floor(int x,int z,int w,int d,int y,Block b){box(x-w,y-1,z-d,x+w,y-1,z+d,b);}
    final void stair(int x,int y,int z,Block b,Direction face,boolean invert){
        put(x,y,z,b.defaultBlockState().setValue(HORIZONTAL_FACING,face).setValue(HALF,invert?Half.TOP:Half.BOTTOM));
    }
    final void slab(int x,int y,int z,Block b,boolean top){
        put(x,y,z,b.defaultBlockState().setValue(SLAB_TYPE,top?SlabType.TOP:SlabType.BOTTOM));
    }
    final void water(int x,int z){
        put(x,-1,z,STONE_BRICK_SLAB.defaultBlockState().setValue(WATERLOGGED,true));
    }
    final void lamp(int x,int z){
        put(x,0,z,stone);post(x,z,1,2,OAK_FENCE);put(x,3,z,TORCH);
    }
    final void bed(int x,int y,int z){
        var state=WHITE_BED.defaultBlockState().setValue(BedBlock.FACING,NORTH);
        put(x,y,z,state.setValue(BedBlock.PART,BedPart.FOOT));
        put(x,y,z-1,state.setValue(BedBlock.PART,BedPart.HEAD));
    }
    final void climb(int x,int z,int low,int high){
        post(x,z-1,low,high,beam);
        for(int y=low;y<=high;y++)put(x,y,z,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
    }
    final void tree(int x,int z,boolean flower){
        var leaves=(flower?CHERRY_LEAVES:style==1?SPRUCE_LEAVES:OAK_LEAVES).defaultBlockState().setValue(PERSISTENT,true);
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++)if(i*i+j*j<=5){
            put(x+i,4,z+j,leaves);
            if(i*i+j*j<=2)put(x+i,5,z+j,leaves);
            if(i*i+j*j<=3)put(x+i,3,z+j,leaves);
        }
        post(x,z,0,4,flower?CHERRY_LOG:beam);
    }

    /** Half spans include the outside wall. Three-block central passages in large halls. */
    final void room(int x,int y,int z,int w,int d,int h,boolean open){
        floor(x,z,w,d,y,y==0?stone:deck);
        for(int i=-w;i<=w;i++)for(int j=-d;j<=d;j++){
            int a=Math.abs(i),b=Math.abs(j);
            if(a!=w&&b!=d)continue;
            int n=a==w?b:a;
            boolean corner=a==w&&b==d;
            boolean pier=corner||n%4==2;
            if(pier){
                post(x+i,z+j,y,y+h-2,beam);
                put(x+i,y,z+j,stone);
            }else if(!open&&n>=(a==w?1:w>=5?2:1)){
                put(x+i,y,z+j,wall);
                for(int k=1;k<h-1;k++)
                    put(x+i,y+k,z+j,n%2==0?wall:k==1&&style!=1?OAK_FENCE:GLASS);
            }
            put(x+i,y+h-1,z+j,beam.defaultBlockState().setValue(AXIS,a==w?Direction.Axis.Z:Direction.Axis.X));
        }
    }

    final void roof(int x,int y,int z,int w,int d){
        if(style==2){
            floor(x,z,w,d,y+1,SANDSTONE);
            for(int i=-w;i<=w;i++)for(int j=-d;j<=d;j++)
                if((Math.abs(i)==w||Math.abs(j)==d)&&((i+j)&1)==0)slab(x+i,y+1,z+j,SANDSTONE_SLAB,false);
            return;
        }
        for(int j=-d;j<=d;j++){
            int r=d-Math.abs(j);
            int rise=style==1?r:(r+1)/2;
            for(int i=-w;i<=w;i++){
                int a=Math.abs(i),lift=style==0&&a==w&&r<=1?1:0;
                int h=y+rise+lift;
                if(a==w-1&&r>0)post(x+i,z+j,y,h-1,wall);
                if(j==0||lift>0||style!=1&&r%2==1)put(x+i,h,z+j,tile);
                else stair(x+i,h,z+j,steps,j<0?SOUTH:NORTH,false);
                if(j==0)slab(x+i,h+1,z,style==0?DEEPSLATE_TILE_SLAB:COBBLESTONE_SLAB,false);
                if(lift>0)put(x+i,h-1,z+j,tile);
            }
        }
        if(style==1)post(x+w-1,z-1,y,y+d+1,COBBLESTONE);
    }

    /** Palace and academy overhangs, inspired by the capital's three-quarter profile.
     * A square well at the centre lets a later storey pass through the old roof. */
    final void hip(int x,int y,int z,int w,int d,int well,Block trim){
        int span=Math.min(w,d);
        for(int i=-w;i<=w;i++)for(int j=-d;j<=d;j++){
            if(Math.max(Math.abs(i),Math.abs(j))<=well)continue;
            int u=w-Math.abs(i),v=d-Math.abs(j),k=Math.min(u,v);
            int curl=style==2?0:Math.max(0,2-u-v);
            int h=y+curl+(well>=0?k/2:(k*k+span)/(2*span));
            Direction toward=u<v?(i<0?EAST:WEST):(j<0?SOUTH:NORTH);
            if(k==0&&curl==0)stair(x+i,h,z+j,steps,toward,false);
            else put(x+i,h,z+j,k==span||u==v||k==1?trim:tile);
            if(curl>0)put(x+i,h-1,z+j,tile);
            if(u==v||k==span)slab(x+i,h+1,z+j,DEEPSLATE_TILE_SLAB,false);
            if(u==0&&v==0)put(x+i,h+1,z+j,POLISHED_BLACKSTONE_WALL);
            if(k==1&&curl==0)slab(x+i,h-1,z+j,SPRUCE_SLAB,true);
        }
    }
    final void house(int x,int z,int w,int d){
        room(x,0,z,w,d,4,false);
        roof(x,4,z,w+1,d+1);
    }
    final void canopy(int x,int z,int w,int d,int h,Block trim){
        room(x,0,z,w,d,h,true);hip(x,h,z,w+1,d+1,-1,trim);
    }
    final void lane(int x,int z,int len,boolean alongX){
        for(int i=-len;i<=len;i++)for(int j=-2;j<=2;j++){
            int a=x+(alongX?i:j),b=z+(alongX?j:i);
            put(a,-1,b,stone);
            if(Math.abs(j)==2){
                if(i%4==0)post(a,b,0,3,beam);
                slab(a,4,b,STONE_BRICK_SLAB,false);
            }else put(a,4,b,j==0?beam:tile);
            if(j==0)slab(a,5,b,STONE_BRICK_SLAB,false);
        }
    }
    final void flag(int x,int y,int z,Block cloth){
        post(x,z,y,y+5,OAK_FENCE);
        for(int i=1;i<=2;i++)for(int k=4;k<=5;k++)put(x+i,y+k,z,cloth);
    }
    final void loft(int x,int z,int w,int d,int levels,Block trim){
        for(int i=0;i<levels;i++){
            int y=i*5;
            room(x,y,z,w,d,5,false);
            for(int j=-w;j<=w;j++){
                put(x+j,y+4,z+d+1,Math.abs(j)==w?beam:trim);
                if(i!=0){
                    put(x+j,y-1,z+d+1,deck);
                    put(x+j,y,z+d+1,j%2==0?OAK_FENCE:SPRUCE_FENCE);
                }
            }
        }
        if(levels>1)climb(x-w+1,z-d+1,0,5*(levels-1)+2);
        roof(x,5*levels,z,w+1,d+1);
    }
    final void stall(int x,int z,Block cloth){
        for(int i=-3;i<=3;i++){
            for(int j=-1;j<=1;j++)put(x+i,3,z+j,(i&1)==0?cloth:wall);
            if(Math.abs(i)==3)post(x+i,z,0,2,OAK_FENCE);
            if(Math.abs(i)<=2)put(x+i,0,z,i==0?BARREL:deck);
        }
    }
}
