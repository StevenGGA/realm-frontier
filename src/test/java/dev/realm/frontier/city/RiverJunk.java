package dev.realm.frontier.city;

import java.util.Map;
import net.minecraft.core.BlockPos;

/** Lujiang silk guild livery. Decorative battened canvas has no windmill-sail tag or propulsion. */
final class RiverJunk {
    private final Map<BlockPos,String> blocks;
    private RiverJunk(Map<BlockPos,String> blocks){this.blocks=blocks;}
    static void decorate(Map<BlockPos,String> plan){new RiverJunk(plan).rig();}
    private void set(int x,int y,int z,String name){
        var p=new BlockPos(x,y,z);
        if(blocks.putIfAbsent(p,"minecraft:"+name)!=null)throw new IllegalStateException("Rigging overlap "+p+" "+blocks.get(p));
    }
    private void rig(){
        for(int z:new int[]{-24,3}){
            blocks.keySet().removeIf(p->p.getY()>=10&&Math.abs(p.getX())<=1&&p.getZ()>=z-2&&p.getZ()<=z+10);
        }
        blocks.replaceAll((p,v)->{
            int y=p.getY(),z=p.getZ(),x=Math.abs(p.getX());
            if(y==6&&z!=-17&&z!=-18&&v.equals("minecraft:blue_wool"))return "minecraft:red_wool";
            if(y==9&&x<=5&&z<20){
                if(v.equals("minecraft:warped_slab"))return "minecraft:dark_oak_slab";
                if(v.equals("minecraft:cyan_wool"))return "minecraft:stripped_spruce_log[axis=z]";
            }
            if(y>=8&&y<=9&&v.equals("minecraft:yellow_wool"))return "minecraft:mangrove_planks";
            if(z>=24&&z<=30&&v.equals("minecraft:white_wool")&&y<=18)
                return y%4==2?"minecraft:mangrove_planks":"minecraft:birch_planks";
            if(y==19&&z>=23&&z<=31&&v.endsWith("wool"))return "minecraft:dark_oak_planks";
            if(z>=32&&y>=18&&v.equals("minecraft:white_wool"))return "minecraft:yellow_wool";
            if(z>=32&&y>=18&&v.equals("minecraft:red_wool"))return "minecraft:cyan_wool";
            return v;
        });
        // Spar, bamboo battens, cloth panels and a cut-away leech. Keep both loading stations clear.
        sail(-24,-1,27,12);
        sail(3,1,29,14);
        // Narrow, swept timber eaves over the wheelhouse, and red lantern housings at the corners.
        for(int s:new int[]{-1,1}){
            for(int z=22;z<=32;z++)set(s*8,19,z,"dark_oak_slab[type=top]");
            for(int z:new int[]{22,32}){
                for(int x=1;x<=7;x++)set(s*x,19,z,"dark_oak_slab[type=top]");
                set(s*8,20,z,"dark_oak_stairs[facing="+(s==1?"east":"west")+"]");
                set(s*7,18,z,"red_wool");
                if(z==22)set(s*7,17,z,"lantern[hanging=true]");
            }
            for(int z:new int[]{24,27,30}){
                set(s*7,20,z,"mangrove_slab");set(s*6,20,z,"dark_oak_slab");
            }
            for(int z:new int[]{-24,3}){
                for(int x=1;x<=5;x++)set(s*x,21,z,"stripped_dark_oak_log[axis=x]");
                set(s*5,20,z,"chain");set(s*5,19,z,"red_wool");set(s*5,18,z,"lantern[hanging=true]");
            }
        }
        for(int z:new int[]{22,32})set(0,19,z,"dark_oak_slab[type=top]");
    }
    private void sail(int base,int sign,int top,int span){
        for(int y=10;y<=top;y++)set(0,y,base,"stripped_dark_oak_log");
        set(0,top+1,base,"lantern");
        for(int y=12;y<=top-1;y++){
            int dy=y-12,foot=top-y;
            int width=Math.min(span, Math.min(span-3+dy,4+foot));
            int breast=dy<3||foot<4?1:2;
            boolean rib=dy%3==0||y==top-1;
            for(int i=-breast;i<=width;i++){
                if(i==0)continue;
                String v=rib?"stripped_oak_log[axis=z]":i<0||i==width?"orange_wool":"red_wool";
                if(!rib&&(i==4||i==5)&&dy>3&&dy<8)v="yellow_wool";
                set(0,y,base+sign*i,v);
            }
        }
    }
}
