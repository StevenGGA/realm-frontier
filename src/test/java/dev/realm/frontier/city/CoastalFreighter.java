package dev.realm.frontier.city;

import java.util.*;
import net.minecraft.core.BlockPos;

/** Lujiang. South-facing propulsion bays are reserved for the separate drivetrain fitter. */
public final class CoastalFreighter {
    private CoastalFreighter(){}
    private final Map<BlockPos,String> cells=new LinkedHashMap<>();
    private static final int[] SIDES={-1,1};
    private static final int[] BOW={0,1,2,2,3,4,4,5,5,6,6,7,7,8,8,8,9,9,10,10,10,11,11,11};
    private static final int[] AFT={9,9,9,10,10,10,10,11,11,11,11,11};
    private static final String OAK="stripped_oak_log",TEAK="stripped_spruce_log",CREAM="white_wool",
        INK="black_wool",GLASS="light_blue_stained_glass",RED="red_wool",SEA="cyan_wool",
        GOLD="yellow_wool",SLAB="spruce_slab[type=top]",EDGE="dark_oak_slab";

    public static Map<BlockPos,String> plan(){
        CoastalFreighter f=new CoastalFreighter();
        f.shell();
        f.forecastle();
        f.hatches(-39,-28);
        f.hatches(-20,-7);
        f.hatches(7,19);
        f.crane(-24,1);
        f.crane(3,1);
        f.service();
        f.house();
        f.engineHall();
        f.validate();
        Map<BlockPos,String> ordered=new LinkedHashMap<>();
        f.cells.entrySet().stream().sorted(Map.Entry.comparingByKey())
            .forEach(e->ordered.put(e.getKey(),e.getValue()));
        return ordered;
    }

    private void put(int x,int y,int z,String block){
        var b=new BlockPos(x,y,z);
        if(Math.abs(x)>12||Math.abs(z)>59||y<0||y>35||cells.putIfAbsent(b,block.contains(":")?block:"minecraft:"+block)!=null)
            throw new IllegalStateException("Invalid Lujiang part "+b+" "+block);
    }
    private void post(int x,int a,int b,int z,String block){
        for(int y=a;y<=b;y++)put(x,y,z,block);
    }
    private void beam(int x0,int x1,int y,int z,String block){
        for(int x=x0;x<=x1;x++)put(x,y,z,block);
    }
    private void lamp(int x,int y,int z,String base){
        put(x,y,z,base);put(x,y+1,z,"lantern");
    }
    private void bin(int x,int y,int z){put(x,y,z,"barrel[facing=up]");}
    private void stair(int x,int y,int z){put(x,y,z,"spruce_stairs[facing=north,half=bottom]");}
    private int width(int z){
        if(z< -35)return BOW[z+59];
        if(z>47)return AFT[59-z];
        return 12;
    }

    private void shell(){
        for(int z=-59;z<=59;z++){
            int w=width(z);
            for(int x=-w;x<=w;x++){
                int d=Math.abs(x);
                // Rounded bilges. The centre keel and the access lanes stay continuous.
                if(d<=w-2)put(x,0,z,d==w-2?RED:"gray_wool");
                if(d<=w-1)put(x,1,z,d==w-1?RED:d<=2&&z>=-46&&z<=-35?"stone":"light_gray_wool");
                put(x,2,z,d==w||z==59?RED:d==0||d==4||d==8?"spruce_planks":"light_gray_wool");
                boolean outer=d==w||z==59;
                if(outer){
                    put(x,3,z,RED);
                    put(x,4,z,INK);
                    put(x,5,z,Math.abs(z)%7==0&&z<49?GLASS:INK);
                    put(x,6,z,z%11==0?"gray_wool":"blue_wool");
                }
                boolean stairwell=d==8&&z>=1&&z<=6||d==3&&z==26;
                // Submerged light side tanks relieve stern trim. Retain a three-wide centreline tunnel.
                if(!outer&&z>=32&&d>=2)post(x,3,5,z,"light_gray_wool");
                if(!stairwell){
                    if(outer)put(x,7,z,TEAK+"[axis=z]");
                    else if(d==0||d==7||d==10||Math.abs(z)<=1||z>=22&&z<=40)
                        put(x,7,z,d==0||Math.abs(z)<=1?"birch_planks":"spruce_planks");
                    else put(x,7,z,SLAB);
                }
            }
            if(z>=-42&&z<=47&&Math.abs(z)>1&&z!=21&&z!=22){
                for(int s:SIDES){
                    if(z==-41||z==-22||z==20||z==41||z==52)lamp(s*w,8,z,CREAM);
                    else put(s*w,8,z,z%6==0?CREAM:EDGE);
                }
            }
        }

    }

