package dev.realm.frontier.fleet;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Original dry-build plans. All face north; the one vacant machinery socket is filled at export. */
public final class Hulls {
    public record Design(String id,String title,String role,Map<BlockPos,BlockState> blocks,
                         BlockPos helm,BlockPos assembler,BlockPos fuelLeft,BlockPos fuelRight) {}

    private static final int[] SIDES={-1,1};
    private final Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
    private final String id,title,role;
    private final BlockPos helm,assembler,left,right;
    private final int beam,length;

    private Hulls(String id,String title,String role,int beam,int length,
                  int helmY,int helmZ,int socketY,int fuelX,int fuelY,int fuelZ){
        this.id=id;this.title=title;this.role=role;this.beam=beam;this.length=length;
        helm=new BlockPos(0,helmY,helmZ);
        assembler=new BlockPos(0,socketY,0);
        left=new BlockPos(-fuelX,fuelY,fuelZ);right=new BlockPos(fuelX,fuelY,fuelZ);
    }

    private static final class Catalogue { static final List<Design> PLANS=create(); }
    public static List<Design> all(){return Catalogue.PLANS;}
    private static List<Design> create(){
        Hulls packet=new Hulls("lu_ying","芦影号","水乡客货船",9,21,1,-5,1,2,1,7);
        Hulls tug=new Hulls("chi_yan","赤砚号","丘陵工程船",13,33,5,-7,2,3,2,11);
        Hulls liner=new Hulls("chao_sheng","潮生号","海湾远航旗舰",21,61,9,-10,5,4,2,20);
        packet.packet();tug.tug();liner.liner();
        return List.of(packet.finish(),tug.finish(),liner.finish());
    }

