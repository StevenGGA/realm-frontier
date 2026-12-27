package dev.realm.frontier.city;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;

/** Two independent, northbound air-propeller drives. Blueprint data only, no added force. */
public final class FreighterDrive {
    private FreighterDrive() {}

    public static void install(Map<BlockPos,String> plan,int halfLength,int offsetX,int shaftY) {
        if (halfLength < 8 || offsetX < 3 || shaftY < 1) throw new IllegalArgumentException("Invalid engine bay");
        var parts=new LinkedHashMap<BlockPos,String>();
        for(int x:new int[]{-offsetX,offsetX}) {
            var hub=new BlockPos(x,shaftY,halfLength);
            // Two walkways, machinery bed and a clear 3 x 3 propeller plane aft of the last shaft.
            for(int z=-8;z<=-1;z++)for(int dx=-2;dx<=2;dx++){
                String deck=Math.abs(dx)==2?"minecraft:spruce_planks":"minecraft:polished_andesite";
                parts.put(hub.offset(dx,-1,z),deck);
            }
            parts.put(hub.north(8),"simulated:red_portable_engine[facing=south,lit=false]");
            for(int i=7;i>=1;i--) {
                parts.put(hub.north(i),i==4
                    ?"simulated:directional_gearshift[facing=west,axis_along_first=false,left_powered=false,right_powered=false]"
                    :"create:shaft[axis=z]");
            }
            parts.put(hub,"aeronautics:wooden_propeller[facing=south,reversed=false]");
            // A floor lever and a south-output repeater can each strongly power the same solid block.
            // Leave one free input cell north of each repeater at (x +/- 1, shaftY, halfLength - 6).
            for(int dx:new int[]{-1,1}){
                var port=hub.offset(dx,0,-4);
                parts.put(port,dx<0?"minecraft:lime_concrete":"minecraft:red_concrete");
                parts.put(port.north(),"minecraft:repeater[facing=north,delay=1,locked=false,powered=false]");
                parts.put(port.above(),"minecraft:lever[face=floor,facing=north,powered=false]");
            }
        }
        for(var b:parts.keySet())if(plan.containsKey(b))throw new IllegalArgumentException("Drive overlaps hull at "+b);
        plan.putAll(parts);
    }
}