    private void forecastle(){
        for(int z=-59;z<=-43;z++){
            int w=width(z);
            for(int x=-w;x<=w;x++){
                int d=Math.abs(x);
                if(d==w||z==-43)put(x,8,z,INK);
                if(z==-43&&d==2)stair(x,9,z);
                else put(x,9,z,d==w?CREAM:"spruce_planks");
                if(d==w&&z!=-59)put(x,10,z,d%3==0?TEAK:EDGE);
            }
        }
        post(0,10,12,-59,TEAK);
        put(0,13,-59,"lantern");
        for(int s:SIDES){
            stair(2*s,8,-42);
            for(int z=-53;z<=-50;z++)put(s*2,10,z,TEAK+"[axis=z]");
            lamp(s*2,11,-52,"gray_wool");
            lamp(s*5,10,-45,s<0?RED:"lime_wool");
            for(int z=-47;z<=-45;z++)put(s*3,10,z,SEA);
        }
        mast(10,-48,22,4);
    }
    private void mast(int floor,int z,int peak,int reach){
        post(0,floor,peak,z,TEAK);
        for(int s:SIDES){
            for(int i=1;i<=reach;i++)put(i*s,peak-3,z,OAK+"[axis=x]");
            put(reach*s,peak-2,z,"lantern");
            for(int y=floor+1;y<=peak-5;y++)put(s,y,z,"chain");
            put(s,peak-4,z,"chain");
        }
        for(int j=1;j<=5;j++){
            put(0,peak,z+j,j<3?CREAM:RED);
            if(j<=3)put(0,peak-1,z+j,j<3?CREAM:RED);
        }
    }

    private void hatches(int bow,int stern){
        for(int z=bow;z<=stern;z++)for(int x=-6;x<=6;x++){
            int d=Math.abs(x);
            if(d==6||z==bow||z==stern)put(x,8,z,"gray_wool");
            else if(d==0||d==4)put(x,8,z,TEAK+"[axis=z]");
            if(d<=5)put(x,9,z,d==0||z==bow||z==stern||Math.floorMod(z-bow,4)==0?"warped_slab":SEA);
        }
        for(int s:SIDES){
            for(int z:new int[]{bow+1,bow+2,stern-2,stern-1})bin(7*s,8,z);
            for(int z=bow+1;z<stern;z++){
                if(z%3!=0){bin(4*s,3,z);bin(7*s,3,z);}
                if(z%4==0)lamp(9*s,3,z,TEAK);
            }
            for(int z:new int[]{bow,stern})post(s*6,3,6,z,TEAK);
        }
    }
    private void crane(int z,int along){
        for(int i=-1;i<=1;i++)for(int x=-1;x<=1;x++){
            put(x,8,z+i,INK);
            put(x,9,z+i,GOLD);
        }
        post(0,10,22,z,TEAK);
        for(int s:SIDES){
            post(s,10,14,z,GOLD);
            put(s,15,z,INK);
            put(s,16,z,GLASS);
            put(s,17,z,GOLD);
        }
        // Stepped truss, short counterbalance, and a suspended striped lifting block.
        for(int i=-2;i<=10;i++){
            int y=i<0?16:16+Math.floorDiv(i,3);
            if(i!=0)put(0,y,z+i*along,GOLD);
            if(i>=0&&i%3==0&&i!=0)put(0,y-1,z+i*along,INK);
            if(i==-2)put(0,y-1,z+i*along,INK);
            if(i>0&&i<=9)put(0,21,z+i*along,"chain[axis=z]");
        }
        post(0,20,20,z+9*along,"chain");
        post(0,13,18,z+10*along,"chain");
        put(0,12,z+10*along,INK);
        put(0,11,z+10*along,GOLD);
        put(0,23,z,"lantern");
    }


