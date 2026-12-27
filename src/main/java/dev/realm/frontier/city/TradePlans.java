package dev.realm.frontier.city;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Guild, industry, freight and harbour drawings. No access to a level or inventory.
 * A phase only adds cells. All addresses are relative to the NW standing block. */
abstract class TradePlans {
    static final int[] SIGNS={-1,1};
    static final Block COPPER=WAXED_EXPOSED_CUT_COPPER, GREEN=WAXED_WEATHERED_CUT_COPPER,
        TRIM=POLISHED_DEEPSLATE, LIGHT=OCHRE_FROGLIGHT;
    final Map<BlockPos,BlockState> layer=new LinkedHashMap<>();
    final Map<BlockPos,BlockState> complete=new LinkedHashMap<>();
    BlockPos base;
    int w,d,c,k,style;
    Block wall,timber,deck,roof,step,slab,stone,cloth;

    static int width(String id){
        return switch(id){
            case "D08" -> 5;
            case "D09","D10","D11","D12","D13","E05","E08","E10","F09","F11","F12" -> 3;
            case "D01","D04","D06","E07","E09","E11","E12" -> 2;
            default -> 1;
        };
    }
    static int depth(String id){
        return switch(id){
            case "F11","F12" -> 4;
            case "D08","D13" -> 3;
            case "D01","D09","D10","D11","E05","E10","E11","F03","F04","F09" -> 2;
            default -> 1;
        };
    }
    static BlockPos input(BlockPos base,int width,int depth){return base.offset(width/2-3,0,depth-2);}
    static BlockPos output(BlockPos base,int width,int depth){return base.offset(width/2+3,0,depth-2);}

    static Map<BlockPos,BlockState> plan(String id,int stage,BlockPos base,int width,int depth,int style){
        if(id==null||id.isBlank()||stage<1||stage>3||width<width(id)*17||depth<depth(id)*17)
            throw new IllegalArgumentException("Invalid trade footprint "+id+" "+width+"x"+depth+" stage "+stage);
        TradePlans p=switch(id.charAt(0)){
            case 'C','D' -> new TradeWorks();
            case 'E','F' -> new TradeRoutes();
            default -> throw new IllegalArgumentException("No trade plan "+id);
        };
        p.w=width;p.d=depth;p.c=width/2;p.k=depth/2;p.style=style;p.base=base;
        p.palette(style);
        for(int phase=1;phase<=stage;phase++){
            p.draw(id,phase);
            p.apron(id,phase);
            p.layer.forEach(p.complete::putIfAbsent);
            p.layer.clear();
        }
        Map<BlockPos,BlockState> ordered=new LinkedHashMap<>();
        p.complete.entrySet().stream().sorted(Comparator.comparingInt(e->e.getKey().getY()))
            .forEach(e->ordered.put(e.getKey(),e.getValue()));
        return ordered;
    }

    abstract void draw(String id,int phase);
    private void palette(int index){
        boolean pine=index==1,sand=index==2,sea=index==3,hill=index==5;
        wall=sand?SMOOTH_SANDSTONE:pine?STRIPPED_SPRUCE_WOOD:hill?BRICKS:WHITE_TERRACOTTA;
        timber=sand?STRIPPED_ACACIA_LOG:pine?SPRUCE_LOG:sea?STRIPPED_OAK_LOG:STRIPPED_DARK_OAK_LOG;
        deck=sand?ACACIA_PLANKS:pine||sea?SPRUCE_PLANKS:DARK_OAK_PLANKS;
        stone=sand?CUT_SANDSTONE:pine?COBBLESTONE:hill?POLISHED_GRANITE:STONE_BRICKS;
        roof=sand?RED_SANDSTONE:sea?DARK_PRISMARINE:hill?BRICKS:DEEPSLATE_TILES;
        step=sand?RED_SANDSTONE_STAIRS:sea?DARK_PRISMARINE_STAIRS:hill?BRICK_STAIRS:DEEPSLATE_TILE_STAIRS;
        slab=sand?RED_SANDSTONE_SLAB:sea?DARK_PRISMARINE_SLAB:hill?BRICK_SLAB:DEEPSLATE_TILE_SLAB;
        cloth=sand?CYAN_WOOL:pine?GREEN_WOOL:sea?BLUE_WOOL:hill?YELLOW_WOOL:RED_WOOL;
    }

