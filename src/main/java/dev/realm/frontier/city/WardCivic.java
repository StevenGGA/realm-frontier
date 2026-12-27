package dev.realm.frontier.city;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Municipal buildings and drill grounds. Fortifications share a five-wide wall
 * on z=6..10, with the patrol floor at y=6 and a clear vehicle passage below. */
final class WardCivic extends WardPlans {
    private void office(String id,int n){
        if(n==1){
            if(id.equals("I05"))house(6,7,4,5);
            else if(id.equals("I08"))canopy(8,6,6,4,5,stone);
            else loft(8,7,5,5,2,id.equals("I09")?STONE_BRICKS:beam);
            Block desk=switch(id){
                case "I05"->STONECUTTER;
                case "I09"->BARREL;
                case "I11"->FLETCHING_TABLE;
                case "I12"->BOOKSHELF;
                default->CARTOGRAPHY_TABLE;
            };
            put(6,0,5,desk);
        }else if(n==2){
            switch(id){
                case "I04"->{box(10,0,4,12,0,4,BARREL);flag(10,5,13,RED_WOOL);}
                case "I05"->{canopy(13,8,2,5,3,beam);box(12,0,4,14,1,4,beam);}
                case "I07"->stall(7,15,CYAN_WOOL);
                case "I08"->{for(int s:BOTH)stair(8+2*s,0,7,OAK_STAIRS,s>0?EAST:WEST,false);put(8,0,7,deck);}
                case "I09"->{box(10,0,3,11,1,3,BARREL);post(10,7,0,3,IRON_BARS);}
                case "I10"->{box(6,5,6,10,5,8,deck);put(8,5,7,CARTOGRAPHY_TABLE);}
                case "I11"->{box(5,0,10,7,0,10,deck);put(11,0,10,BARREL);}
                case "I12"->{for(int x:new int[]{5,11})box(x,5,4,x,6,10,BOOKSHELF);}
                default->throw new IllegalArgumentException(id);
            }
        }else{
            if(id.equals("I05"))lamp(13,15);
            else if(id.equals("I08")){tree(4,14,true);tree(12,14,true);}
            else if(id.equals("I10")){canopy(8,14,4,1,4,stone);flag(7,15,7,BLUE_WOOL);}
            else if(id.equals("I09")){for(int x:new int[]{2,14})post(x,13,0,3,STONE_BRICKS);}
            else {lamp(2,14);lamp(14,14);}
        }
    }
    private void officeHall(String id,int n){
        if(n==1){
            if(id.equals("I03")){
                room(16,0,7,10,5,6,false);hip(16,6,7,12,7,-1,RED_TERRACOTTA);
                for(int s:BOTH)for(int a=2;a<=8;a+=2){
                    stair(16+s*a,0,7,SPRUCE_STAIRS,SOUTH,false);put(16+s*a,0,6,deck);
                }
            }else loft(8,8,6,5,2,beam);
            put(11,0,4,CARTOGRAPHY_TABLE);
        }else if(n==2){
            if(id.equals("I03")){
                for(int x:new int[]{3,29}){canopy(x,8,2,5,4,stone);put(x,0,5,CARTOGRAPHY_TABLE);}
            }else if(id.equals("I02")){
                loft(25,8,6,5,2,tile);put(22,0,7,BARREL);
            }else {
                for(int x:new int[]{21,29})post(x,8,0,6,beam);
                box(21,6,8,29,6,8,deck);box(20,0,4,30,0,5,deck);
            }
        }else if(id.equals("I02")){
            for(int k=0;k<3;k++)room(16,k*5,5,3,3,5,k>0);
            hip(16,15,5,5,5,-1,stone);climb(16,4,0,12);flag(16,18,5,BLUE_WOOL);
        }else{
            lane(16,14,13,true);
            if(id.equals("I06"))put(26,0,4,STONECUTTER);
        }
    }
    private void sentry(int x,int z,int n){
        int y=(n-1)*5;
        room(x,y,z,3,3,5,n!=1);
        climb(x-1,z-1,y,y+4);
        if(n==3){hip(x,15,z,4,4,-1,tile);flag(x,17,z,RED_WOOL);}
    }
    private void wall(int x,int z,int len,int phase,boolean east){
        for(int j=-len;j<=len;j++)for(int k=-2;k<=2;k++){
            int a=x+(east?j:k),b=z+(east?k:j);
            if(phase==1)post(a,b,0,2,Math.abs(k)==2?beam:stone);
            if(phase==2)post(a,b,3,6,STONE_BRICKS);
            if(phase==3&&Math.abs(k)==2){
                put(a,7,b,COBBLESTONE_WALL);
                if(j%3==0)put(a,8,b,STONE_BRICKS);
            }
        }
    }
    private void gate(int x,int z,int phase){
        if(phase==1){
            box(x-2,-1,z-5,x+2,-1,z+5,ANDESITE);
            for(int s:BOTH)for(int q:BOTH)post(x+s*3,z+q*3,0,5,beam);
        }else if(phase==2){
            for(int i=-8;i<=8;i++)for(int j=-3;j<=3;j++){
                if(Math.abs(i)<3)continue;
                put(x+i,-1,z+j,stone);
                if(i==5||i==6||i<=-4&&i>=-7&&Math.abs(j)<3)continue;
                post(x+i,z+j,0,5,STONE_BRICKS);
            }
            climb(x-4,z+4,0,7);
            put(x-5,0,z,BARREL);
        }else{
            floor(x,z,8,3,7,STONE_BRICKS);
            room(x,7,z,6,3,5,true);
            hip(x,12,z,8,5,-1,RED_TERRACOTTA);
            flag(x,15,z,RED_WOOL);
        }
    }
    private void drill(int x,int z,int n,boolean horse){
        if(n==1){
            if(horse)canopy(x-10,z,4,10,5,beam);
            else house(x-10,z,4,10);
            for(int j=-7;j<=7;j+=4){
                put(x-12,0,z+j,horse?HAY_BLOCK:deck);
                put(x-11,0,z+j,horse?OAK_FENCE:RED_WOOL);
            }
        }else if(n==2){
            box(x-4,-1,z-10,x+4,-1,z+10,horse?COARSE_DIRT:ANDESITE);
            if(horse)canopy(x+10,z,4,10,5,beam);
            else loft(x+10,z,4,9,2,stone);
            for(int j=-7;j<=7;j+=4){
                post(x+3,z+j,0,1,SPRUCE_FENCE);put(x+3,2,z+j,horse?HAY_BLOCK:TARGET);
            }
        }else{
            room(x,0,z-13,4,2,4,true);hip(x,4,z-13,5,3,-1,tile);
            for(int s:BOTH)post(x+s*3,z+12,0,4,beam);
            box(x-3,4,z+12,x+3,4,z+12,stone);
            flag(x-3,5,z+12,horse?YELLOW_WOOL:RED_WOOL);
        }
    }
    private void fort(int n){
        if(n==1){
            sentry(8,7,1);house(9,23,6,7);
            gate(25,7,1);
        }
        if(n==2){
            sentry(8,7,2);gate(25,7,2);
            loft(41,22,6,7,2,stone);
            for(int x:new int[]{3,47})lamp(x,13);
        }
        if(n==3){
            sentry(8,7,3);gate(25,7,3);
            loft(41,6,5,4,2,beam);
            for(int i=12;i<=16;i++)post(i,7,0,6,STONE_BRICKS);
            for(int i=34;i<=35;i++)post(i,7,0,6,STONE_BRICKS);
            box(22,-1,14,28,-1,33,ANDESITE);
        }
    }
    private void castle(int n){
        drill(20,20,n,false);
        if(n==1){
            loft(49,13,10,6,2,stone);
            box(15,-1,37,54,-1,53,ANDESITE);
        }
        if(n==2){
            canopy(46,28,6,5,5,tile);
            for(int i:new int[]{9,58})loft(i,47,5,7,2,beam);
        }
        if(n==3){
            for(int j=1;j<=3;j++){
                wall(33,3,30,j,true);
                wall(3,33,30,j,false);wall(64,33,30,j,false);
                for(int x:new int[]{17,50})gate(x,62,j);
                wall(33,62,7,j,true);
                for(int x:new int[]{5,62})for(int z:new int[]{5,61})sentry(x,z,j);
            }
            flag(48,17,13,RED_WOOL);
        }
    }
    @Override void draw(String id,int n){
        switch(id){
            case "I01"->{
                if(n==1){room(4,0,4,3,3,4,true);put(2,0,2,CARTOGRAPHY_TABLE);}
                if(n==2){box(2,0,1,6,2,1,deck);put(4,1,1,beam);}
                if(n==3){loft(4,4,3,3,2,stone);}
            }
            case "I02","I03","I06"->officeHall(id,n);
            case "I04","I05","I07","I08","I09","I10","I11","I12"->office(id,n);
            case "J01","J07","J10"->{
                if(n==1){
                    if(id.equals("J07"))house(8,7,6,5);
                    else canopy(8,6,5,4,4,id.equals("J10")?WHITE_WOOL:tile);
                }
                if(n==2)for(int x:new int[]{5,11})for(int j=4;j<=8;j+=2){
                    put(x,0,j,id.equals("J07")?BARREL:deck);
                    put(x,0,j+1,id.equals("J10")?WHITE_WOOL:id.equals("J07")?FLETCHING_TABLE:RED_WOOL);
                }
                if(n==3){
                    for(int x:new int[]{1,15})box(x,0,1,x,0,13,OAK_FENCE);
                    flag(3,0,13,id.equals("J10")?WHITE_WOOL:RED_WOOL);
                }
            }
            case "J02","J04"->drill(16,16,n,id.equals("J04"));
            case "J03","J05"->{
                if(n==1){
                    box(2,0,1,13,3,1,stone);
                    for(int x:new int[]{4,8,12})put(x,2,1,TARGET);
                    box(2,-1,2,13,-1,23,ANDESITE);
                }
                if(n==2){
                    for(int x:new int[]{1,14})box(x,0,2,x,2,22,STONE_BRICKS);
                    if(id.equals("J05"))house(8,27,6,4);
                    else canopy(8,27,6,4,4,beam);
                }
                if(n==3){
                    put(4,0,26,id.equals("J05")?BOOKSHELF:FLETCHING_TABLE);
                    flag(13,0,31,id.equals("J05")?BLUE_WOOL:RED_WOOL);
                }
            }
            case "J06","J09"->{
                if(n==1){house(8,8,6,5);put(5,0,6,id.equals("J06")?FLETCHING_TABLE:CARTOGRAPHY_TABLE);}
                if(n==2)loft(25,7,6,4,2,stone);
                if(n==3){lane(17,14,10,true);put(27,0,6,id.equals("J06")?SMITHING_TABLE:BOOKSHELF);}
            }
            case "J08"->{
                int x=8+17*(n-1);
                if(n<3){
                    canopy(x,15,6,13,n==1?6:10,beam);
                    put(x-3,0,22,n==1?STONECUTTER:SMITHING_TABLE);
                    for(int s:BOTH)box(x+4*s,0,5,x+4*s,0,17,deck);
                }else{
                    box(35,-1,2,49,-1,30,ANDESITE);
                    for(int i:new int[]{36,48})post(i,10,0,9,beam);
                    box(36,9,10,48,9,10,beam);
                    flag(36,10,10,RED_WOOL);
                }
            }
            case "J11"->{wall(8,8,8,n,true);if(n==3)climb(3,11,0,8);}
            case "J12"->gate(8,8,n);
            case "J13"->sentry(4,4,n);
            case "J14"->fort(n);
            case "J15"->castle(n);
            default->throw new IllegalArgumentException(id);
        }
    }
}