    private void service(){
        put(0,8,0,"simulated:physics_assembler[face=floor,facing=north]");
        for(int s:SIDES){
            for(int i=0;i<5;i++){
                post(s*8,3,6-i,1+i,TEAK);
                stair(s*8,7-i,1+i);
            }
            for(int i=0;i<6;i++)for(int x:new int[]{7,9})
                put(x*s,8,1+i,i==0||i==5?GOLD:EDGE);
            for(int z:new int[]{-42,-24,-3,21,31}){
                post(s*5,3,6,z,TEAK);
                lamp(s*3,3,z,OAK);
            }
            // Spares and a real workshop under the bridge. The engines occupy the next compartment.
            for(int z=23;z<=28;z++){
                put(s*6,3,z,z==23||z==28?"crafting_table":"furnace[facing="+(s<0?"east":"west")+"]");
                bin(s*8,3,z);
            }
            lamp(s*4,3,25,CREAM);
        }
    }

    private void cabin(int w,int start,int end,int base){
        for(int z=start;z<=end;z++)for(int x=-w;x<=w;x++){
            int d=Math.abs(x);
            if(d<w&&z!=start&&z!=end)continue;
            boolean entry=d<=1&&(z==end||z==start&&base<16);
            boolean window=d==w?z>start&&z<end&&(z%4!=0||base==16):d<w;
            if(!entry){
                put(x,base,z,base==8?SEA:CREAM);
                put(x,base+1,z,window?GLASS:CREAM);
            }
            // The machinery passage is a step up. Leave headroom under the aft lintel.
            if(!(base==8&&z==end&&d<=1))put(x,base+2,z,CREAM);
        }
    }
    private void house(){
        cabin(8,24,30,8);
        cabin(7,24,30,12);
        cabin(6,24,30,16);
        for(int z=23;z<=31;z++)for(int x=-9;x<=9;x++){
            if((z==28||z==29)&&Math.abs(x)==4)continue;
            put(x,11,z,Math.abs(x)==9||z==23?CREAM:"birch_planks");
            if(Math.abs(x)<=8)put(x,15,z,Math.abs(x)==8||z==23?SEA:"birch_planks");
        }
        for(int z=23;z<=31;z++)for(int x=-7;x<=7;x++)put(x,19,z,Math.abs(x)==7||z==23?INK:CREAM);
        for(int s:SIDES){
            // Separate descent to the repair bench, without crossing the exposed machinery.
            post(3*s,3,6,27,TEAK);
            post(3*s,3,7,26,"ladder[facing=north]");
            post(4*s,8,15,29,TEAK);
            post(4*s,8,15,28,"ladder[facing=north]");
            for(int z=25;z<=29;z+=2)bin(s*6,8,z);
            put(s*5,8,25,"smoker");
            put(s*5,8,26,"crafting_table");
            lamp(s*2,8,29,TEAK);
            for(int z=24;z<=30;z++){
                if(z==24||z==30)post(s*9,8,10,z,TEAK);
                put(s*10,11,z,z==24||z==30?CREAM:"orange_wool");
                if(z>24&&z<30)put(s*10,12,z,z==27?CREAM:"orange_wool");
            }
            lamp(s*8,16,23,s<0?RED:"lime_wool");
            lamp(s*5,12,26,OAK);
            lamp(s*5,16,29,OAK);
            for(int z=27;z<=29;z++)put(s*5,12,z,z==29?"cartography_table":"bookshelf");
            for(int z=25;z<=29;z++)put(s*8,16,z,EDGE);
        }
        // X=1 is the bridge controller recess, with the operator standing one block south.
        put(0,16,25,"lectern[facing=south]");
        put(2,16,25,"simulated:navigation_table[facing=up]");
        put(-2,16,25,"cartography_table");
        mast(20,27,30,5);
    }

