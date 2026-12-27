package dev.realm.frontier.city;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

/**
 * Finishing pass on a mutable copy of a Ward plan. Recolour existing masonry
 * and frame each completed frontage. Reserve shared courts for the final phase
 * so later foundations, beds, doorways and landings cannot inherit a prop.
 */
final class StreetsDesign {
    private final Map<BlockPos,BlockState> plan;
    private final BlockPos origin;
    private final int w,d,region,variant;
    private final Block timber,skin,cap,stair,edge,leaf;

    static void finish(String id,int stage,BlockPos base,int width,int depth,int style,
                       Map<BlockPos,BlockState> blocks) {
        if(id==null || id.isEmpty() || stage<1 || stage>3) return;
        int w=switch(id){
            case "H10" -> 68;
            case "H04","H05","H06","H08","H09","H11","H13","K05" -> 34;
            case "K06" -> 3;
            default -> 17;
        };
        int d=switch(id){
            case "H10" -> 68;
            case "H05","H06","H08","H13","H17","K05" -> 34;
            case "K06" -> 2;
            default -> 17;
        };
        if(width<w || depth<d) return;
        var art=new StreetsDesign(base.offset((width-w)/2,0,(depth-d)/2),w,d,style,blocks);
        if(id.equals("K01")) art.street(stage);
        else if(id.equals("BANK") || id.equals("K01_CANAL")) art.bank(stage);
        else if(id.equals("K05")) art.market(stage);
        else if(id.startsWith("H")) art.homes(id,stage);
        else if(stage==3) art.civic(id);
    }

    private StreetsDesign(BlockPos base,int w,int d,int style,Map<BlockPos,BlockState> blocks){
        this.origin=base;
        this.w=w;
        this.d=d;
        plan=blocks;
        region=Math.floorMod(style,6);
        variant=Math.floorMod(31*Math.floorDiv(base.getX(),17)+19*Math.floorDiv(base.getZ(),17),7);
        // Ward order: river, pine, dunes, meadow, bay, hills.
        timber=switch(region){
            case 0,2 -> STRIPPED_ACACIA_LOG;
            case 1,3 -> STRIPPED_SPRUCE_LOG;
            case 4 -> STRIPPED_OAK_LOG;
            default -> STRIPPED_DARK_OAK_LOG;
        };
        skin=switch(region){
            case 0 -> WHITE_TERRACOTTA;
            case 1 -> SPRUCE_PLANKS;
            case 2 -> CUT_SANDSTONE;
            case 5 -> STONE_BRICKS;
            default -> BIRCH_PLANKS;
        };
        cap=switch(region){
            case 0 -> DEEPSLATE_TILES;
            case 2 -> SANDSTONE;
            case 4 -> DARK_OAK_PLANKS;
            case 5 -> STONE_BRICKS;
            default -> SPRUCE_PLANKS;
        };
        stair=switch(region){
            case 0 -> DEEPSLATE_TILE_STAIRS;
            case 2 -> SANDSTONE_STAIRS;
            case 4 -> DARK_OAK_STAIRS;
            case 5 -> STONE_BRICK_STAIRS;
            default -> SPRUCE_STAIRS;
        };
        edge=switch(region){
            case 0 -> DEEPSLATE_TILE_SLAB;
            case 2 -> SANDSTONE_SLAB;
            case 4 -> DARK_OAK_SLAB;
            case 5 -> STONE_BRICK_SLAB;
            default -> SPRUCE_SLAB;
        };
        leaf=switch(region){
            case 1 -> SPRUCE_LEAVES;
            case 2 -> ACACIA_LEAVES;
            case 4 -> AZALEA_LEAVES;
            default -> OAK_LEAVES;
        };
    }

