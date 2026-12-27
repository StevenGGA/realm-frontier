package dev.realm.frontier.city;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Only H01–H08 contain white residential beds. Infirmaries use low wooden cots. */
final class WardHomes extends WardPlans {
    private void pair(int x,int y,int z,int spread){
        bed(x-spread,y,z);bed(x+spread,y,z);
    }
    private void cottage(int x,int z){
        house(x,z,3,3);pair(x,0,z,2);
    }
    private void books(int x,int z,int w,int y){
        for(int i=-w;i<=w;i++)if(Math.abs(i)>1)post(x+i,z,y,y+1,BOOKSHELF);
    }
    private void row(int n){
        int x=5+(n-1)*11,z=n==1?8:n==2?5:9;
        loft(x,z,4,4,n==1?2:n==2?3:1,style==2?SANDSTONE:tile);
        pair(x,0,z,2);
        int porch=z+6;
        for(int i=-4;i<=4;i++){
            slab(x+i,3,porch,SPRUCE_SLAB,true);
            if(Math.abs(i)==4)post(x+i,porch,0,2,beam);
        }
        if(n==2){
            tree(13,14,true);box(15,-1,10,17,-1,16,stone);
            lamp(20,14);
        }
        if(n==3)put(x+3,0,porch,COMPOSTER);
    }
    private void merchant(int n){
        if(n==1){
            loft(7,8,5,5,2,stone);pair(7,5,8,2);
            stall(7,28,RED_WOOL);lane(3,20,5,false);
            box(14,-1,0,16,-1,33,ANDESITE);
        }else if(n==2){
            loft(24,6,7,4,2,beam);pair(24,5,6,3);
            box(21,0,3,27,0,3,BARREL);
            canopy(28,16,3,3,4,beam);
            tree(18,15,true);lamp(12,18);
            for(int j=14;j<=24;j++)for(int i=8;i<=10;i++)water(i,j);
            box(7,0,18,11,0,20,SPRUCE_SLAB);
        }else{
            loft(23,26,6,5,3,BLUE_TERRACOTTA);pair(23,10,26,3);
            for(int s:BOTH)box(23+3*s,0,27,23+3*s,0,30,deck);
            stall(12,31,CYAN_WOOL);
            lane(23,18,5,true);
            lamp(31,30);
        }
    }
    /** A walkable folded stair links both wings. Every landing meets the side doors at z=13. */
    private void apartments(int n){
        int y=4*(n-1);
        for(int x:new int[]{8,24}){
            int d=x==8?8:6;
            room(x,y,13,5,d,4,false);pair(x,y,11,2);
            floor(x,13,5,d,y+4,deck);
            int balcony=14+d;
            for(int k=x-5;k<=x+5;k++){
                put(k,y-1,balcony,deck);
                if(n>1)put(k,y,balcony,SPRUCE_FENCE);
                slab(k,y+3,balcony,SPRUCE_SLAB,true);
            }
            if(n==3){
                if(x==8)hip(x,y+4,13,7,d+2,-1,beam);
                else roof(x,y+4,13,6,d+1);
            }
        }
        box(14,y-1,13,18,y-1,15,deck);
        for(int x:new int[]{14,18})post(x,16,y,y+3,beam);
        if(n>1){
            for(int k=0;k<=1;k++)for(int j=0;j<2;j++){
                stair(14+k,y-4+j,12-j,SPRUCE_STAIRS,NORTH,false);
                stair(17+k,y-2+j,11+j,SPRUCE_STAIRS,SOUTH,false);
            }
            box(14,y-3,9,18,y-3,10,deck);
            post(16,9,y-4,y-2,beam);
        }
        if(n==1){
            stall(7,29,ORANGE_WOOL);tree(30,26,true);
            box(15,-1,16,17,-1,33,stone);
        }else if(n==2){
            house(23,27,4,4);put(21,0,26,CRAFTING_TABLE);
            lane(9,25,5,true);
        }else{
            loft(6,27,3,2,2,stone);
            for(int k=26;k<=30;k++)put(31,0,k,OAK_FENCE);
            lamp(18,23);
        }
    }
    private void court(int n){
        int x=34;
        if(n==1){
            box(31,-1,37,37,-1,67,SMOOTH_STONE);
            canopy(x,59,11,4,6,RED_TERRACOTTA);
            for(int s:BOTH){
                canopy(x+20*s,59,5,3,4,beam);
                box(x+s*22-3,0,57,x+s*22+3,0,57,deck);
                for(int z:new int[]{39,47,54,66})lamp(x+5*s,z);
                for(int i=10;i<=22;i++)for(int j=39;j<=51;j++){
                    int a=x+i*s;
                    if(i==10||i==22||j==39||j==51)put(a,-1,j,STONE_BRICKS);
                    else if(j==45)put(a,-1,j,deck);
                    else water(a,j);
                }
            }
            box(37,-1,44,67,-1,46,STONE_BRICKS);
        }
        if(n==2){
            // The dais and processional stair step up to an unobstructed throne aisle.
            box(16,-1,17,52,2,33,STONE_BRICKS);
            for(int i=-6;i<=6;i++)for(int k=0;k<3;k++){
                post(x+i,36-k,0,k-1,stone);
                stair(x+i,k,36-k,Math.abs(i)==6?COBBLESTONE_STAIRS:STONE_BRICK_STAIRS,NORTH,false);
                post(x+i,14+k,0,k-1,stone);
                stair(x+i,k,14+k,STONE_BRICK_STAIRS,SOUTH,false);
            }
            room(x,3,25,15,6,7,false);
            for(int s:BOTH){
                for(int k=4;k<=16;k+=4){
                    post(x+s*k,32,3,9,STRIPPED_MANGROVE_LOG);
                    put(x+s*k,3,32,CHISELED_STONE_BRICKS);
                    put(x+s*k,9,32,RED_TERRACOTTA);
                }
                for(int k=4;k<=12;k+=2){
                    stair(x+s*k,3,24,DARK_OAK_STAIRS,SOUTH,false);
                    put(x+s*k,3,25,CARTOGRAPHY_TABLE);
                }
            }
            box(33,3,19,35,3,32,RED_CARPET);
            hip(x,10,25,18,9,-1,RED_TERRACOTTA);
            room(x,14,25,11,4,5,false);
            hip(x,19,25,13,6,-1,DEEPSLATE_BRICKS);
            climb(25,23,3,17);
            for(int s:BOTH){
                int a=x+s*25;
                canopy(a,26,4,4,6,RED_TERRACOTTA);
                hip(a,10,26,4,4,-1,tile);
                tree(a,39,true);
            }
        }
        if(n==3){
            loft(34,7,10,5,2,RED_TERRACOTTA);
            for(int s:BOTH){
                int a=x+s*27;
                lane(a,46,13,false);
                lane(a,15,6,false);
                loft(x+s*17,8,4,4,2,tile);
                tower(a,6,4);
                tower(a,60,3);
                tree(x+12*s,15,true);
            }
        }
    }
    private void tower(int x,int z,int floors){
        for(int f=0;f<floors;f++){
            int r=4-f/2,h=f*6;
            room(x,h,z,r,r,5,f!=0);
            hip(x,h+5,z,r+2,r+2,f==floors-1?-1:r-1,RED_TERRACOTTA);
        }
        climb(x-1,z-1,0,(floors-1)*6+3);
        post(x,z,6*floors+2,6*floors+4,OAK_FENCE);
    }
    @Override void draw(String id,int n){
        switch(id){
            case "H01"->{
                if(n==1)cottage(8,5);
                if(n==2){room(2,0,5,2,3,4,false);roof(2,4,5,2,4);pair(2,0,5,1);}
                if(n==3){loft(13,12,2,2,2,tile);pair(13,0,13,1);lamp(6,12);}
            }
            case "H02"->{
                if(n==1){house(8,4,4,3);pair(8,0,4,2);}
                if(n==2){house(3,12,2,3);pair(3,0,12,1);}
                if(n==3){canopy(13,12,2,3,3,beam);put(14,0,10,COMPOSTER);}
            }
            case "H03"->{
                if(n==1){cottage(4,4);cottage(12,4);}
                if(n==2)cottage(4,12);
                if(n==3){cottage(12,12);box(7,0,8,9,0,8,deck);}
            }
            case "H04"->row(n);
            case "H05"->merchant(n);
            case "H06"->apartments(n);
            case "H07"->{
                if(n==1){loft(5,5,3,3,2,beam);pair(5,0,5,2);}
                if(n==2){house(12,11,3,3);pair(12,0,11,2);}
                if(n==3){tree(4,13,true);canopy(12,4,2,2,4,beam);books(12,3,2,0);}
            }
            case "H08"->{
                if(n==1){loft(16,7,8,5,2,wall);pair(16,5,7,3);}
                if(n==2){house(6,22,4,5);pair(6,0,22,2);canopy(16,29,4,3,4,tile);}
                if(n==3){loft(26,21,4,5,2,tile);pair(26,0,21,2);tree(13,18,true);tree(20,21,true);}
            }
            case "H09"->{
                if(n==1)loft(24,7,6,5,2,RED_TERRACOTTA);
                if(n==2)canopy(8,9,6,5,5,beam);
                if(n==3){lane(16,5,5,true);tree(16,13,true);}
            }
            case "H10"->court(n);
            case "H11"->{
                if(n==1)canopy(16,10,5,4,4,WHITE_TERRACOTTA);
                if(n==2)for(int x:new int[]{6,27}){
                    house(x,7,4,5);
                    for(int k:new int[]{-2,2}){
                        put(x+k,0,6,deck);put(x+k,0,7,WHITE_WOOL);
                    }
                }
                if(n==3){lane(16,3,8,true);put(18,0,2,CAULDRON);tree(29,14,true);}
            }
            case "H12"->{
                if(n==1)house(8,10,6,4);
                if(n==2){canopy(5,3,3,2,3,tile);books(8,7,4,0);}
                if(n==3){tree(13,3,true);for(int i:new int[]{5,7,9,11})put(i,0,11,deck);}
            }
            case "H13"->{
                if(n==1)loft(17,8,10,5,2,tile);
                if(n==2){loft(7,24,5,5,3,beam);books(7,20,4,5);}
                if(n==3){lane(26,22,7,false);canopy(20,27,4,3,4,tile);tree(17,18,true);}
            }
            case "H14"->{
                if(n==1)loft(8,8,6,5,2,beam);
                if(n==2){books(8,5,4,0);books(8,4,4,5);}
                if(n==3){books(8,11,4,5);stall(5,15,BLUE_WOOL);}
            }
            case "H15"->{
                if(n==1)canopy(8,8,6,6,5,stone);
                if(n==2)for(int i=3;i<=6;i++)for(int j=5;j<=10;j++)put(i,0,j,WATER_CAULDRON);
                if(n==3){for(int i=10;i<=13;i++)for(int j=5;j<=10;j++)put(i,0,j,WATER_CAULDRON);put(6,0,3,FURNACE);}
            }
            case "H16"->{
                if(n==1)box(7,-1,0,9,-1,16,ANDESITE);
                if(n>=2)for(int x:new int[]{2,5,11,14})for(int z=n==2?8:11;z<=15;z+=6){
                    put(x,0,z,STONE_BRICK_WALL);slab(x,0,z+1,STONE_BRICK_SLAB,false);
                }
                if(n==3)canopy(8,4,4,3,4,stone);
            }
            case "H17"->{
                if(n==1)canopy(8,27,5,4,5,stone);
                if(n==2){room(8,0,10,5,8,8,false);roof(8,8,10,6,9);}
                if(n==3){box(6,0,5,10,1,5,CHISELED_STONE_BRICKS);lane(8,21,6,true);}
            }
            default->throw new IllegalArgumentException(id);
        }
    }
}
