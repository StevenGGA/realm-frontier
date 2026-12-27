package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.core.BlockPos;

/**
 * Physical engine rooms for the two freighter drawings. No force callback, fuel grants or saved motion.
 * Local u points outboard on either side. v is relative to the main shaft, z is measured from the stern.
 */
public final class SteamPlant {
    private SteamPlant(){}
    public record Control(BlockPos pos,int side,String drive,String action,boolean inverted){}
    public record Glue(BlockPos min,BlockPos max){}
    public record Layout(List<BlockPos> heaters,List<Control> controls,List<Glue> glue,
                         Map<BlockPos,Map<String,Integer>> nbt,List<BlockPos> motors,List<BlockPos> pumps){}

    /** Adds both plants atomically. The ship glue must end at the two stern and two beam bearings. */
    public static Layout install(Map<BlockPos,String> plan,int halfLength,int offsetX,int shaftY){
        if(halfLength<27||shaftY<4||offsetX!=6&&offsetX!=10)throw new IllegalArgumentException("Unknown steam bay");
        var b=new Builder(halfLength,offsetX,shaftY);
        for(int side:new int[]{-1,1}){
            b.side=side;
            b.boiler();
            b.feed();
            b.drive();
            b.propellers();
        }
        for(BlockPos pos:b.parts.keySet())if(plan.containsKey(pos))
            throw new IllegalArgumentException("Engine room overlap at "+pos+" / "+plan.get(pos)+" / "+b.parts.get(pos));
        plan.putAll(b.parts);
        return new Layout(List.copyOf(b.heaters),List.copyOf(b.controls),List.copyOf(b.glue),
            Collections.unmodifiableMap(b.nbt),List.copyOf(b.motors),List.copyOf(b.pumps));
    }