    private void engineHall(){
        // Raised machinery floor. Each boiler bay has a 9 x 8 x 20 clear envelope.
        for(int z=31;z<=58;z++){
            int w=z<=51?10:Math.min(9,width(z)-1);
            for(int x=-w;x<=w;x++){
                int d=Math.abs(x);
                put(x,8,z,d==2||d==10?GOLD:d==0?SEA:"light_gray_wool");
                if(z>=52&&d>=4&&d<=8)post(x,9,10,z,INK);
            }
        }
        for(int z=32;z<=51;z++){
            for(int s:SIDES){
                for(int y=9;y<=16;y++){
                    if(z==49&&y==13)continue; // lateral thruster exits through this port
                    boolean glazing=y>=11&&y<=14&&z%4!=0&&z<48;
                    put(s*11,y,z,glazing?GLASS:y==10||y==15?SEA:y==9?INK:CREAM);
                }
                if(z%5==0)lamp(s,9,z,INK);
            }
        }
        for(int z=32;z<=52;z++)for(int x=-11;x<=11;x++){
            int d=Math.abs(x);
            boolean light=d>=4&&d<=8&&z%5!=0&&z>32&&z<51;
            put(x,17,z,light?GLASS:d==11||z==52?SEA:CREAM);
        }
        // Open front and back, carried by narrow outer frames. Access from the stern catwalk.
        for(int s:SIDES){
            post(s*10,9,16,31,TEAK);
            post(s*10,8,16,52,TEAK);
            post(s*2,9,17,53,INK);
            post(s*2,9,17,54,"ladder[facing=south]");
            for(int x=3;x<=9;x++){
                for(int y=13;y<=16;y++)if(y!=15||x>8)put(s*x,y,31,y==13?SEA:y==16?CREAM:GLASS);
            }
            for(int z=54;z<=58;z++)put(s*3,9,z,z%2==0?GOLD:EDGE);
            // Outer boarding walk reaches the forward machinery threshold from the main deck.
            put(s*11,8,31,CREAM);
        }
        for(int z=35;z<=39;z++)for(int x=-2;x<=2;x++){
            int r=Math.abs(x)+Math.abs(z-37);
            if(r>=2&&r<4){
                for(int y=18;y<=27;y++)put(x,y,z,y<20||y>25?INK:y==22||y==23?CREAM:RED);
            }
        }
    }

    private void validate(){
        if(cells.size()>=30000)throw new IllegalStateException("Lujiang displacement budget");
        for(int s:SIDES)for(int x=2;x<=10;x++)for(int y=9;y<=16;y++)for(int z=32;z<=51;z++)
            if(cells.containsKey(new BlockPos(s*x,y,z)))throw new IllegalStateException("Occupied drive bay");
        var pending=new HashSet<>(cells.keySet());
        var queue=new ArrayDeque<BlockPos>();
        BlockPos keel=new BlockPos(0,0,0);
        if(!pending.remove(keel))throw new IllegalStateException("Missing keel");
        queue.add(keel);
        while(!queue.isEmpty()){
            var p=queue.removeFirst();
            for(int s:SIDES)for(var q:List.of(p.offset(s,0,0),p.offset(0,s,0),p.offset(0,0,s)))
                if(pending.remove(q))queue.add(q);
        }
        if(!pending.isEmpty())throw new IllegalStateException("Loose part "+pending.iterator().next());
    }
}
