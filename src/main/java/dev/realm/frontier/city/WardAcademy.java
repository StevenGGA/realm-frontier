package dev.realm.frontier.city;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Teaching buildings are independent of the spell ledger and recipe machinery. */
final class WardAcademy extends WardPlans {
    private static final Block SKY=BLUE_TERRACOTTA,EDGE=POLISHED_ANDESITE,BRASS=POLISHED_GRANITE;
    private static int radius(int i,int j){
        return Math.max(Math.abs(i),Math.abs(j))+(Math.min(Math.abs(i),Math.abs(j))+1)/2;
    }
    private void compass(int x,int y,int z,int r){
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            int d=radius(i,j);
            if(d<=r)put(x+i,y-1,z+j,d==r?SKY:i==0||j==0?EDGE:
                Math.abs(i)==Math.abs(j)?BRASS:STONE_BRICKS);
        }
    }
    private void diagram(int x,int z){
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)
            put(x+i,-1,z+j,i==0&&j==0?BRASS:(i+j)%2==0?SKY:EDGE);
    }
    private void stacks(int x,int y,int z){
        for(int s:BOTH)for(int i=2;i<=4;i++)post(x+i*s,z,y,y+1,BOOKSHELF);
    }
    private void meridian(int x,int y,int z,int r){
        // Three arcs have different inclinations, above an open sight line on the north terrace.
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            int q=i*i+j*j;
            if(Math.abs(q-r*r)<=r)put(x+i,y+j,z,i==0||j==0?CUT_SANDSTONE:BRASS);
            if(Math.abs(q-(r-1)*(r-1))<r)put(x,y+i,z+j,i==0||j==0?BRASS:EDGE);
            if(Math.abs(q-(r-2)*(r-2))<=r-2)put(x+i,y+Math.floorDiv(i,2),z+j,SKY);
            if(q<=4)for(int k=-2;k<=2;k++)if(q+k*k<=5&&q+k*k>=2)
                put(x+i,y+k,z+j,k==0?LIGHT_BLUE_STAINED_GLASS:BLUE_STAINED_GLASS);
        }
        post(x,z,y-r,y+r+1,beam);
        put(x,y+r+2,z,STONE_BRICK_WALL);
    }
    private void observatory(int n){
        int x=16,z=15;
        if(n==1){
            compass(x,0,z,12);
            box(14,-1,28,18,-1,33,EDGE);
            for(int s:BOTH){
                house(x+s*10,27,4,3);
                put(x+s*10+2,0,26,CARTOGRAPHY_TABLE);
                lamp(x+s*4,30);
            }
        }else if(n==2){
            for(int t=0;t<3;t++){
                int y=7*t,r=9-2*t;
                for(int i=-r-2;i<=r+2;i++)for(int j=-r-2;j<=r+2;j++){
                    int d=radius(i,j),k=Math.min(Math.abs(i),Math.abs(j));
                    if(d<=r)put(x+i,y-1,z+j,d==r?EDGE:deck);
                    if(d==r){
                        boolean pier=k==2||Math.abs(Math.abs(i)-Math.abs(j))<=1;
                        if(pier){post(x+i,z+j,y,y+4,beam);put(x+i,y+4,z+j,BRASS);}
                        else if(k>=2){
                            put(x+i,y,z+j,stone);
                            if(t==0)post(x+i,z+j,y+1,y+3,LIGHT_BLUE_STAINED_GLASS);
                        }
                        put(x+i,y+5,z+j,SKY);
                    }
                    if(d>=r-1&&d<=r+2){
                        int h=y+5+(r+2-d)/2;
                        put(x+i,h,z+j,d==r+2||k==0?tile:SKY);
                        if(d==r+2)slab(x+i,h-1,z+j,SPRUCE_SLAB,true);
                    }
                }
            }
            compass(x,21,z,5);
            climb(x-2,z,0,22);
            for(int s:BOTH){
                post(x+s*4,z-1,21,22,beam);
                post(x+s*4,z+1,21,22,beam);
            }
        }else{
            // Keep the northern quadrant of the observation floor open to the sky.
            post(x,z+2,21,22,STONE_BRICKS);
            meridian(x,30,z+2,7);
            for(int s:BOTH){
                lane(x+s*14,14,8,false);
                tree(x+s*11,4,true);
            }
        }
    }
    private void academy(int n){
        if(n==1){
            // The first low teaching hall remains in service inside the lecture court.
            room(34,0,36,7,6,5,false);
            floor(34,36,7,6,5,deck);
            diagram(34,38);
            put(29,0,33,CARTOGRAPHY_TABLE);put(39,0,33,CRAFTING_TABLE);
            for(int x:new int[]{30,32,36,38})stair(x,0,40,SPRUCE_STAIRS,SOUTH,false);
            box(32,-1,43,36,-1,50,EDGE);
            box(18,-1,44,31,-1,46,ANDESITE);
            for(int s:BOTH)lamp(34+s*5,46);
        }else if(n==2){
            // West practice green. Its sight lines are kept clear of the galleries.
            box(5,-1,6,19,-1,42,ANDESITE);
            for(int x:new int[]{4,20})box(x,0,6,x,2,42,STONE_BRICKS);
            box(5,0,5,19,4,5,stone);
            for(int x:new int[]{8,12,16}){
                put(x,2,5,TARGET);stair(x,0,40,SPRUCE_STAIRS,SOUTH,false);
                for(int j:new int[]{14,25,35})slab(x,0,j,SMOOTH_STONE_SLAB,false);
            }
            lane(23,24,17,false);
            compass(36,0,14,10);tree(47,11,true);
            canopy(31,6,4,3,5,SKY);
            for(int j:new int[]{11,17})diagram(36,j);
            for(int i=28;i<=42;i++)put(i,0,26,STONE_BRICK_SLAB);
        }else{
            room(34,5,36,7,6,6,false);stacks(34,5,31);
            hip(34,11,36,9,8,-1,SKY);
            climb(28,32,0,8);
            loft(46,29,3,5,3,SKY);
            loft(8,46,5,2,2,SKY);
            lane(17,46,3,true);
            for(int q:BOTH)for(int i=0;i<5;i++)post(34+q*(2+i),43,5,5,BRASS);
            flag(20,3,41,BLUE_WOOL);
            tree(46,45,true);tree(2,26,true);
        }
    }
    private void range(int n){
        if(n==1){
            box(2,-1,2,12,-1,31,ANDESITE);
            box(2,0,1,12,3,1,stone);
            for(int i:new int[]{4,7,10})put(i,2,1,TARGET);
        }
        if(n==2){
            for(int x:new int[]{1,13})box(x,0,2,x,2,29,STONE_BRICKS);
            for(int z:new int[]{10,20,27})for(int x:new int[]{2,12})put(x,0,z,BRASS);
        }
        if(n==3){canopy(7,29,4,3,4,SKY);flag(13,3,26,BLUE_WOOL);}
    }
    private void craft(int x,int z,int kind){
        room(x,0,z,6,5,5,false);
        hip(x,5,z,7,6,-1,SKY);
        put(x-3,0,z+4,BARREL);put(x+3,0,z+4,BARREL);
        put(x,0,z-4,kind==6?CAULDRON:kind==8?SMITHING_TABLE:CRAFTING_TABLE);
        if(kind==6)put(x-2,0,z-4,FURNACE);
        if(kind==9)put(x+3,0,z-3,CARTOGRAPHY_TABLE);
        if(kind==10)put(x-3,0,z-3,STONECUTTER);
    }
    @Override void draw(String id,int n){
        switch(id){
            case "G01"->{
                if(n==1){diagram(4,4);put(2,0,3,CRAFTING_TABLE);}
                if(n==2)canopy(4,4,3,3,4,SKY);
                if(n==3){put(6,0,3,CARTOGRAPHY_TABLE);lamp(1,8);}
            }
            case "G02"->{
                if(n==1)compass(8,0,8,5);
                if(n==2)for(int i=0;i<17;i++)for(int j=0;j<17;j++)
                    if(i<=1||j<=1||i>=15||j>=15)put(i,-1,j,ANDESITE);
                if(n==3){house(5,5,2,2);lamp(13,12);}
            }
            case "G03"->range(n);
            case "G04"->{
                if(n==1)loft(8,7,5,5,2,SKY);
                if(n==2){stacks(8,5,5);put(11,0,10,BARREL);}
                if(n==3){stacks(8,5,10);canopy(8,14,4,1,3,beam);}
            }
            case "G05"->academy(n);
            case "G06","G09","G10"->{
                int kind=Integer.parseInt(id.substring(1));
                if(n==1)craft(8,7,kind);
                if(n==2){
                    for(int x:new int[]{3,13})box(x,0,6,x,0,9,deck);
                    put(11,0,7,kind==6?CAULDRON:kind==9?BOOKSHELF:GRINDSTONE);
                }
                if(n==3){stall(4,15,kind==6?GREEN_WOOL:BLUE_WOOL);lamp(13,14);}
            }
            case "G07","G08"->{
                if(n==1)craft(8,7,id.equals("G07")?6:8);
                if(n==2){loft(25,7,6,5,2,SKY);put(28,0,7,id.equals("G07")?CAULDRON:GRINDSTONE);}
                if(n==3){lane(20,14,9,true);put(26,0,3,BARREL);}
            }
            case "G11"->{
                if(n==1){room(8,0,8,5,5,5,false);floor(8,8,5,5,5,deck);put(8,0,8,ENCHANTING_TABLE);}
                if(n==2){
                    for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++)
                        if((Math.abs(i)==2||Math.abs(j)==2)&&(i!=0||j!=2))put(8+i,0,8+j,BOOKSHELF);
                    room(8,5,8,4,4,5,true);floor(8,8,4,4,10,deck);
                    climb(5,5,0,8);
                }
                if(n==3){
                    room(8,10,8,4,4,5,true);hip(8,15,8,6,6,-1,SKY);
                    climb(5,5,9,12);put(10,10,8,ANVIL);put(6,10,8,GRINDSTONE);
                }
            }
            case "G12"->{
                if(n==1)craft(8,25,9);
                if(n==2){craft(25,25,10);lane(17,16,11,true);}
                if(n==3){
                    loft(24,7,7,5,2,SKY);canopy(8,7,4,4,5,SKY);
                    post(8,7,5,8,beam);meridian(8,13,7,5);
                }
            }
            case "G13"->observatory(n);
            case "G14"->{
                int y=(n-1)*6;
                room(8,y,8,6-n,6-n,5,n>1);
                hip(8,y+5,8,8-n,8-n,n==3?-1:5-n,SKY);
                climb(7,7,y,y+5);
                if(n==1)put(11,0,7,BARREL);
                if(n==3)flag(8,20,8,BLUE_WOOL);
            }
            default->throw new IllegalArgumentException(id);
        }
    }
}
