package dev.realm.frontier.city;

import java.util.Collections;
import java.util.LinkedHashMap;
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
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE;

/**
 * The mill, engine court and rolling shop share a rear arcade. Positive Z is the visitor side.
 * Each phase extends the preceding plan. No changing walls, neighbouring rail connections,
 * containers or live lights are needed to keep the finished shell intact.
 */
final class IronHall {
    private final Map<BlockPos,BlockState> plan=new LinkedHashMap<>();
    private static final Block IRON=POLISHED_DEEPSLATE;
    private static final Block BAND=WAXED_EXPOSED_CUT_COPPER;
    private static final Block GRILL=WAXED_WEATHERED_COPPER_GRATE;
    private static final Block LIGHT=OCHRE_FROGLIGHT;
    private static final BlockState X=log(Direction.Axis.X), Y=log(Direction.Axis.Y), Z=log(Direction.Axis.Z);

    static Map<BlockPos,BlockState> shell(int stage) {
        if(stage<0||stage>3)throw new IllegalArgumentException("Unknown ironworks phase "+stage);
        IronHall h=new IronHall();
        if(stage>=1)h.foundation();
        if(stage>=2)h.frame();
        if(stage>=3)h.finish();
        return Collections.unmodifiableMap(h.plan);
    }

    private static BlockState log(Direction.Axis axis) {
        return STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,axis);
    }
    private static BlockState stair(Block type,Direction facing,boolean inverted) {
        return type.defaultBlockState().setValue(HORIZONTAL_FACING,facing).setValue(HALF,inverted?Half.TOP:Half.BOTTOM);
    }
    private static BlockState slab(Block type,boolean high) {
        return type.defaultBlockState().setValue(SLAB_TYPE,high?SlabType.TOP:SlabType.BOTTOM);
    }
    private void at(int x,int y,int z,Block b){at(x,y,z,b.defaultBlockState());}
    private void at(int x,int y,int z,BlockState state) {
        if(x < -8||x>25||Math.abs(z)>8||y<0||y>18)throw new IllegalArgumentException("Ironworks outside its lots");
        // A beam may meet another at a joint, but no piece may replace previous construction.
        plan.putIfAbsent(new BlockPos(x,y,z),state);
    }
    private void along(int a,int b,int y,int z,BlockState s){for(int x=a;x<=b;x++)at(x,y,z,s);}
    private void depth(int x,int y,int a,int b,BlockState s){for(int z=a;z<=b;z++)at(x,y,z,s);}
    private void post(int x,int z,int from,int to){
        for(int y=from;y<=to;y++){
            if(y==1)at(x,y,z,DEEPSLATE_BRICKS);
            else if(y==2)at(x,y,z,CHISELED_TUFF_BRICKS);
            else if(y==3)at(x,y,z,IRON);
            else if(y==to&&to>4)at(x,y,z,BAND);
            else at(x,y,z,Y);
        }
    }

    // The paving already shows the two machine beds, inlaid drainage lines and the public aisle.
    private void foundation(){
        for(int x=-8;x<=25;x++)for(int z=-8;z<=8;z++){
            Block paving=POLISHED_ANDESITE;
            if(x==-8||x==25||z==-8||z==8)paving=TUFF_BRICKS;
            else if(z==7||z==6||x>=8&&x<=10&&z>=-3)paving=SMOOTH_STONE;
            else if(z==5||z==-6)paving=(x+8)%5==0?CHISELED_TUFF_BRICKS:POLISHED_TUFF;
            else if((x==-6||x==19)&&z>=-3||z==-3&&x>=-6&&x<=19)paving=STONE_BRICKS;
            else if((x==-3||x==3||x==14||x==22)&&z<=4)paving=POLISHED_TUFF;
            if(z==8&&(x>=7&&x<=11||x==19||x==4||x==5||x==22||x==23))paving=SMOOTH_STONE;
            if(z==8&&(x==-7||x==4||x==5||x>=8&&x<=10||x==19||x==22||x==23))
                at(x,0,z,stair(x>=8&&x<=10?POLISHED_TUFF_STAIRS:STONE_BRICK_STAIRS,NORTH,false));
            else at(x,0,z,paving);
        }
        for(int x:new int[]{-8,3,14,25}){
            post(x,-7,1,4);
            post(x==3?2:x,2,1,4);
        }
        post(-8,6,1,4);
        post(-7,5,1,4);
        for(int x:new int[]{-4,1,8,15})post(x,-3,1,3);
        for(int x:new int[]{-5,-1,2})post(x,4,1,Math.min(3,4-x));
        for(int x:new int[]{20,24})for(int z:new int[]{-4,0})post(x,z,1,3);
        for(int x:new int[]{-8,-3,3,8,14,19,25}){
            at(x,1,-8,DEEPSLATE_BRICKS);at(x,2,-8,POLISHED_TUFF);
            at(x,3,-8,BRICKS);at(x,4,-8,BRICKS);
        }
        // Three steps beside the gear train. The player stands at (5,4,5) facing the raw barrel.
        for(int x=4;x<=5;x++){
            for(int y=1;y<=3;y++){
                int z=8-y;
                at(x,y,z,stair(STONE_BRICK_STAIRS,NORTH,false));
                for(int h=1;h<y;h++)at(x,h,z,h==1?TUFF_BRICKS:BRICKS);
            }
            at(x,1,5,TUFF_BRICKS);at(x,2,5,BRICKS);at(x,3,5,SPRUCE_PLANKS);
        }
        // On the exit side two rows of open risers lead up to the press gallery.
        for(int x=22;x<=23;x++)for(int y=1;y<=6;y++){
            int z=7-y;
            at(x,y,z,stair(y<3?STONE_BRICK_STAIRS:SPRUCE_STAIRS,NORTH,false));
            if(y>1)at(x,y-1,z,stair(y<3?STONE_BRICK_STAIRS:DARK_OAK_STAIRS,SOUTH,true));
        }
        for(int x:new int[]{22,23})post(x,3,1,2);
        for(int x:new int[]{22,23})post(x,1,1,4);
    }

    private void frame(){
        post(-8,2,5,8);
        post(-8,6,5,12);
        post(-7,5,5,8);
        for(int x:new int[]{-8,3,14,25}){
            int crown=x==25?10:12;
            post(x,-7,5,crown);
            if(x!=-8)post(x==3?2:x,2,5,crown);
            depth(x,crown,-7,x==-8?6:2,Z);
            // Paired triangular knees on the inside of the longitudinal frame.
            at(x,crown-1,-6,stair(DARK_OAK_STAIRS,NORTH,true));
            if(x!=-8)at(x,crown-1,1,stair(DARK_OAK_STAIRS,SOUTH,true));
        }
        rearArcade();
        millTrestle();
        crossing();
        pressGallery();
        // Horizontal support faces are already present when these are attached.
        for(int y=1;y<=8;y++){
            at(-7,y,6,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
            at(3,y,-6,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
        }
    }

    private void rearArcade(){
        // Deep window openings in the brick spine. The wet bay is open for the blower and its riser.
        int[] piers={-8,-3,3,8,14,19,25};
        for(int x:piers){
            int crown=x<14?12:10;
            for(int y=5;y<=crown;y++)at(x,y,-8,y==crown-2?POLISHED_TUFF:BRICKS);
        }
        for(int n=1;n<piers.length;n++){
            int a=piers[n-1],b=piers[n],top=a<14?12:10;
            for(int x=a+1;x<b;x++){
                int inset=Math.min(x-a,b-x);
                at(x,1,-8,TUFF_BRICKS);
                at(x,2,-8,BRICKS);
                at(x,3,-8,POLISHED_TUFF);
                if(a==8){
                    at(x,top,-8,X);
                    continue;
                }
                int spring=top-(inset==1?2:1);
                for(int y=4;y<spring;y++)
                    at(x,y,-8,y==6?STRIPPED_SPRUCE_WOOD:LIGHT_GRAY_STAINED_GLASS);
                at(x,spring,-8,inset==1?stair(BRICK_STAIRS,x-a==1?WEST:EAST,true):BRICKS.defaultBlockState());
                for(int y=spring+1;y<=top;y++)at(x,y,-8,BRICKS);
            }
        }
        // Seats below the transverse line shaft, leaving all sides of its live gears accessible.
        for(int x:new int[]{-4,0,8,15,23}){
            post(x,-5,1,4);at(x,5,-5,IRON);
            at(x,4,-6,stair(TUFF_BRICK_STAIRS,SOUTH,true));
        }
    }

    private void millTrestle(){
        // A stepped stringer follows the rising eight-block run exactly one level below the belt.
        for(int x=-5;x<=3;x++){
            int y=5-x;
            at(x,y,4,X);
            if(y>2)at(x,y-1,4,stair(DARK_OAK_STAIRS,WEST,true));
        }
        for(int x:new int[]{-5,-1,2}){
            int cap=4-x;
            post(x,4,4,cap);
            if(cap>=4){
                at(x-1,cap-1,4,stair(DARK_OAK_STAIRS,EAST,true));
                if(x!=-5)at(x-1,cap,4,Y);
            }
        }
        // Open brick vault below the western turntable. Its upper bearing sits at y=8.
        for(int z=-3;z<=4;z++){
            at(-6,8,z,Z);
            if(z==-3||z==1||z==4){
                for(int y=1;y<=7;y++)at(-6,y,z,y<=2?TUFF_BRICKS:y==7?IRON:BRICKS);
            }else{
                at(-6,7,z,stair(BRICK_STAIRS,z==-2||z==2?NORTH:SOUTH,true));
            }
        }
        // Walk west from the mill ladder, then behind the vertical bearing to reach the rear gallery.
        depth(-8,8,-6,5,SPRUCE_PLANKS.defaultBlockState());
        for(int z:new int[]{-6,-3,1,5}){
            at(-8,7,z,Z);
            at(-8,7,z-1,stair(DARK_OAK_STAIRS,SOUTH,true));
        }
        for(int x=-8;x<=-7;x++)at(x,8,-6,SPRUCE_PLANKS);
        at(-7,8,-5,GRILL);
        // Elevated bearings support the two horizontal intake rollers.
        for(int x=4;x<=5;x++){
            at(x,2,4,IRON);
            if(x==4)at(x,1,4,TUFF_BRICKS);
        }
        at(5,1,4,stair(TUFF_BRICK_STAIRS,EAST,true));
    }

    private void crossing(){
        // The conveyor itself remains entirely in daylight at y=9. Twin lower chords and short
        // king posts carry it; no diagonal extends above the underside of the belt.
        along(-6,10,8,-3,X);
        for(int x:new int[]{-4,1,8,15}){
            int top=x==15?5:7;
            post(x,-3,4,top);
            for(int sign:new int[]{-1,1}){
                var toward=sign>0?WEST:EAST;
                int knee=x+sign;
                if(knee==3||knee==6||knee==12)continue;
                at(knee,top,-3,stair(DARK_OAK_STAIRS,toward,true));
                at(knee,top-1,-3,stair(DARK_OAK_STAIRS,toward,true));
            }
        }
        for(int x=-5;x<=9;x++){
            if(x!=3&&x!=6)at(x,6,-3,X);
            if(x==-2||x==4||x==5||x==9)at(x,7,-3,GRILL);
        }
        // Behind the conveyor. The north ladder interrupts one plank, with a step-off on both sides.
        for(int x=-6;x<=10;x++){
            if(x!=3)at(x,8,-6,SPRUCE_PLANKS);
            if(x==-6)continue;
            at(x,8,-5,x%4==0?Z:SPRUCE_PLANKS.defaultBlockState());
            at(x,8,-4,x%4==0?Z:GRILL.defaultBlockState());
        }
        for(int x:new int[]{-4,0,4,8}){
            at(x,7,-4,stair(DARK_OAK_STAIRS,SOUTH,true));
            at(x,7,-6,stair(DARK_OAK_STAIRS,NORTH,true));
        }
        // The ore line is two blocks lower than the bridge. The chute at (11,-2) stays clear.
        along(13,17,6,-3,X);
        for(int x:new int[]{13,17})at(x,5,-3,stair(DARK_OAK_STAIRS,x==13?EAST:WEST,true));
        at(18,6,-3,IRON);
        // Wide stone gate under the wet stage, behind the flywheels.
        for(int x:new int[]{10,13}){
            for(int y=1;y<=5;y++)at(x,y,-4,y==1?TUFF_BRICKS:y==5?IRON:BRICKS);
        }
        at(11,5,-4,stair(BRICK_STAIRS,WEST,true));
    }

    private void pressGallery(){
        for(int x:new int[]{20,24})for(int z:new int[]{-4,0}){
            post(x,z,4,5);
            at(x,5,z+(z==0?-1:1),stair(DARK_OAK_STAIRS,z==0?SOUTH:NORTH,true));
        }
        for(int z=-4;z<=0;z++){
            for(int x=20;x<=24;x++)at(x,6,z,x==20||x==24?Z:z==-4||z==0?X:SPRUCE_PLANKS.defaultBlockState());
        }
        for(int x:new int[]{20,24})depth(x,5,-4,0,Z);
        for(int x=20;x<=24;x++){
            if(x!=21)at(x,5,-2,X);
            if(x!=22&&x!=23)at(x,7,0,GRILL);
            if(x!=23)at(x,7,-4,x%2==0?BAND:GRILL);
        }
        for(int z=-3;z<0;z++)at(24,7,z,GRILL);
        // Open working edge at x=20, next to the two rams. Railing stays on the outer stringer.
        for(int z=1;z<=6;z++){
            int y=7-z;
            at(24,y,z,IRON);
            at(24,y+1,z,z==1||z==6?BAND:GRILL);
            if(y>1)at(24,y-1,z,stair(DEEPSLATE_BRICK_STAIRS,SOUTH,true));
        }
        for(int z=1;z<=2;z++){
            at(21,7-z,z,IRON);at(21,8-z,z,GRILL);
        }
        // Stone cradle for the descending finished plates. No obstruction above the last segment.
        for(int z=-3;z<=3;z++){
            int level=z<=1?3:4-z;
            at(19,level,z,Z);
            if(z==-3||z==0)for(int y=1;y<level;y++)at(19,y,z,y==1?TUFF_BRICKS:BRICKS);
            if(level>1&&z>=1)at(19,level-1,z,stair(TUFF_BRICK_STAIRS,NORTH,true));
        }
    }

    private void finish(){
        stack();
        // Staggered roofs: a tall mill, central recessed lantern and the low rolling hall.
        // The eaves end behind the foreground incline and the exposed gear train.
        gable(-8,13,3);
        gable(14,11,3);
        monitor();
        along(3,12,12,-7,X);
        along(3,14,12,-1,X);
        for(int x:new int[]{3,14})depth(x,12,-7,2,Z);
        for(int x:new int[]{-8,3,14,25}){
            int y=x==25?10:12;
            at(x,y,3,WAXED_CHISELED_COPPER);
            at(x,y-1,3,stair(DARK_OAK_STAIRS,NORTH,true));
        }
        balustrades();
        fittings();
    }

    // The pitched roofs rise across X. Parallel roof lights serve the elevated conveyor.
    private void gable(int left,int eave,int lip){
        int right=left+11,tie=eave-1;
        for(int z:new int[]{-7,lip-1}){
            along(left,right,tie,z,X);
            for(int s:new int[]{-1,1}){
                int end=s<0?left:right;
                var inward=s<0?EAST:WEST;
                for(int n=1;n<=4;n++){
                    int x=end-n*s;
                    at(x,tie+n,z,stair(DARK_OAK_STAIRS,inward,false));
                    at(x,tie+n-1,z,X);
                }
                at(end-2*s,tie+1,z,Y);
                at(end-4*s,tie+1,z,Y);
                at(end-4*s,tie+2,z,stair(SPRUCE_STAIRS,inward.getOpposite(),true));
            }
            for(int x=left+5;x<=left+6;x++)for(int y=tie+1;y<=tie+5;y++)at(x,y,z,Y);
        }
        for(int x=left;x<=right;x++){
            int rise=Math.min(x-left,right-x);
            int y=eave+rise;
            Direction up=x<left+6?EAST:WEST;
            for(int z=-8;z<=lip;z++){
                boolean rim=z==lip||z==-8;
                boolean light=(z==-4||z==-3||z==0&&lip>0)&&rise>0&&rise<5;
                if(rise==5){
                    at(x,y,z,slab(rim?WAXED_EXPOSED_CUT_COPPER_SLAB:WAXED_OXIDIZED_CUT_COPPER_SLAB,false));
                    at(x,y-1,z,Z);
                }else if(light){
                    at(x,y,z,LIGHT_GRAY_STAINED_GLASS);
                    at(x,y-1,z,GLASS);
                }else{
                    Block tile=rim?DEEPSLATE_TILE_STAIRS:rise==0||z==-5?WAXED_OXIDIZED_CUT_COPPER_STAIRS:WAXED_WEATHERED_CUT_COPPER_STAIRS;
                    at(x,y,z,stair(tile,up,false));
                    if(rim||rise==0)at(x,y-1,z,Z);
                    else at(x,y-1,z,stair(DARK_OAK_STAIRS,up.getOpposite(),true));
                }
            }
        }
        // Copper hubs recessed into open timber roof trusses. Warm glass in the engine pediment.
        for(int x=left+5;x<=left+6;x++){
            for(int y=tie+1;y<=tie+3;y++)
                at(x,y,lip,y==tie+2?(left==3?LIGHT:WAXED_CHISELED_COPPER):BAND);
            at(x,tie,lip,slab(DEEPSLATE_TILE_SLAB,true));
        }
        for(int x:new int[]{left+4,left+7})at(x,tie+2,lip,GRILL);
        for(int x:new int[]{left+1,right-1})at(x,tie,lip,WAXED_EXPOSED_CHISELED_COPPER);
    }

    // A recessed roof lantern spans only the transfer gallery. The central court stays open.
    private void monitor(){
        for(int x=4;x<14;x++){
            boolean bay=x==4||x==7||x==10||x==13;
            for(int z=-8;z<=-1;z++){
                boolean rim=z==-1||z==-8;
                int y=rim?13:14;
                if(rim){
                    at(x,13,z,slab(DEEPSLATE_TILE_SLAB,true));
                    if(z==-1)at(x,12,z,x==7||x==10?BAND.defaultBlockState():X);
                }else if(z==-2||z==-7){
                    at(x,13,z,bay?Y.getBlock():LIGHT_GRAY_STAINED_GLASS);
                    at(x,y,z,stair(WAXED_OXIDIZED_CUT_COPPER_STAIRS,z==-2?NORTH:SOUTH,false));
                }else at(x,y,z,bay?WAXED_WEATHERED_CUT_COPPER:GLASS);
            }
            if(bay){
                at(x,11,-1,stair(DARK_OAK_STAIRS,x<9?WEST:EAST,true));
                at(x,10,-1,x==4||x==13?BAND:GRILL);
            }
        }
        // Each hanging journal meets its shaft at the rear of a main wheel.
        for(int x:new int[]{6,12}){
            for(int z=0;z<=4;z++)at(x,8,z,Z);
            at(x,7,3,BAND);at(x,7,4,IRON);
            at(x,8,4,WAXED_CHISELED_COPPER);
            at(x,9,1,stair(DARK_OAK_STAIRS,NORTH,false));
            for(int y=9;y<=11;y++)at(x,y,-1,Y);
            at(x,8,-1,Z);
            at(x,8,-2,Z);
        }
        at(-8,11,5,stair(DARK_OAK_STAIRS,NORTH,true));
        at(-8,11,3,stair(DARK_OAK_STAIRS,SOUTH,true));
        at(-7,12,6,WAXED_EXPOSED_CUT_COPPER);
    }

    private void stack(){
        // The service tower is entered from the ram platform. Its top opens above the glazing.
        for(int z=-6;z<=-5;z++)at(23,6,z,SPRUCE_PLANKS);
        for(int y=7;y<=17;y++)at(23,y,-6,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
        for(int y=1;y<=18;y++){
            boolean collar=y==1||y==4||y==10||y==16||y==18;
            for(int x=22;x<=24;x++)for(int z=-7;z<=-5;z++){
                int d=Math.abs(x-23)+Math.abs(z+6);
                if(d==0||x==23&&z==-5&&y>=7&&y<=9)continue;
                if(d==2&&!collar&&y>5)continue;
                if(y==18)at(x,y,z,slab(DEEPSLATE_TILE_SLAB,false));
                else if(collar)at(x,y,z,IRON);
                else if(y==17||y==3)at(x,y,z,POLISHED_TUFF);
                else at(x,y,z,BRICKS);
            }
        }
    }

    private void balustrades(){
        // A short dogleg around the west drive keeps the ladder connected to the bridge.
        depth(-7,8,-4,2,SPRUCE_PLANKS.defaultBlockState());
        for(int z=-4;z<=1;z++)at(-8,9,z,z==-4||z==1?BAND:GRILL);
        for(int x=-7;x<=10;x++){
            if(x==3||x==10)continue;
            at(x,8,-7,Z);
            at(x,9,-7,x%4==0?BAND:GRILL);
        }
        // West chute cradle and timber end stops to the mill platform.
        at(-7,8,4,IRON);
        for(int x:new int[]{-6,-4})at(x,8,5,stair(DARK_OAK_STAIRS,NORTH,true));
        at(-5,8,5,X);
        at(-5,9,5,GRILL);
        at(10,8,-7,GRILL);
        at(10,9,-7,BAND);
    }

    private void fittings(){
        // Lighting is set into load-bearing faces, not suspended from invisible blocks.
        for(int x:new int[]{-8,2,14,25}){
            int z=x==-8?7:3;
            at(x,4,z,stair(DEEPSLATE_BRICK_STAIRS,NORTH,true));
            at(x,5,z,LIGHT);
            at(x,6,z,slab(WAXED_WEATHERED_CUT_COPPER_SLAB,false));
        }
        for(int x:new int[]{-4,1,8,15}){
            at(x,4,-2,LIGHT);
            at(x,5,-2,slab(DARK_OAK_SLAB,false));
        }
        for(int x:new int[]{-3,8,19}){
            at(x,5,-7,LIGHT);at(x,6,-7,slab(BRICK_SLAB,false));
        }
        // The motor is high enough that its operator needs a raised footplate. Anyone can
        // step up from the street and reach the crystal socket without crossing the gears.
        for(int x=8;x<=10;x++){
            at(x,1,6,DEEPSLATE_BRICKS);
            at(x,1,7,stair(x==9?WAXED_EXPOSED_CUT_COPPER_STAIRS:TUFF_BRICK_STAIRS,NORTH,false));
        }
        at(9,2,6,WAXED_CHISELED_COPPER);
        for(int x:new int[]{17,21}){
            at(x,1,7,TUFF_BRICKS);
            at(x,2,7,LIGHT);
            at(x,3,7,slab(WAXED_WEATHERED_CUT_COPPER_SLAB,false));
        }
    }
}