    private boolean inside(int x,int y,int z){
        return x>=0 && x<w && z>=0 && z<d && y>=-1;
    }
    private BlockState at(int x,int y,int z){
        return inside(x,y,z)?plan.get(origin.offset(x,y,z)):null;
    }
    private void put(int x,int y,int z,BlockState state){
        if(inside(x,y,z)) plan.putIfAbsent(origin.offset(x,y,z),state);
    }
    private void put(int x,int y,int z,Block b){put(x,y,z,b.defaultBlockState());}
    private void post(int x,int z,int lo,int hi,Block block){
        for(int y=lo;y<=hi;y++) put(x,y,z,block);
    }
    private void ledge(int x,int y,int z,Block slab,boolean top){
        put(x,y,z,slab.defaultBlockState().setValue(SLAB_TYPE,top?SlabType.TOP:SlabType.BOTTOM));
    }
    private void bracket(int x,int y,int z,Direction face){
        put(x,y,z,SPRUCE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,face).setValue(HALF,Half.TOP));
    }
    private void bough(int x,int y,int z,Block b){
        put(x,y,z,b.defaultBlockState().setValue(PERSISTENT,true));
    }
    private void bedOfLeaves(int x,int z,int n,boolean east){
        for(int i=0;i<n;i++){
            int a=x+(east?i:0),b=z+(east?0:i);
            put(a,-1,b,DIRT);
            bough(a,0,b,(i+variant)%4==1?FLOWERING_AZALEA_LEAVES:leaf);
            if(i>0 && i<n-1 && (i+variant)%5==0) bough(a,1,b,leaf);
        }
    }
    private void crown(int x,int y,int z,int radius,Block b){
        for(int i=-radius;i<=radius;i++) for(int j=-radius;j<=radius;j++){
            int r=i*i+j*j;
            if(r>radius*radius+1) continue;
            bough(x+i,y,z+j,b);
            if(r<radius*radius-1) bough(x+i,y+1,z+j,b);
            if(r<=radius && (i+j+variant)%3!=0) bough(x+i,y-1,z+j,b);
        }
    }
    private void tree(int x,int z,int height,Block foliage){
        put(x,-1,z,DIRT);
        post(x,z,0,height,foliage==CHERRY_LEAVES?CHERRY_LOG:timber);
        crown(x,height,z,2,foliage);
    }
    private void lamp(int x,int z){
        if(at(x,0,z)!=null || at(x,1,z)!=null || at(x,2,z)!=null || at(x,3,z)!=null) return;
        put(x,-1,z,STONE_BRICKS);
        put(x,0,z,CHISELED_STONE_BRICKS);
        put(x,1,z,timber);
        put(x,2,z,STONE_BRICKS);
        put(x,3,z,TORCH);
    }
    private void path(int x,int z,int x2,int z2){
        for(int a=x;a<=x2;a++) for(int b=z;b<=z2;b++)
            put(a,-1,b,Math.floorMod(a*13+b*7+variant,9)==0?STONE_BRICKS:ANDESITE);
    }

    // Columns are on the outside edges only. The middle remains open for carts.
    private void arcade(int left,int right,int z,int h){
        path(left,z-1,right,z+1);
        for(int x=left;x<=right;x++){
            int end=Math.min(x-left,right-x);
            if(end==0){
                put(x,0,z,STONE_BRICKS);
                post(x,z,1,h-1,timber);
            }
            if(end==1) bracket(x,h-1,z,x==left+1?WEST:EAST);
            put(x,h,z,timber.defaultBlockState().setValue(AXIS,Direction.Axis.X));
            for(int side:new int[]{-1,1}){
                int lift=end==0 && region==0?1:0;
                put(x,h+lift,z+side,stair.defaultBlockState().setValue(HORIZONTAL_FACING,side<0?SOUTH:NORTH));
                if(lift>0) put(x,h,z+side,cap);
            }
            ledge(x,h+1,z,edge,false);
        }
    }

    /** Outward normal is along Z. Keep the centre three bays and all gallery
     * floors free. Upper shutters sit against solid wall panels, never glass. */
    private void front(int x,int z,int span,int floors,int pitch,int normal){
        for(int f=0;f<floors;f++){
            int y=f*pitch;
            for(int i=-span;i<=span;i++){
                int a=x+i,n=Math.abs(i);
                if(n<2) continue;
                boolean pier=n==span || n%4==2;
                for(int k=1;k<pitch-1;k++){
                    var old=at(a,y+k,z);
                    if(old==null) continue;
                    Block b=old.getBlock();
                    if(pier && (b==OAK_LOG || b==SPRUCE_LOG || b==DARK_OAK_LOG || b==ACACIA_LOG))
                        plan.put(origin.offset(a,y+k,z),timber.defaultBlockState());
                    if(!pier && (b==BIRCH_PLANKS || b==OAK_PLANKS || b==SANDSTONE || b==SPRUCE_PLANKS || b==STONE_BRICKS))
                        plan.put(origin.offset(a,y+k,z),skin.defaultBlockState());
                }
                if(pier) bracket(a,y+pitch-2,z+normal,normal>0?NORTH:SOUTH);
                else if((n&1)==1) ledge(a,y+pitch-1,z+normal,SPRUCE_SLAB,true);
            }
        }
    }

    private void homes(String id,int stage){
        // All early additions are on the outside of completed bays. Stage three
        // supplies the courtyard, shared footpaths and projecting timber work.
        if(id.equals("H04")){
            front(5,12,4,2,5,1);
            if(stage>=2) front(16,9,4,3,5,1);
            if(stage==3) front(27,13,4,1,5,1);
        }
        if(id.equals("H05")){
            front(7,13,5,2,5,1);
            if(stage>=2) front(24,10,7,2,5,1);
            if(stage==3) front(23,31,6,3,5,1);
        }
        if(id.equals("H06")){
            front(8,21,5,stage,4,1);
            front(24,19,5,stage,4,1);
        }
        if(stage!=3) return;
        switch(id){
            case "H04" -> row();
            case "H05" -> merchants();
            case "H06" -> apartments();
            case "H10" -> palace();
            default -> neighbourhood(id);
        }
    }

    private void row(){
        // Three staggered stoops, with the tallest shop set back behind the cherry.
        path(0,13,33,16);
        path(10,10,22,13);
        arcade(9,14,12,4);
        arcade(19,23,13,4);
        for(int x:new int[]{5,16,27}){
            int z=x==5?14:x==16?11:15;
            for(int dx=-4;dx<=4;dx++){
                int h=3+(Math.abs(dx)==4?1:0);
                ledge(x+dx,h,z+1,edge,true);
                if(Math.abs(dx)==3) bracket(x+dx,2,z,dx<0?WEST:EAST);
            }
        }
        bedOfLeaves(1,15,3,true);
        bedOfLeaves(19,15,4,true);
        bedOfLeaves(32,5,6,false);
        tree(23,3,5,leaf);
        monitor(16,5,15,5,2);
        flue(3,7,10);
        lamp(10,15);
        lamp(32,14);
        crown(12,5,14,2,CHERRY_LEAVES);
    }

    private void merchants(){
        // Second floor: west door (12,5,8), east door (17,5,6).
        // The public street remains open underneath this staggered crossing.
        for(int x=13;x<=16;x++) for(int z=5;z<=9;z++){
            put(x,4,z,SPRUCE_PLANKS);
            if(z==5 || z==9){
                put(x,5,z,SPRUCE_FENCE);
                if(x==13 || x==16) post(x,z,6,8,timber);
                ledge(x,9,z,edge,false);
            }else put(x,9,z,z==7?timber:cap);
            if(z==7) ledge(x,10,z,edge,false);
        }
        path(0,26,16,32);
        path(11,15,16,25);
        path(17,32,32,33);
        path(30,11,32,32);
        arcade(5,12,25,4);
        arcade(12,17,21,5);
        bedOfLeaves(6,15,3,false);
        bedOfLeaves(6,21,3,false);
        bedOfLeaves(11,14,3,false);
        bedOfLeaves(19,12,4,true);
        tree(3,31,5,leaf);
        lamp(12,23);
        lamp(2,27);
        monitor(23,26,15,6,3);
        flue(29,5,10);
        for(int z:new int[]{17,21}) for(int x:new int[]{7,11}){
            put(x,-1,z,STONE_BRICKS);
            put(x,0,z,CHISELED_STONE_BRICKS);
            ledge(x,1,z,STONE_BRICK_SLAB,false);
        }
        // The trading front has a deep, striped awning, not a solid fourth wall.
        for(int x=17;x<=29;x++){
            put(x,3,33,(x%3==0)?skin:(region==4?BLUE_WOOL:CYAN_WOOL));
            if(x==17 || x==29) bracket(x,2,33,NORTH);
        }
    }

    private void apartments(){
        // Keep x=14..18, z=9..15 clear for both flights and all three landings.
        for(int x=14;x<=18;x++) for(int z=8;z<=17;z++){
            int h=12+(2-Math.abs(16-x));
            put(x,h,z,cap);
            if(x==16) ledge(x,h+1,z,edge,false);
            if(z==8 || z==17) post(x,z,12,h-1,skin);
        }
        for(int x:new int[]{14,18}) for(int y:new int[]{3,7,11}){
            bracket(x,y-1,17,NORTH);
            for(int i=0;i<=2;i++) put(x+(x==14?i:-i),y,16,timber);
        }
        path(0,22,17,26);
        path(18,20,32,22);
        path(11,26,20,32);
        arcade(13,18,27,5);
        monitor(24,13,12,7,2);
        flue(5,11,13);
        tree(2,30,5,leaf);
        bedOfLeaves(19,32,6,true);
        bedOfLeaves(31,14,5,false);
        bedOfLeaves(2,6,5,false);
        lamp(12,31);
        // Projecting reading galleries bridge the ends of the long rear windows.
        for(int x:new int[]{8,24}){
            int z=x==8?5:7;
            front(x,z,5,3,4,-1);
            for(int i=-4;i<=4;i++){
                put(x+i,7,z-1,SPRUCE_PLANKS);
                put(x+i,7,z-2,SPRUCE_PLANKS);
                put(x+i,8,z-2,SPRUCE_FENCE);
                if(Math.abs(i)==4) put(x+i,8,z-1,SPRUCE_FENCE);
                if(Math.abs(i)>=3) bracket(x+i,6,z-1,SOUTH);
                ledge(x+i,11,z-1,edge,true);
            }
        }
    }

    // Clerestory on top of an existing east/west ridge. The short end lights
    // and broken ridge give the chapel, school and upper shops different profiles.
    private void monitor(int x,int z,int roofY,int roofDepth,int radius){
        int y=roofY+(region==2?0:region==1?roofDepth:(roofDepth+1)/2)+1;
        for(int i=-radius;i<=radius;i++){
            int a=x+i;
            for(int j=-1;j<=1;j++){
                int p=z+j;
                if(j!=0) post(a,p,y-1,y,timber);
                else put(a,y,p,timber);
                put(a,y+1,p,Math.abs(i)==radius || i==0?timber:(j==0?skin:GLASS));
                if(j==0){
                    put(a,y+2,p,cap);
                    ledge(a,y+3,p,edge,false);
                }else put(a,y+2,p,stair.defaultBlockState().setValue(HORIZONTAL_FACING,j<0?SOUTH:NORTH));
            }
        }
    }

    private void flue(int x,int z,int y){
        post(x,z,y,y+3,STONE_BRICKS);
        put(x,y+4,z,COBBLESTONE_WALL);
        ledge(x,y+5,z,STONE_BRICK_SLAB,false);
    }

    private void palace(){
        // Preserve the existing court profile, throne aisle and both stairs.
        // Low twin galleries stop at the stock corner towers and frame the pools.
        for(int side:new int[]{-1,1}){
            int c=34+16*side;
            arcade(c-5,c+5,37,4);
            path(c-5,52,c+5,54);
            path(c-1,34,c+1,38);
            for(int x=c-5;x<=c+5;x++){
                for(int z:new int[]{39,51}){
                    if(Math.abs(x-c)<2) continue;
                    ledge(x,0,z,STONE_BRICK_SLAB,false);
                    if(Math.abs(x-c)==5){
                        put(x,1,z,CHISELED_STONE_BRICKS);
                        ledge(x,2,z,STONE_BRICK_SLAB,false);
                    }
                }
            }
            // The east-west council route at z=44..46 is left untouched.
            for(int x:new int[]{c-5,c+5}) for(int z:new int[]{41,49})
                put(x,0,z,SPRUCE_SLAB);
            int inner=34+8*side;
            bedOfLeaves(inner,40,4,false);
            bedOfLeaves(inner,47,4,false);
            for(int z:new int[]{41,49}) tree(34+24*side,z,5,z==41?CHERRY_LEAVES:leaf);
            int outer=34+31*side;
            bedOfLeaves(outer,17,8,false);
            bedOfLeaves(outer,28,9,false);
            tree(outer,12,6,leaf);
            tree(34+12*side,64,5,CHERRY_LEAVES);
            bedOfLeaves(side<0?16:42,65,11,true);
            path(34+6*side-1,34,34+6*side+1,35);
            // Brackets are at the tops of the red colonnade, above both walkways.
            for(int k=4;k<=16;k+=4){
                int a=34+side*k;
                bracket(a-1,8,32,EAST);
                bracket(a+1,8,32,WEST);
                bracket(a,8,33,NORTH);
                put(a,9,33,RED_TERRACOTTA);
            }
            for(int k=8;k<=16;k++){
                int a=34+side*k;
                ledge(a,3,33,STONE_BRICK_SLAB,false);
                if(k%4==0){
                    put(a,4,33,CHISELED_STONE_BRICKS);
                    ledge(a,5,33,STONE_BRICK_SLAB,false);
                }
            }
            // Recesses beside the broad main stair, outside its thirteen treads.
            path(34+side*9-2,34,34+side*9+2,36);
            lamp(34+side*8,35);
            lamp(34+side*8,55);
        }
        // Three bands of paving widen at the foot of the dais, never across it.
        for(int z=38;z<=55;z++){
            int half=z<41 || z>52?6:4;
            for(int dx=-half;dx<=half;dx++) put(34+dx,-1,z,
                Math.abs(dx)==half?POLISHED_ANDESITE:STONE_BRICKS);
        }
    }

    private void neighbourhood(String id){
        switch(id){
            case "H01" -> {
                front(8,8,3,1,4,1);
                path(7,9,9,16);
                path(2,10,10,11);
                bedOfLeaves(1,13,4,true);
                flue(10,4,4);
            }
            case "H02" -> {
                front(8,7,4,1,4,1);
                path(6,8,10,16);
                arcade(5,11,9,3);
                bedOfLeaves(13,2,4,false);
                flue(5,3,4);
            }
            case "H03" -> {
                path(8,0,8,16);
                path(0,8,16,8);
                for(int x:new int[]{4,12}){
                    front(x,15,3,1,4,1);
                    front(x,1,3,1,4,-1);
                }
                // A continuous ridge break unifies the paired dormitories.
                monitor(4,4,4,4,2);
                flue(14,11,4);
                flue(2,12,4);
            }
            case "H07" -> {
                front(5,8,3,2,5,1);
                front(12,14,3,1,4,1);
                path(6,9,8,16);
                path(9,15,14,16);
                bedOfLeaves(1,10,4,false);
                crown(4,6,13,2,CHERRY_LEAVES);
            }
            case "H08" -> {
                front(16,12,8,2,5,1);
                front(6,27,4,1,4,1);
                front(26,26,4,2,5,1);
                path(15,13,17,33);
                path(10,21,22,23);
                arcade(10,14,25,4);
                arcade(18,22,25,4);
                bedOfLeaves(1,29,9,true);
                bedOfLeaves(23,29,9,true);
                tree(4,10,6,leaf);
                tree(29,7,5,CHERRY_LEAVES);
                tree(30,30,6,leaf);
                lamp(12,30);
                lamp(20,30);
            }
            case "H09" -> {
                front(24,12,6,2,5,1);
                path(6,14,26,16);
                path(21,13,27,14);
                bedOfLeaves(1,1,10,true);
                bedOfLeaves(32,6,6,false);
                lamp(5,15);
                lamp(28,15);
                crown(17,5,13,2,CHERRY_LEAVES);
            }
            case "H11" -> {
                for(int x:new int[]{6,27}){
                    front(x,12,4,1,4,1);
                    path(x-1,13,x+1,16);
                    bedOfLeaves(x-4,14,2,true);
                }
                path(13,14,19,16);
                path(8,13,25,14);
                arcade(9,13,13,4);
                arcade(19,23,13,4);
                tree(1,15,4,leaf);
            }
            case "H12" -> {
                front(8,14,6,1,4,1);
                monitor(8,10,4,5,2);
                path(5,15,11,16);
                bedOfLeaves(1,15,4,true);
                bedOfLeaves(12,15,4,true);
            }
            case "H13" -> {
                front(17,13,10,2,5,1);
                front(7,29,5,3,5,1);
                path(13,14,25,16);
                path(14,17,16,33);
                path(3,30,27,32);
                arcade(12,18,23,5);
                monitor(7,24,15,6,3);
                tree(30,6,6,leaf);
                tree(30,25,5,CHERRY_LEAVES);
                bedOfLeaves(30,12,9,false);
                lamp(14,29);
                lamp(26,31);
            }
            case "H14" -> {
                front(8,13,6,2,5,1);
                monitor(8,8,10,6,3);
                path(9,14,15,16);
                bedOfLeaves(15,3,4,false);
            }
            case "H15" -> {
                path(7,13,9,16);
                bedOfLeaves(1,4,4,false);
                bedOfLeaves(15,9,4,false);
                flue(6,3,5);
                flue(10,3,5);
                for(int x:new int[]{4,12}) for(int z:new int[]{4,12}){
                    bracket(x,4,z,z==4?NORTH:SOUTH);
                    ledge(x,4,z+(z==4?-1:1),edge,true);
                }
            }
            case "H16" -> {
                path(1,9,15,10);
                path(1,12,15,13);
                for(int x:new int[]{1,15}){
                    tree(x,5,x==1?6:5,SPRUCE_LEAVES);
                    bedOfLeaves(x,10,4,false);
                }
                lamp(6,15);
                lamp(10,15);
            }
            case "H17" -> {
                front(8,18,5,1,8,1);
                monitor(8,10,8,9,3);
                path(6,19,10,33);
                for(int x:new int[]{1,15}){
                    bedOfLeaves(x,5,11,false);
                    tree(x,28,5,leaf);
                }
                lamp(5,32);
                lamp(11,32);
            }
            default -> { }
        }
    }
    private void civic(String id){
        switch(id){
            case "K02" -> {
                path(5,0,11,3);
                path(5,13,11,16);
                for(int x:new int[]{5,11}){
                    for(int z:new int[]{3,13}) lamp(x,z);
                    for(int z=5;z<=11;z++){
                        int h=4-Math.abs(z-8);
                        bracket(x,h-1,z,z<8?NORTH:SOUTH);
                        if(z==8 || z==6 || z==10)
                            ledge(x,h+2,z,STONE_BRICK_SLAB,false);
                    }
                }
            }
            case "K03" -> {
                path(1,6,5,8);
                path(6,9,8,16);
                tree(2,3,5,leaf);
                bedOfLeaves(11,9,4,true);
                lamp(4,10);
                // Tie the four water tower legs, away from the south ladder.
                for(int x=11;x<=15;x++) for(int z:new int[]{3,7})
                    if(x!=13 || z==3) bracket(x,6,z,z==3?SOUTH:NORTH);
                for(int x:new int[]{11,15}) for(int z=4;z<=6;z++){
                    put(x,6,z,timber);
                    ledge(x,10,z,edge,false);
                }
            }
            case "K04" -> {
                for(int z:new int[]{4,8,12}) path(0,z,16,z);
                for(int x:new int[]{3,8,13}){
                    for(int z:new int[]{3,9,13}) for(int a:new int[]{x-1,x+1})
                        ledge(a,0,z,SPRUCE_SLAB,false);
                }
                bedOfLeaves(0,1,2,false);
                bedOfLeaves(16,14,2,false);
                lamp(6,6);
            }
            case "K06" -> {
                // Signboard shade, leaving the north torch and reading bay clear.
                for(int x=0;x<3;x++) ledge(x,3,1,edge,true);
                bracket(2,2,1,NORTH);
                path(0,0,2,1);
            }
            case "K07" -> {
                // A lookout roof flares over the elbow; no pillar occupies the
                // approach to the inner ladder, west walk or southern walk.
                for(int x:new int[]{6,10}) for(int z:new int[]{6,10})
                    post(x,z,7,10,timber);
                for(int x=5;x<=11;x++) for(int z=5;z<=11;z++){
                    int a=Math.abs(x-8),b=Math.abs(z-8);
                    int ring=Math.max(a,b),y=14-ring;
                    if(a==3 && b==3) y++;
                    put(x,y,z,ring==1?timber:cap);
                    if(a==b) ledge(x,y+1,z,edge,false);
                    if(ring==2) put(x,11,z,timber);
                }
                for(int z=7;z<=15;z+=4){
                    post(11,z,0,3,STONE_BRICKS);
                    bracket(11,4,z,WEST);
                }
                for(int x=1;x<=9;x+=4){
                    post(x,5,0,3,STONE_BRICKS);
                    bracket(x,4,5,SOUTH);
                }
                // Shallow moat lining; waterlogged bottom slabs never require
                // excavation or a source block outside the ward.
                for(int x=0;x<=16;x++) for(int z=0;z<=16;z++){
                    int r=Math.max(6-z,x-10);
                    if(r>=3 && r<=5)
                        put(x,-1,z,STONE_BRICK_SLAB.defaultBlockState().setValue(WATERLOGGED,true));
                    else if(r==2 || r==6) put(x,-1,z,STONE_BRICKS);
                }
            }
            case "K08" -> {
                // Independent trusses on the edges, with five clear blocks
                // below the soffit and no fittings on the machine lanes.
                for(int z:new int[]{5,11}){
                    for(int x=0;x<=16;x++){
                        int step=Math.abs(x-8)%6;
                        if(x==2 && z==11) put(x,10,z,timber); // ladder landing
                        else if(step==0) post(x,z,8,10,timber);
                        else put(x,8+Math.abs(3-step),z,timber);
                        put(x,11,z,cap);
                        if(step==1 || step==5) bracket(x,5,z,step==1?WEST:EAST);
                    }
                }
                for(int x:new int[]{2,8,14}) for(int z=6;z<=10;z++)
                    put(x,11,z,timber.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
                path(6,0,10,16);
                lamp(4,13);
                lamp(12,3);
            }
            case "K09" -> {
                path(0,7,16,8);
                path(10,5,10,12);
                for(int i=0;i<6;i++){
                    path(1+i,6-i/2,2+i,7-i/2);
                    path(10+i,9+i/2,11+i,10+i/2);
                }
                bedOfLeaves(1,1,5,true);
                bedOfLeaves(11,15,5,true);
                bedOfLeaves(15,2,4,false);
                crown(4,6,4,2,CHERRY_LEAVES);
                for(int x=11;x<=13;x++) ledge(x,0,6,STONE_BRICK_SLAB,false);
            }
            default -> { }
        }
    }

    private void market(int stage){
        // A fan of warm paving widens into the court, leaving the through lanes
        // and the entire central trading floor free of props.
        for(int x=11;x<=30;x++) for(int z=9;z<=25;z++){
            int u=x-20,v=z-17;
            int r=u*u+v*v;
            if(r>72) continue;
            Block b=r<=5?POLISHED_GRANITE:r<=12?POLISHED_ANDESITE:
                (r>=31 && r<=46)?STONE_BRICKS:ANDESITE;
            pave(x,z,b);
            if(stage==3) put(x,-1,z,b);
        }
        if(stage!=3) return;
        front(20,5,7,2,5,1);
        arcade(12,20,10,4);
        arcade(21,27,10,4);
        path(2,13,8,22);
        path(11,24,26,27);
        path(29,14,32,21);
        bedOfLeaves(1,14,3,true);
        bedOfLeaves(29,8,4,true);
        bedOfLeaves(29,25,4,true);
        tree(11,3,6,leaf);
        lamp(10,14);
        lamp(26,24);
    }
    // The path veers up to two blocks inside the parcel and returns to zero
    // at every seam. All paving is full height; no falling gravel or hidden fill.
    private static final int[] BEND={0,0,1,1,2,2,2,1,0,-1,-1,-2,-2,-1,-1,0,0};
    private void pave(int x,int z,Block block){
        var old=at(x,-1,z);
        if(old==null) return;
        Block b=old.getBlock();
        if(b==GRAVEL || b==ANDESITE || b==POLISHED_ANDESITE || b==STONE_BRICKS)
            plan.put(origin.offset(x,-1,z),block.defaultBlockState());
    }

    private void street(int stage){
        int sx=(variant&1)==0?1:-1,sz=(variant&2)==0?1:-1;
        for(int x=0;x<17;x++) for(int z=0;z<17;z++){
            int a=x-8,b=z-8;
            int u=Math.abs(a-sx*BEND[z]),v=Math.abs(b-sz*BEND[x]);
            int band=Math.min(u,v),r=a*a+b*b;
            int grain=Math.floorMod(x*13+z*17+variant*3,11);
            Block surface;
            if(r<=2) surface=region==2?CUT_SANDSTONE:POLISHED_ANDESITE;
            else if(r<=10) surface=region==2?SANDSTONE:STONE_BRICKS;
            else if(band<=1) surface=grain<2?COBBLESTONE:ANDESITE;
            else if(band==2) surface=region==2?CUT_SANDSTONE:STONE_BRICKS;
            else if(band<=4) surface=grain<3?POLISHED_ANDESITE:STONE;
            else surface=grain==1?MOSSY_COBBLESTONE:COARSE_DIRT;
            pave(x,z,surface);
        }
        if(stage!=3) return;
        // All four existing street mouths retain their eleven-block clearance.
        for(int x:new int[]{1,15}) for(int z:new int[]{1,15}){
            if((x==z)==(sx>0) && (variant==0 || (x==1)==(sz>0))){
                tree(x,z,4+variant%3,region==0 && variant<4?CHERRY_LEAVES:leaf);
                bedOfLeaves(x,z==1?2:14,1,true);
            }else if((x+z+variant)%3!=0){
                bedOfLeaves(x==1?1:14,z,2,true);
                put(x,-1,z==1?2:14,STONE_BRICKS);
                ledge(x,0,z==1?2:14,STONE_BRICK_SLAB,false);
            }
        }
    }

    private void bank(int stage){
        // The canal continues east/west. A jagged stone apron makes two landings,
        // leaving the middle three wet rows and both towpaths continuous.
        int mirror=(variant&1)==0?1:-1;
        for(int x=0;x<17;x++) for(int z=2;z<=14;z++){
            int r=Math.abs(z-8);
            if(r<3) continue;
            int line=4+Integer.signum(mirror*(z-8))*BEND[x]/2;
            Block surface=r==3?STONE_BRICKS:r==line?POLISHED_ANDESITE:
                ((x+z+variant)%6==0?COBBLESTONE:ANDESITE);
            pave(x,z,surface);
        }
        if(stage<2) return;
        // Raise the back pair and let the outer sprays trail over the bank.
        for(int x:new int[]{2,14}) for(int z:new int[]{2,14}){
            int dir=z<8?1:-1,hand=x<8?1:-1;
            if(hand*dir==mirror){
                crown(x+hand,6,z,2,CHERRY_LEAVES);
                crown(x+2*hand,4,z+dir,1,CHERRY_LEAVES);
            }else crown(x,4,z+dir,2,leaf);
            bough(x,3,z+3*dir,leaf);
            bough(x,2,z+3*dir,leaf);
            bedOfLeaves(x==2?1:12,z-dir,4,true);
        }
        if(stage!=3) return;
        for(int x:new int[]{6,10}){
            int out=x==6?-1:1;
            for(int z=4;z<=12;z++){
                int delta=Math.abs(z-8),h=2-delta/2;
                if(delta<=2) bracket(x,h-1,z,z<8?NORTH:SOUTH);
                if(delta==2 || delta==4){
                    put(x,h+1,z,timber);
                    ledge(x,h+2,z,STONE_BRICK_SLAB,false);
                }
                if(delta<=1) ledge(x+out,h,z,SPRUCE_SLAB,true);
            }
        }
        for(int dir:new int[]{-1,1}){
            int left=dir*mirror>0?2:11;
            int z=8+dir*2;
            for(int i=0;i<4;i++){
                // Low waterside shelves, away from the stair.
                put(left+i,0,z,SPRUCE_SLAB);
                if(i==1 || i==2) put(left+i,0,z+dir,SPRUCE_SLAB);
            }
            put(left,1,z,OAK_FENCE);
            put(left+3,1,z,OAK_FENCE);
        }
        // A second colour under the bridge reads as a curved arch from the water.
        for(int x=7;x<=9;x++) for(int z=6;z<=10;z++){
            int h=1-Math.abs(z-8)/2;
            ledge(x,h,z,SPRUCE_SLAB,true);
        }
        // Two roofed crossings per seven bays. Other spans stay open so their
        // cherries and changing silhouettes are visible along the water.
        if(variant<2) coveredBridge();
    }

    private void coveredBridge(){
        for(int z:new int[]{5,11}){
            for(int x:new int[]{6,10}){
                post(x,z,3,6,timber);
                bracket(x,5,z==5?6:10,z==5?NORTH:SOUTH);
            }
            for(int x=6;x<=10;x++) put(x,6,z,timber.defaultBlockState().setValue(AXIS,Direction.Axis.X));
        }
        for(int x=5;x<=11;x++) for(int z=4;z<=12;z++){
            int a=Math.abs(x-8),b=Math.abs(z-8);
            int level=7+(3-a)/2+(a==3 && b==4?1:0);
            if(a==0){
                put(x,level,z,cap);
                ledge(x,level+1,z,edge,false);
            }else if((a&1)==0) put(x,level,z,cap);
            else put(x,level,z,stair.defaultBlockState().setValue(HORIZONTAL_FACING,x<8?EAST:WEST));
            if(a==2) put(x,6,z,timber.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
            if(a==3 && b==4) put(x,level-1,z,cap);
        }
    }
}
