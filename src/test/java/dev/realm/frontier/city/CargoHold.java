package dev.realm.frontier.city;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;

/** Two independent 3 x 3 x 9 Create vaults with flush deck inlets and mirrored ship-side outlets. */
public final class CargoHold {
    private CargoHold() {}

    private static final int PORT_Z=-17;
    // Restrict the cutouts to the original hull's deck boards, sheer strake and edge trim.
    private static final Set<String> REPLACEABLE=Set.of(
        "minecraft:spruce_planks","minecraft:spruce_slab[type=top]","minecraft:stripped_spruce_log[axis=z]",
        "minecraft:dark_oak_slab","minecraft:gray_wool","minecraft:blue_wool","minecraft:white_wool",
        "minecraft:light_gray_wool","minecraft:polished_blackstone_slab","minecraft:polished_andesite_slab",
        "minecraft:sea_lantern");

    /** Install once, on the completed dry hull, before the machinery export. */
    public static void install(Map<BlockPos,String> plan,int halfLength){
        int beam=switch(halfLength){
            case 59 -> 12;
            case 100 -> 19;
            default -> throw new IllegalArgumentException("Unknown freighter half-length "+halfLength);
        };
        int deck=halfLength==59?7:15;
        var changes=new LinkedHashMap<BlockPos,String>();
        for(int s:new int[]{-1,1})side(changes,s,beam,deck);
        for(var p:changes.keySet()){
            String old=plan.get(p);
            if(old!=null&&!REPLACEABLE.contains(old))
                throw new IllegalStateException("Occupied cargo bay at "+p+" by "+old);
        }
        changes.forEach((p,b)->{
            if(b==null)plan.remove(p);
            else plan.put(p,b);
        });
    }

    private static void side(Map<BlockPos,String> out,int s,int beam,int deck){
        String outward=s<0?"west":"east";
        var gate=new BlockPos(s*beam,deck-1,PORT_Z);
        var connector=gate.offset(s,0,0);
        // The vault replaces a three-wide section of deck. Its outer bottom corner is over the gate.
        // The inner lane (|X| = beam - 3) stays open, even alongside the projecting cargo stacks.
        for(int dx=0;dx<3;dx++)for(int y=1;y<=3;y++)for(int z=0;z<9;z++)
            out.put(gate.offset(-s*dx,y,z),"create:item_vault[axis=z,large=true]");

        // A single chest feeds the aft end of this side's vault. Keep the lid and aisle clear.
        var intake=gate.offset(-s,1,9);
        out.put(intake,"minecraft:hopper[facing=north,enabled=true]");
        out.put(intake.above(),"minecraft:chest[facing=south,type=single,waterlogged=false]");
        out.put(intake.above(2),null);

        out.put(gate,"realmfrontier:cargo_gate[facing="+outward+"]");
        out.put(connector,"simulated:docking_connector[facing="+outward+",extended=false,powered=false]");
        // Each floor lever strongly powers its own backing cube, directly north of the target.
        // Red starts locked. Cyan starts retracted. No pressure plates or shared redstone dust.
        for(var p:new BlockPos[]{gate,connector}){
            boolean lock=p.equals(gate);
            var mount=p.offset(0,0,-1);
            out.put(mount,lock?"minecraft:red_concrete":"minecraft:cyan_concrete");
            out.put(mount.above(),"minecraft:lever[face=floor,facing=south,powered="+lock+"]");
            out.put(mount.above(2),null);
            out.put(mount.above(3),null);
            // Stand one block forward of the two recessed levers, clear of the docking face.
            var step=p.offset(0,1,-2);
            out.put(step,"minecraft:birch_planks");
            out.put(step.above(),null);
            out.put(step.above(2),null);
        }
        out.put(connector.offset(0,1,-3),"minecraft:cyan_wool");
        out.put(connector.offset(0,2,-3),"minecraft:polished_andesite_slab");
        for(int dy=1;dy<=3;dy++)out.put(connector.above(dy),null);
    }
}