    private static final class Builder {
        final int h,c,y,rim;
        int side;
        final Map<BlockPos,String> parts=new LinkedHashMap<>();
        final Map<BlockPos,Map<String,Integer>> nbt=new LinkedHashMap<>();
        final List<Control> controls=new ArrayList<>();
        final List<BlockPos> heaters=new ArrayList<>(), motors=new ArrayList<>(), pumps=new ArrayList<>();
        final List<Glue> glue=new ArrayList<>();
        Builder(int h,int c,int y){this.h=h;this.c=c;this.y=y;rim=(c==6?12:19)-c;}
        BlockPos at(int u,int v,int z){return new BlockPos(side*(c+u),y+v,h+z);}
        String face(int delta){return side*delta>0?"east":"west";}
        BlockPos put(int u,int v,int z,String name){
            var pos=at(u,v,z);
            if(parts.putIfAbsent(pos,name)!=null)throw new IllegalStateException("Duplicate machinery at "+pos);
            return pos;
        }
        void data(BlockPos p,String key,int value){nbt.put(p,Map.of(key,value));}
        void shaft(int u,int v,int z,String axis){put(u,v,z,"create:shaft[axis="+axis+"]");}
        void regulator(int u,int v,int z,String axis,int speed){
            put(u,v+1,z,"create:large_cogwheel[axis="+(axis.equals("x")?"z":"x")+"]");
            data(put(u,v,z,"create:rotation_speed_controller[axis="+axis+"]"),"ScrollValue",speed);
        }
        void boiler(){
            // 36 tanks -> 9 levels by volume. Four double-heat pads and eight engines require level 8.
            for(int z=-21;z<=-19;z++)for(int u=-3;u<=-1;u++){
                put(u,-3,z,"minecraft:polished_andesite");
                if(z!=-20&&u!=-2)put(u,-2,z,"realmfrontier:arcane_heater[lit=false]");
                for(int v=-1;v<=2;v++)
                    put(u,v,z,"create:fluid_tank[shape=plain,bottom="+(v==-1)+",top="+(v==2)+"]");
            }
            heaters.add(at(-3,-2,-21)); // one reachable point per linked heating group
            for(int v=0;v<=2;v++)for(int z=-21;z<=-19;z++){
                if(v==2&&z==-19){shaft(2,v,z,"z");continue;}
                // Wall-mounted engines grip a perpendicular shaft two blocks from their face.
                data(put(0,v,z,"create:steam_engine[face=wall,facing="+face(1)+",waterlogged=false]"),
                    "ScrollValue",side>0?1:0);
                put(2,v,z,"create:powered_shaft[axis=z]");
            }
            // Couple only the lower two rows, preserving the separate two-cylinder steering shaft.
            put(2,0,-18,"create:encased_chain_drive[axis=z,axis_along_first=false,part=start]");
            put(2,1,-18,"create:encased_chain_drive[axis=z,axis_along_first=false,part=end]");
            for(int z=-18;z<=-16;z++)shaft(2,2,z,"z");
        }
        void feed(){
            // The open top is also the inspection/fill hatch. Draw at the middle of three source cells.
            String wall="minecraft:polished_andesite";
            for(int u=-2;u<=0;u++){
                for(int v=-3;v<=-1;v++)put(u,v,-25,wall);
                put(u,-1,-26,wall);put(u,0,-26,wall);
                if(u!=-1)put(u,0,-24,wall);
            }
            for(int v=-1;v<=0;v++){put(-3,v,-25,wall);put(1,v,-25,wall);}
            // Climb from the outboard aisle to the rim; all three cells can be refilled from above.
            for(int step=0;step<4;step++)
                for(int v=-3;v<=-3+step;v++)put(3,v,-22-step,"minecraft:spruce_planks");
            put(2,0,-25,"minecraft:spruce_planks");
            for(int z:new int[]{-24,-22})put(-1,0,z,"create:fluid_pipe[north=true,south=true,east=false,west=false,up=false,down=false]");
            pumps.add(put(-1,0,-23,"create:mechanical_pump[facing=south]"));
            put(0,0,-23,"create:cogwheel[axis=z]");
            regulator(0,0,-22,"z",-192);
            motors.add(put(1,1,-22,"simulated:red_portable_engine[facing="+face(-1)+",lit=false]"));
            for(int u=-2;u<=0;u++)put(u,0,-25,"minecraft:water[level=0]");
        }
        void control(int u,int v,int z,String drive,String action,int dy){
            boolean invert=!action.equals("REVERSE");
            boolean slow=action.equals("SPEED");
            String part=slow?"simulated:analog_transmission":invert?"create:clutch":"create:gearshift";
            var unit=put(u,v,z,part+"[axis=z,powered="+invert+"]");
            if(slow)data(unit,"Signal",15);
            var p=put(u,v+dy,z,"realmfrontier:engine_telegraph[facing="+(dy>0?"down":"up")+",power="+(invert?15:0)+"]");
            controls.add(new Control(p,side,drive,action,invert));
        }
        void drive(){
            // A transmission's throttle acts between its axial input and its integral extra cog.
            // Mesh that cog with an adjacent parallel small cog, never take an axial bypass.
            regulator(2,-1,-17,"x",side*256);
            shaft(1,-1,-17,"x");
            put(0,-1,-17,"create:gearbox[axis=y]");
            control(0,-1,-16,"MAIN","SPEED",-1);
            put(0,0,-16,"create:cogwheel[axis=z]");
            control(0,0,-15,"MAIN","STOP",1);
            control(0,0,-14,"MAIN","REVERSE",1);
            for(int z=-13;z<0;z++)shaft(0,0,z,"z");

            // The transverse takeoff adds a second right-angle gearbox. Both screws push the stern
            // to port (-X) at positive throttle, irrespective of which side they are installed on.
            regulator(2,1,-15,"x",256);
            put(1,1,-15,"create:gearbox[axis=y]");
            control(1,1,-14,"STEER","SPEED",1);
            put(2,1,-14,"create:cogwheel[axis=z]");
            control(2,1,-13,"STEER","STOP",1);
            control(2,1,-12,"STEER","REVERSE",1);
            shaft(2,1,-11,"z");
            put(2,1,-10,"create:gearbox[axis=y]");
            for(int u=3;u<rim;u++)shaft(u,1,-10,"x");

            // Solid mounting beds with the inboard maintenance aisle left clear all the way through.
            for(int z=-22;z<=-10;z++)for(int v=-3;v<=-2;v++)
                put(2,v,z,"minecraft:light_gray_wool");
            for(int z=-22;z<=-10;z++)if(z!=-17)put(2,-1,z,"minecraft:polished_andesite");
            for(int z=-9;z<0;z++)for(int u=-2;u<=2;u++)
                put(u,-1,z,u==0?"minecraft:polished_andesite":"minecraft:spruce_planks");
            for(int step=0;step<3;step++)
                for(int v=-3;v<=-3+step;v++)put(-2,v,-12+step,"minecraft:spruce_planks");
        }
        void propellers(){
            // Per side at 256 RPM: 126/168 sails x 2 x 256 = 64512/86016 of 98304 SU;
            // 27/36 sails x 2 x 256 = 13824/18432 of 32768 SU. The pump is separately powered.
            int lateral=c==6?3:4,main=2*lateral;
            data(put(0,0,0,"aeronautics:propeller_bearing[facing=south]"),"ScrollValue",0);
            for(int z=1;z<=main;z++)for(int u=-2;u<=2;u++)for(int v=-2;v<=2;v++)
                if(Math.abs(u)+Math.abs(v)<4)put(u,v,z,"simulated:black_symmetric_sail[axis=z]");
            glue.add(new Glue(at(-2*side,-2,1),at(2*side,2,main)));
            data(put(rim,1,-10,"aeronautics:propeller_bearing[facing="+face(1)+"]"),"ScrollValue",0);
            for(int u=rim+1;u<=rim+lateral;u++)for(int v=0;v<=2;v++)for(int z=-11;z<=-9;z++)
                put(u,v,z,"simulated:black_symmetric_sail[axis=x]");
            glue.add(new Glue(at(rim+(side>0?1:lateral),0,-11),at(rim+(side>0?lateral:1),2,-9)));
        }
    }
}

