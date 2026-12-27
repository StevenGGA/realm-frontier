package dev.realm.frontier.city;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;

/**
 * Quayside goods shed. Origin = west-facing connector. All construction is on the land side.
 * The main apron is four blocks below the coupler. Keep the two recessed pickup bays dry.
 * Static block states only. No goods, block-entity links, fuel, moving parts or saved redstone pulses.
 */
public final class FreightTerminal {
    private FreightTerminal(){}
    private static final int[] SIDES={-1,1};
    private static final String TIMBER="stripped_dark_oak_log", FLOOR="spruce_planks",
        STONE="stone_bricks", TRIM="polished_andesite", BRICK="bricks",
        FRAME="stripped_spruce_log", GLASS="light_blue_stained_glass",
        TILE="deepslate_tiles", COPPER="waxed_oxidized_cut_copper";
    private final Map<BlockPos,String> cells=new LinkedHashMap<>();

    public static Map<BlockPos,String> plan(){
        var shed=new FreightTerminal();
        shed.receive();
        shed.apron();
        shed.hall();
        shed.roof();
        shed.outfit();
        var ordered=new LinkedHashMap<BlockPos,String>();
        shed.cells.entrySet().stream().sorted(Map.Entry.comparingByKey())
            .forEach(e->ordered.put(e.getKey(),e.getValue()));
        return ordered;
    }