    final void put(int x,int y,int z,Block b){put(x,y,z,b.defaultBlockState());}
    final void put(int x,int y,int z,BlockState b){
        if(x<0||x>=w||z<0||z>=d||y< -1||y>43)
            throw new IllegalArgumentException("Trade drawing outside "+w+"x"+d+" at "+x+","+y+","+z);
        layer.put(base.offset(x,y,z),b);
    }
    final void box(int x,int y,int z,int x2,int y2,int z2,Block b){
        for(int i=x;i<=x2;i++)for(int j=y;j<=y2;j++)for(int l=z;l<=z2;l++)put(i,j,l,b);
    }
    final void yard(int a,int b,int u,int v,Block floor){
        for(int x=a;x<=u;x++)for(int z=b;z<=v;z++)
            put(x,-1,z,x==a||x==u||z==b||z==v?stone:floor);
    }
    final void pillar(int x,int z,int h){
        box(x,0,z,x,Math.min(1,h),z,stone);
        box(x,2,z,x,h,z,timber);
        if(h>=6)put(x,h-1,z,COPPER);
    }
    final void beam(int x,int y,int z,int len,boolean east){
        var state=timber.defaultBlockState().setValue(AXIS,east?Direction.Axis.X:Direction.Axis.Z);
        for(int l=0;l<len;l++)put(x+(east?l:0),y,z+(east?0:l),state);
    }
    final void stairs(int x,int y,int z,Block b,Direction face){
        put(x,y,z,b.defaultBlockState().setValue(StairBlock.FACING,face));
    }
    final void lamp(int x,int z,int h){
        box(x,0,z,x,1,z,TRIM);
        box(x,2,z,x,h-1,z,timber);
        put(x,h,z,LIGHT);put(x,h+1,z,slab);
    }
    private void apron(String id,int phase){
        if(phase==1){
            yard(c-4,d-3,c+4,d-1,SMOOTH_STONE);
            put(c-3,0,d-2,BARREL.defaultBlockState().setValue(FACING,SOUTH));
            put(c+3,0,d-2,BARREL.defaultBlockState().setValue(FACING,SOUTH));
            put(c-3,-1,d-2,BLUE_CONCRETE);put(c+3,-1,d-2,ORANGE_CONCRETE);
        }
        if(phase==2){
            lamp(c-5,d-2,3);lamp(c+5,d-2,3);
            put(c-4,0,d-2,BLUE_CONCRETE);put(c+4,0,d-2,ORANGE_CONCRETE);
        }
        if(phase==3){
            for(int s:SIGNS){
                int x=c+3*s;
                if(id.equals("E04")||id.equals("E05")||id.equals("E06")||id.equals("F04"))
                    put(x,0,d-3,AllBlocks.PACKAGER.getDefaultState().setValue(FACING,NORTH));
                for(int j=-1;j<=1;j++)put(x+j,3,d-2,j==0?WHITE_WOOL:s<0?BLUE_WOOL:ORANGE_WOOL);
            }
            beam(c-5,4,d-2,11,true);
            put(c,5,d-2,GREEN);
        }
    }