    private void set(int x,int y,int z,BlockState state){
        BlockPos b=new BlockPos(x,y,z);
        if(Math.abs(x)>beam/2||Math.abs(z)>length/2||y<0||state.isAir()
                ||blocks.putIfAbsent(b,state)!=null)
            throw new IllegalStateException(id+" invalid or overlapping block "+b+" "+state);
    }
    private void put(int x,int y,int z,Block b){set(x,y,z,b.defaultBlockState());}
    private void post(int x,int lo,int hi,int z,Block b){
        for(int y=lo;y<=hi;y++)put(x,y,z,b);
    }
    private void face(int x,int y,int z,Block b,Direction d){
        set(x,y,z,b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,d));
    }
    private void bin(int x,int y,int z){
        set(x,y,z,BARREL.defaultBlockState().setValue(BlockStateProperties.FACING,UP));
    }
    private void cross(int x,int y,int z,Block b){
        set(x,y,z,b.defaultBlockState().setValue(BlockStateProperties.AXIS,Direction.Axis.X));
    }
    private void spine(int x,int y,int z,Block b){
        set(x,y,z,b.defaultBlockState().setValue(BlockStateProperties.AXIS,Direction.Axis.Z));
    }
    private void top(int x,int y,int z,Block b){
        set(x,y,z,b.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
    }
    private void beacon(int x,int y,int z,Block stem){
        put(x,y,z,stem);put(x,y+1,z,LANTERN);
    }
    private void band(int x,int y,int z,Block color){
        // Horizontal striped coaming; the bow light and fuel boxes use the same colour key.
        put(x,y,z,color);put(x,y+1,z,WHITE_WOOL);
    }
    private void wayfinder(int y,int z){
        face(0,y,z,LECTERN,SOUTH);
        put(2,y,z,CARTOGRAPHY_TABLE);
        put(-2,y,z,CRAFTING_TABLE);
    }

    /** Low two-bay canal ferry with two boarding cuts and a split awning. */
    private void packet(){
        int[] widths={0,1,2,3,3,4,4,4,4,4,4,4,4,4,4,4,4,4,3,3,2};
        for(int z=-10;z<=10;z++){
            int w=widths[z+10];
            for(int x=-w;x<=w;x++){
                int d=Math.abs(x);
                if(d==w)spine(x,0,z,STRIPPED_SPRUCE_LOG);
                else put(x,0,z,d<=1||z==0||z==-1?BIRCH_PLANKS:LIGHT_GRAY_WOOL);
            }
            if(w>0&&z!=-1&&z!=0)for(int s:SIDES){
                if(z==-8||z==8)beacon(s*w,1,z,STRIPPED_ACACIA_LOG);
                else if(z==-5||z==6)put(s*w,1,z,WHITE_WOOL);
                else put(s*w,1,z,WARPED_SLAB);
            }
        }
        post(0,1,2,-10,STRIPPED_ACACIA_LOG);
        put(0,3,-10,WARPED_SLAB);
        face(0,1,-9,BIRCH_STAIRS,NORTH);
        wayfinder(1,-5);
        for(int s:SIDES){
            bin(2*s,1,-3);bin(2*s,1,-2);
            // Raised ribs under two shallow, striped roofs. Passengers can board either side.
            for(int z:new int[]{-6,-4,1,5})post(2*s,1,3,z,STRIPPED_ACACIA_LOG);
            for(int z=2;z<=4;z++)face(2*s,1,z,BIRCH_STAIRS,s<0?WEST:EAST);
            put(2*s,1,6,RED_WOOL);
            bin(2*s,1,7);
            face(s,1,9,WARPED_STAIRS,SOUTH);
        }
        for(int z=-7;z<=6;z++){
            if(z>-4&&z<1)continue;
            boolean end=z==-7||z==-4||z==1||z==6;
            for(int x=-2;x<=2;x++){
                int d=Math.abs(x);
                if(d==2)face(x,4,z,WARPED_STAIRS,x<0?EAST:WEST);
                else put(x,4,z,d==0||end?WHITE_WOOL:RED_WOOL);
            }
            if(end)for(int s:SIDES)put(2*s,5,z,WARPED_SLAB);
        }
        put(0,1,10,STRIPPED_ACACIA_LOG);
        put(0,2,10,LANTERN);
    }

    /** Twin cranes, a raised signal cabin, maintenance bays and two banded exhaust stacks. */
    private void tug(){
        int[] widths={0,1,2,3,4,4,5,5,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,6,5,5,4,3};
        for(int z=-16;z<=16;z++){
            int w=widths[z+16];
            for(int x=-w;x<=w;x++){
                int d=Math.abs(x);
                put(x,0,z,d==w?BLACK_WOOL:LIGHT_GRAY_WOOL);
                if(d==w)spine(x,1,z,STRIPPED_DARK_OAK_LOG);
                else if(z==0||z==1||d==1)put(x,1,z,BIRCH_PLANKS);
                else if(d==0||d==4||Math.abs(z)%5==0)put(x,1,z,SPRUCE_PLANKS);
                else put(x,1,z,GRAY_WOOL);
            }
            if(w>0&&z!=0&&z!=1)for(int s:SIDES){
                if(z==-13||z==13)beacon(s*w,2,z,STRIPPED_ACACIA_LOG);
                else if(z==-8||z==7||z==11)put(s*w,2,z,YELLOW_WOOL);
                else put(s*w,2,z,DARK_OAK_SLAB);
            }
        }
        post(0,2,3,-16,STRIPPED_ACACIA_LOG);
        put(0,4,-16,DARK_OAK_SLAB);
        for(int s:SIDES){
            for(int z=-12;z<=-11;z++)bin(2*s,2,z);
            for(int z:new int[]{-9,-5})post(s*3,2,3,z,STRIPPED_ACACIA_LOG);
            for(int i=0;i<3;i++){
                post(2*s,2,1+i,-1-i,SPRUCE_PLANKS);
                face(2*s,2+i,-1-i,SPRUCE_STAIRS,NORTH);
            }
            // Tool shop below the raised wheelhouse; keep its centre aisle open.
            face(2*s,2,-8,FURNACE,SOUTH);
            put(2*s,2,-6,s<0?SMITHING_TABLE:CRAFTING_TABLE);
            bin(2*s,2,-7);
            for(int z:new int[]{-8,-5})post(s*3,5,7,z,STRIPPED_ACACIA_LOG);
            for(int z=-7;z<=-6;z++)put(3*s,5,z,YELLOW_WOOL);
            beacon(4*s,5,-9,DARK_OAK_PLANKS);
            // Outboard counterweights and chain hoists leave a free central cargo lane.
            post(5*s,2,8,4,STRIPPED_DARK_OAK_LOG);
            band(5*s,9,4,YELLOW_WOOL);
            for(int z=2;z<=8;z++)if(z!=4)spine(5*s,8,z,STRIPPED_ACACIA_LOG);
            for(int z=3;z<=5;z++)if(z!=4)put(5*s,7,z,YELLOW_WOOL);
            put(5*s,7,2,BLACK_WOOL);
            post(5*s,5,7,8,CHAIN);put(5*s,4,8,YELLOW_WOOL);
            for(int z:new int[]{3,4,6,7})bin(2*s,2,z);
            for(int z=3;z<=7;z++)if(z!=5)put(3*s,2,z,z%2==0?YELLOW_WOOL:BLACK_WOOL);
            // Stacks are cold. The paired yellow stripes mark the fuel barrels below them.
            post(4*s,2,3,10,STRIPPED_ACACIA_LOG);
            post(4*s,4,9,10,BLACK_WOOL);
            put(4*s,10,10,YELLOW_WOOL);
            put(4*s,11,10,BLACK_WOOL);
            put(4*s,12,10,DARK_OAK_SLAB);
            put(3*s,2,10,YELLOW_WOOL);bin(3*s,2,11);
            face(3*s,2,12,SMOKER,s<0?EAST:WEST);
            for(int z=13;z<=15;z++)spine(2*s,2,z,STRIPPED_DARK_OAK_LOG);
            face(2*s,2,16,ACACIA_STAIRS,NORTH);
        }
        for(int z=-9;z<=-4;z++)for(int x=-4;x<=4;x++){
            if(Math.abs(x)==4&&z==-4)continue;
            put(x,4,z,Math.abs(x)==4?YELLOW_WOOL:SPRUCE_PLANKS);
        }
        wayfinder(5,-7);
        for(int x=-2;x<=2;x++)put(x,5,-8,x==0?YELLOW_WOOL:DARK_OAK_SLAB);
        for(int z=-9;z<=-4;z++)for(int x=-3;x<=3;x++){
            if(Math.abs(x)==3||z==-9)put(x,8,z,DARK_OAK_SLAB);
            else put(x,8,z,x==0?BLACK_WOOL:YELLOW_WOOL);
        }
        beacon(0,9,-5,STRIPPED_ACACIA_LOG);
    }

    private int width(int z){
        if(z< -11)return new int[]{0,1,2,2,3,4,4,5,5,6,6,7,7,8,8,9,9,9,9}[z+30];
        if(z>20)return new int[]{9,9,9,8,8,7,7,6,5,4}[z-21];
        return 10;
    }

    /** The waist is broad and the two light bottom layers continue under the working hold. */
    private void liner(){
        for(int z=-30;z<=30;z++){
            int w=width(z);
            for(int x=-w;x<=w;x++){
                int d=Math.abs(x);
                put(x,0,z,d==w?BLUE_WOOL:LIGHT_GRAY_WOOL);
                put(x,1,z,d==w?CYAN_WOOL:d==0||d==5?SPRUCE_PLANKS:LIGHT_GRAY_WOOL);
                if(d==w||z==30){
                    put(x,2,z,BLUE_WOOL);
                    if(d==w&&z%5==0)put(x,3,z,STRIPPED_DARK_OAK_LOG);
                    else put(x,3,z,(z==30?d:z)%3==0?LIGHT_BLUE_STAINED_GLASS:WHITE_WOOL);
                }
                if(d==2&&z>=6&&z<=9)continue; // companionways to the hold
                if(d==w)spine(x,4,z,STRIPPED_SPRUCE_LOG);
                else if(d==0||d==7||z==0||z==-1||z==1||z==23)put(x,4,z,BIRCH_PLANKS);
                else if(d==3&&z<0||d<=6&&z>=12&&z<=21)put(x,4,z,SPRUCE_PLANKS);
                else top(x,4,z,SPRUCE_SLAB);
            }
            if(w>0&&Math.abs(z)>1)for(int side:SIDES){
                if(z==-24||z==-14||z==12||z==24)beacon(side*w,5,z,STRIPPED_WARPED_STEM);
                else if(Math.abs(z)%5==0)put(side*w,5,z,BLUE_WOOL);
                else put(side*w,5,z,WARPED_SLAB);
            }
        }
        // Raised prow and a pair of fairleads west and east of the foredeck.
        post(0,5,7,-30,STRIPPED_WARPED_STEM);
        put(0,8,-30,LANTERN);
        face(0,5,-29,SPRUCE_STAIRS,NORTH);
        put(0,5,30,BLUE_WOOL);
        for(int side:SIDES){
            for(int z=-25;z<=-23;z++)spine(2*side,5,z,STRIPPED_SPRUCE_LOG);
            for(int z:new int[]{-21,-20,-18,-17})bin(side*4,5,z);
            for(int z:new int[]{-21,-17})beacon(side*5,5,z,WHITE_WOOL);
            for(int z=26;z<=28;z++)spine(3*side,5,z,STRIPPED_WARPED_STEM);
            face(3*side,5,29,WARPED_STAIRS,NORTH);
            for(int z:new int[]{-1,1})put(8*side,5,z,BLUE_WOOL);
            for(int z:new int[]{4,5,8,9})bin(6*side,5,z);
        }
        hold();
        bridge();
        gallery();
    }

    private void hold(){
        for(int s:SIDES){
            for(int i=0;i<3;i++){
                post(2*s,2,1+i,8-i,SPRUCE_PLANKS);
                face(2*s,2+i,8-i,SPRUCE_STAIRS,NORTH);
            }
            for(int z=6;z<=9;z++)put(3*s,5,z,z==6||z==9?WHITE_WOOL:WARPED_SLAB);
            // Workshops and stores are paired to keep the main walk clear below the bridge.
            for(int z=-14;z<=-4;z+=5){
                bin(3*s,2,z);bin(3*s,2,z+1);
                face(4*s,2,z,FURNACE,s<0?EAST:WEST);
                put(4*s,2,z+1,CRAFTING_TABLE);
            }
            for(int z=-19;z<=21;z+=5){
                post(6*s,2,3,z,STRIPPED_SPRUCE_LOG);
                put(5*s,2,z,LANTERN);
            }
            for(int z:new int[]{-2,0,2,4,11,12,13,14}){
                bin(7*s,2,z);
                if(z>10)bin(4*s,2,z);
            }
            for(int z:new int[]{16,17})face(4*s,2,z,SMOKER,s<0?EAST:WEST);
            put(4*s,2,18,s<0?SMITHING_TABLE:CRAFTING_TABLE);
            put(4*s,2,19,BLUE_WOOL);
            bin(4*s,2,20);
            put(4*s,2,21,WHITE_WOOL);
            for(int z=22;z<=26;z++)spine(3*s,2,z,STRIPPED_WARPED_STEM);
            put(3*s,2,27,LANTERN);
            for(int z:new int[]{-20,-16,-10,-5,0,5,10,15,20})put(s,2,z,LANTERN);
        }
    }

    private void bridge(){
        for(int s:SIDES){
            for(int step=0;step<4;step++){
                post(3*s,5,4+step,-3-step,SPRUCE_PLANKS);
                face(3*s,5+step,-3-step,SPRUCE_STAIRS,NORTH);
            }
            for(int z:new int[]{-13,-10,-7}){
                post(s*5,5,7,z,STRIPPED_WARPED_STEM);
                post(s*4,9,11,z,STRIPPED_SPRUCE_LOG);
            }
            for(int z=-12;z<=-8;z++)if(z!=-10){
                put(5*s,5,z,WHITE_WOOL);
                put(5*s,6,z,LIGHT_BLUE_STAINED_GLASS);
                put(5*s,7,z,BLUE_WOOL);
                put(4*s,9,z,WHITE_WOOL);
            }
            for(int z:new int[]{-11,-9}){
                put(3*s,5,z,BOOKSHELF);put(3*s,6,z,BOOKSHELF);
                put(3*s,9,z,WARPED_SLAB);
            }
            put(3*s,5,-10,CARTOGRAPHY_TABLE);
            beacon(6*s,9,-13,BLUE_WOOL);
            for(int z=-12;z<=-7;z++)put(6*s,9,z,WARPED_SLAB);
        }
        for(int z=-13;z<=-7;z++)for(int x=-6;x<=6;x++){
            put(x,8,z,Math.abs(x)==6?WHITE_WOOL:SPRUCE_PLANKS);
            if(Math.abs(x)<=5){
                int d=Math.abs(x);
                if(d==5)face(x,12,z,WARPED_STAIRS,x<0?EAST:WEST);
                else put(x,12,z,d==0||d==4?BLUE_WOOL:WHITE_WOOL);
            }
        }
        for(int x=-4;x<=4;x++){
            if(Math.abs(x)<=3)put(x,9,-13,x%2==0?BLUE_WOOL:WARPED_SLAB);
            if(Math.abs(x)>=2)put(x,5,-13,WHITE_WOOL);
        }
        wayfinder(9,-10);
        spar(12,-8,8,6);
    }

    /** Three open colonnades hold a stepped stern promenade over the library and mess. */
    private void gallery(){
        for(int side:SIDES){
            for(int z:new int[]{12,16,20}){
                post(5*side,5,7,z,STRIPPED_SPRUCE_LOG);
                post(4*side,9,11,z,STRIPPED_WARPED_STEM);
            }
            for(int z=13;z<=19;z++)if(z!=16){
                put(5*side,5,z,WHITE_WOOL);
                put(5*side,6,z,LIGHT_BLUE_STAINED_GLASS);
                put(5*side,7,z,BLUE_WOOL);
                put(4*side,9,z,WARPED_SLAB);
            }
            for(int z=13;z<=15;z++)post(4*side,5,6,z,BOOKSHELF);
            face(4*side,5,17,LOOM,side<0?EAST:WEST);
            put(4*side,5,18,side<0?CRAFTING_TABLE:CARTOGRAPHY_TABLE);
            face(4*side,5,19,SMOKER,side<0?EAST:WEST);
            for(int z=14;z<=18;z++)face(2*side,9,z,BIRCH_STAIRS,side<0?WEST:EAST);
            for(int i=0;i<4;i++){
                post(side*3,5,4+i,24-i,SPRUCE_PLANKS);
                face(side*3,5+i,24-i,SPRUCE_STAIRS,NORTH);
            }
            for(int z:new int[]{12,20})beacon(6*side,9,z,BLUE_WOOL);
        }
        for(int z=12;z<=20;z++)for(int x=-6;x<=6;x++){
            int span=Math.abs(x);
            if(span==6&&z!=12&&z!=20)put(x,8,z,WARPED_SLAB);
            else put(x,8,z,span==6?WHITE_WOOL:BIRCH_PLANKS);
            if(span<=4)put(x,12,z,z%2==0?WHITE_WOOL:BLUE_WOOL);
        }
        for(int z:new int[]{12,20}){
            for(int x=-4;x<=4;x++)cross(x,7,z,STRIPPED_SPRUCE_LOG);
            for(int x=-3;x<=3;x++)put(x,11,z,x%2==0?BLUE_WOOL:WHITE_WOOL);
        }
        for(int z:new int[]{14,18})put(0,5,z,LANTERN);
        put(0,5,16,CRAFTING_TABLE);
        spar(12,16,6,4);
    }

    private void spar(int base,int z,int height,int wing){
        int topY=base+height;
        post(0,base+1,topY,z,STRIPPED_SPRUCE_LOG);
        for(int side:SIDES){
            for(int i=1;i<=wing;i++)cross(i*side,topY-3,z,STRIPPED_WARPED_STEM);
            put(wing*side,topY-2,z,LANTERN);
            for(int i=2;i<wing;i++){
                put(i*side,topY-4,z,i%2==0?WHITE_WOOL:CYAN_WOOL);
                if(i==2)put(i*side,topY-5,z,BLUE_WOOL);
            }
        }
        for(int i=1;i<=5;i++){
            put(0,topY,z+i,i<=2?WHITE_WOOL:BLUE_WOOL);
            if(i<=3)put(0,topY-1,z+i,i<=2?WHITE_WOOL:BLUE_WOOL);
        }
    }

    private Design finish(){
        validate();
        Map<BlockPos,BlockState> sorted=new LinkedHashMap<>();
        blocks.keySet().stream().sorted(Comparator.<BlockPos>comparingInt(BlockPos::getY)
            .thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getX))
            .forEach(b->sorted.put(b,blocks.get(b)));
        return new Design(id,title,role,Collections.unmodifiableMap(sorted),helm,assembler,left,right);
    }

    /** Check a dry structure only. Physics, cargo and navigation still need an in-game pass. */
    private void validate(){
        if(blocks.size()>=5000||!blocks.get(helm).is(LECTERN)||!blocks.get(helm.east(2)).is(CARTOGRAPHY_TABLE)
            ||blocks.containsKey(assembler)||blocks.containsKey(assembler.above())||!blocks.get(assembler.below()).is(BIRCH_PLANKS))
            throw new IllegalStateException(id+" machinery layout");
        for(var pos:List.of(left,right)){
            var state=blocks.get(pos);
            if(!state.is(BARREL)||state.getValue(BlockStateProperties.FACING)!=UP||blocks.containsKey(pos.above()))
                throw new IllegalStateException(id+" fuel bin at "+pos);
        }
        Set<BlockPos> missing=new HashSet<>(blocks.keySet());
        ArrayDeque<BlockPos> queue=new ArrayDeque<>();
        queue.add(helm);missing.remove(helm);
        while(!queue.isEmpty()){
            BlockPos here=queue.removeFirst();
            for(Direction d:Direction.values()){
                BlockPos next=here.relative(d);
                if(missing.remove(next))queue.add(next);
            }
        }
        if(!missing.isEmpty())throw new IllegalStateException(id+" detached block "+missing.iterator().next());
    }
}