    private void put(int x,int y,int z,String id){
        var p=new BlockPos(x,y,z);
        if(x<0||x>21||Math.abs(z)>9||y< -5||y>9||
            cells.putIfAbsent(p,id.contains(":")?id:"minecraft:"+id)!=null)
            throw new IllegalStateException("Invalid terminal part at "+p+" / "+id);
    }
    private void upright(int x,int low,int high,int z,String block){
        for(int y=low;y<=high;y++)put(x,y,z,block);
    }
    private void beam(int x,int y,int from,int to,String block){
        for(int z=from;z<=to;z++)put(x,y,z,block);
    }
    private static String inward(int side){return side<0?"south":"north";}
    private void lever(int x,int y,int z){
        put(x,y,z,"lever[face=floor,facing=west,powered=false]");
    }
    private void receive(){
        put(0,0,0,"simulated:docking_connector[facing=west,extended=false,powered=false]");
        lever(0,1,0); // Holding power extends the coupler. Removing it releases the pair.
        // A downward Create chute takes from the capability above, retaining the remainder if full.
        put(0,-1,0,"create:chute[facing=down,shape=window,waterlogged=false]");
        for(int x=0;x<=8;x++)for(int y=-4;y<=-2;y++)
            beam(x,y,-1,1,"create:item_vault[axis=x,large=true]");

        // In compare mode the south lamp sees any nonzero proximity reading. The north lamp
        // requires exactly 15 (peer detected, not proof the physical lock has finished).
        put(1,-1,-1,TRIM);
        put(1,0,-1,"redstone_block");
        for(int s:SIDES){
            put(0,-1,s,TRIM);
            put(0,0,s,"comparator[facing="+inward(s)+",mode=compare,powered=false]");
            upright(0,-3,-2,2*s,STONE);
            put(0,-1,2*s,s<0?"cyan_terracotta":"yellow_terracotta");
            put(0,0,2*s,"redstone_lamp[lit=false]");
            put(0,1,2*s,s<0?"cyan_stained_glass":"yellow_stained_glass");

            // The floor lever strongly powers only the block next to its own hopper.
            // Off = collect into the barrel. On = hold the goods in the vault.
            put(8,-5,s,"hopper[facing=east,enabled=true]");
            put(9,-5,s,"barrel[facing=up,open=false]");
            put(8,-5,2*s,TRIM);
            lever(8,-4,2*s);
        }
    }
    private void apron(){
        for(int x=0;x<=21;x++)for(int z=-9;z<=9;z++){
            int w=Math.abs(z);
            if(x<=8&&w<=1||x==9&&w==1||x==8&&w==2)continue; // vault and pickup wells
            boolean rim=x==0||x==21||w==9;
            boolean hazard=(x==7||x==9||x==10)&&w==2||(x==8||x==9)&&w==3;
            put(x,-4,z,rim?TRIM:hazard?((x+w)%2==0?"yellow_terracotta":"blackstone"):
                w==7||x==5||x==19?STONE:w==4?"stripped_oak_log[axis=x]":FLOOR);
        }
        for(int s:SIDES){
            // A step up from either aisle reaches the deck of the vault, then the top lever.
            for(int x=2;x<=3;x++){
                String stairs="spruce_stairs[facing="+inward(s)+"]";
                put(x,-3,3*s,stairs);
                put(x,-3,2*s,FLOOR);
                put(x,-2,2*s,stairs);
            }
            put(1,-3,4*s,TRIM);
            upright(1,-2,1,4*s,TIMBER);
            for(int z:new int[]{5,8}){
                put(0,-3,s*z,"polished_basalt[axis=y]");
                put(0,-2,s*z,"dark_oak_slab[type=bottom]");
            }
            put(3,-3,s*7,STONE);
            upright(3,-2,0,s*7,TIMBER);
            put(3,1,s*7,"lantern");
        }
        // Striped loading canopy does not project into the vessel's approach envelope.
        beam(1,2,-4,4,TIMBER+"[axis=z]");
        for(int x=1;x<=4;x++)for(int z=-5;z<=5;z++)
            put(x,3,z,Math.abs(z)%3==1?"white_terracotta":COPPER);
        for(int s:SIDES)put(3,2,3*s,"lantern[hanging=true]");
    }
    private void hall(){
        for(int s:SIDES)for(int x=5;x<=19;x++){
            boolean pier=x==5||x==10||x==14||x==19;
            put(x,-3,7*s,pier?TRIM:STONE);
            for(int y=-2;y<=3;y++){
                boolean pane=y>=-1&&y<=1&&x!=8&&x!=16;
                put(x,y,7*s,y==3?TIMBER+"[axis=x]":pier?TIMBER:pane?GLASS:BRICK);
            }
        }
        for(int x:new int[]{5,19}){
            int opening=x==5?4:2;
            for(int z=-6;z<=6;z++){
                int w=Math.abs(z);
                for(int y=-3;y<=3;y++){
                    if(w<=opening&&y<2)continue;
                    boolean window=w>=4&&w<=5&&y>=-1&&y<=1;
                    put(x,y,z,y==3?TIMBER+"[axis=z]":y==2&&w<=opening?FRAME+"[axis=z]":
                        y==-3?STONE:w==opening+1?TIMBER:window?GLASS:BRICK);
                }
                for(int y=4;y<=7;y++){
                    if(w>Math.max(1,6-2*(y-4)))continue;
                    boolean stripe=w==0||y==5&&w<=2;
                    put(x,y,z,stripe?COPPER:w==1&&y>=4&&y<=6?GLASS:BRICK);
                }
            }
        }
        // Repeated exposed trusses with clear lanes under both light rows.
        for(int x:new int[]{6,10,14,18}){
            beam(x,3,-6,6,FRAME+"[axis=z]");
            upright(x,4,7,0,TIMBER);
            for(int s:SIDES){
                put(x,2,3*s,"lantern[hanging=true]");
                put(x,2,6*s,"dark_oak_stairs[facing="+inward(-s)+",half=top]");
            }
        }
    }
    private void roof(){
        for(int x=4;x<=20;x++){
            boolean band=x==4||x==20;
            for(int s:SIDES){
                for(int level=0;level<3;level++){
                    put(x,4+level,(8-2*level)*s,"deepslate_tile_stairs[facing="+inward(s)+"]");
                    put(x,4+level,(7-2*level)*s,band?COPPER:TILE);
                }
                if(x!=5&&x!=19)put(x,6,2*s,FRAME+"[axis=x]");
                put(x,7,2*s,band||x%4==2?TIMBER:GLASS);
                put(x,8,2*s,"deepslate_tile_stairs[facing="+inward(s)+"]");
                put(x,8,s,band?COPPER:TILE);
            }
            put(x,8,0,COPPER);
            put(x,9,0,"deepslate_tile_slab[type=bottom]");
        }
    }
    private void outfit(){
        // Stowage racks and a counting desk. The only inventories dedicated to pickup are at x=9.
        for(int x:new int[]{12,15,18}){
            upright(x,-3,0,-6,FRAME);
            upright(x,-3,0,-5,FRAME);
        }
        for(int x:new int[]{13,14,16,17}){
            for(int z=-6;z<=-5;z++){
                put(x,-3,z,x%2==1?"oak_planks":"stripped_oak_log[axis=z]");
                put(x,-2,z,TIMBER+"[axis=x]");
                if(x!=14)put(x,-1,z,"stripped_oak_log[axis=x]");
                put(x,0,z,FLOOR);
            }
        }
        for(int x=13;x<=17;x++)put(x,-3,4,x==14?"cartography_table":x==16?"crafting_table":FLOOR);
        put(13,-2,4,"lantern");
        put(17,-2,4,"flower_pot");
        for(int s:SIDES){
            put(20,-3,3*s,TRIM);
            upright(20,-2,0,3*s,TIMBER);
            put(20,1,3*s,"lantern");
            put(20,2,3*s,FRAME+"[axis=x]");
        }
        for(int z=-3;z<=3;z++)put(20,3,z,Math.abs(z)%2==0?COPPER:"white_terracotta");
    }
}