    // Reversible orientation of the ridge gives open sheds for road, rail and waterside fronts.
    final void hall(int mid,int start,int end,int r,int h,boolean alongX){
        int span=end-start;
        for(int i=start;i<=end;i++){
            boolean truss=i==start+1||i==end-1||(i>start+2&&i<end-2&&(i-start-1)%6==0);
            for(int u=-r;u<=r;u++){
                int x=alongX?i:mid+u,z=alongX?mid+u:i;
                int high=h+r-Math.abs(u);
                boolean corner=(i==start||i==end)&&Math.abs(u)==r;
                if(u==0){put(x,high,z,roof);put(x,high+1,z,slab);}
                else if(corner&&style==0)put(x,high+1,z,slab);
                else if(span>8&&Math.abs(u)<=2&&(i-start)%6>=3&&(i-start)%6<=4)put(x,high,z,LIGHT_BLUE_STAINED_GLASS);
                else stairs(x,high,z,step,alongX?u<0?SOUTH:NORTH:u<0?EAST:WEST);
                if(truss){
                    if(Math.abs(u)==r-1)pillar(x,z,h-1);
                    if(Math.abs(u)<r)put(x,h,z,timber);
                    if(u==0)box(x,h+1,z,x,high-1,z,timber);
                    else if(Math.abs(u)<r-1)put(x,high-1,z,Math.abs(u)==1?wall:timber);
                    if(Math.abs(u)==r-2)put(x,h-1,z,LIGHT);
                }
            }
        }
        for(int side:SIGNS){
            int edge=mid+side*(r-1);
            beam(alongX?start:edge,h,alongX?edge:start,span+1,alongX);
        }
    }
    final void chimney(int x,int z,int h){
        for(int y=0;y<h;y++){
            int r=y<4?2:1;
            for(int u=-r;u<=r;u++)for(int v=-r;v<=r;v++)if(Math.max(Math.abs(u),Math.abs(v))==r)
                put(x+u,y,z+v,y==h-1||y==4?TRIM:y%6==0?POLISHED_GRANITE:BRICKS);
        }
    }
    final void silo(int x,int z,int r,int h,Block jacket){
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            int d2=i*i+j*j;
            if(d2>r*r+r/2)continue;
            int edge=(int)Math.round(Math.sqrt(d2));
            if(edge==r){
                for(int y=2;y<h;y++)put(x+i,y,z+j,y%5==2?TRIM:i==0&&y%5==4?LIGHT:jacket);
                if(i==0||j==0)pillar(x+i,z+j,2);
            }
            put(x+i,h+r-edge,z+j,edge==r?COPPER:roof);
            put(x+i,2,z+j,TRIM);
        }
        put(x,0,z,BARREL);
        put(x,1,z,HOPPER);
    }
    final void vault(int x,int z,int length){
        for(int j=0;j<length;j++)
            put(x+j,0,z,AllBlocks.ITEM_VAULT.getDefaultState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS,Direction.Axis.X));
    }
    final void crank(int x,int y,int z,Direction face){
        put(x,y,z,AllBlocks.HAND_CRANK.getDefaultState().setValue(FACING,face));
    }
    final void press(int x,int z){
        put(x,0,z,AllBlocks.DEPOT.get());
        put(x,2,z,AllBlocks.MECHANICAL_PRESS.getDefaultState().setValue(HORIZONTAL_FACING,SOUTH));
        crank(x,2,z+1,SOUTH);
    }
    final void saw(int x,int z){
        put(x,0,z,AllBlocks.MECHANICAL_SAW.getDefaultState().setValue(FACING,UP)
            .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE,true));
        crank(x+1,0,z,EAST);
    }
    final void mill(int x,int z){
        put(x,0,z,PlantMachines.gear(Direction.Axis.X));
        put(x,1,z,AllBlocks.MILLSTONE.get());
        crank(x,0,z+1,SOUTH);
    }
    final void mixer(int x,int z){
        put(x,0,z,AllBlocks.BASIN.get());
        put(x,2,z,AllBlocks.MECHANICAL_MIXER.get());
        put(x+1,2,z,AllBlocks.COGWHEEL.getDefaultState().setValue(AXIS,Direction.Axis.Y));
        put(x+1,1,z,PlantMachines.gear(Direction.Axis.X));
        crank(x+1,1,z+1,SOUTH);
    }
    /** Mouth faces south. Top feed, west fuel, bottom pickup are ordinary hopper semantics. */
    final void furnace(int x,int z,Block type){
        put(x,0,z,BARREL.defaultBlockState().setValue(FACING,SOUTH));
        put(x,1,z,HOPPER);
        put(x,2,z,type.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
        put(x,3,z,HOPPER);
        put(x,4,z,BARREL.defaultBlockState().setValue(FACING,SOUTH));
        put(x-1,2,z,HOPPER.defaultBlockState().setValue(HopperBlock.FACING,EAST));
        put(x-1,3,z,BARREL.defaultBlockState().setValue(FACING,SOUTH));
        box(x-1,0,z,x-1,1,z,BRICKS);
        box(x+1,0,z,x+1,4,z,BRICKS);
        box(x-1,5,z,x+1,5,z,TRIM);
    }
}
