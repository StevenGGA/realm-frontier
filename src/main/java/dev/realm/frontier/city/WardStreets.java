package dev.realm.frontier.city;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

final class WardStreets extends WardPlans {
    private void road(int n){
        int half=n==1?1:n==2?2:5;
        for(int i=0;i<17;i++)for(int j=0;j<17;j++){
            int span=Math.min(Math.abs(i-8),Math.abs(j-8));
            if(span<=half)put(i,-1,j,span==1?GRAVEL:span==0?ANDESITE:span==5?STONE_BRICKS:POLISHED_ANDESITE);
        }
        if(n>=2)for(int a:new int[]{2,14})lamp(a,n==2?2:14);
    }
    private void canal(int n){
        if(n==1){
            for(int x=0;x<17;x++){
                for(int z=2;z<=14;z++){
                    if(z>=6&&z<=10)water(x,z);
                    else put(x,-1,z,z==5||z==11?STONE_BRICKS:ANDESITE);
                }
            }
        }
        if(n==2){
            for(int a:new int[]{2,14}){
                tree(a,2,true);tree(a,14,true);
                for(int j:new int[]{5,11})post(a,j,0,1,OAK_FENCE);
            }
            lamp(5,5);lamp(11,11);
        }
        if(n==3){
            for(int i=6;i<=10;i++)for(int j=3;j<=13;j++){
                int v=Math.abs(j-8),h=2-v/2;
                if(v%2==1)stair(i,h,j,SPRUCE_STAIRS,j>8?NORTH:SOUTH,false);
                else put(i,h,j,SPRUCE_PLANKS);
                if(i!=6&&i!=10)continue;
                put(i,h,j,beam);put(i,h+1,j,SPRUCE_FENCE);
                if(v==3)post(i,j,0,h,stone);
            }
        }
    }
    private void bridge(int n){
        int side=n==1?1:n==2?2:3;
        for(int i=-side;i<=side;i++)for(int j=0;j<17;j++){
            int a=Math.abs(j-8),h=Math.max(0,4-a);
            if(a>=5)put(8+i,-1,j,stone);
            if(a==4||a==2)post(8+i,j,0,h-1,stone);
            if(a>=1&&a<=4)stair(8+i,h,j,SPRUCE_STAIRS,j>8?NORTH:SOUTH,false);
            else if(a==0)put(8+i,h,j,deck);
            if(n==3&&Math.abs(i)==3&&a<=4)put(8+i,h+1,j,OAK_FENCE);
        }
    }
    private void market(int n){
        if(n==1){
            box(6,-1,0,10,-1,33,ANDESITE);
            box(0,-1,15,33,-1,19,POLISHED_ANDESITE);
            for(int x:new int[]{16,25})stall(x,7,x==16?CYAN_WOOL:RED_WOOL);
            for(int z:new int[]{10,23})lamp(5,z);
        }else if(n==2){
            lane(3,8,5,false);lane(3,26,5,false);
            for(int x:new int[]{15,24})stall(x,26,x==15?BLUE_WOOL:YELLOW_WOOL);
            tree(30,12,true);tree(30,22,true);
            box(14,-1,11,26,-1,23,STONE_BRICKS);
        }else{
            loft(20,3,7,2,2,tile);
            canopy(28,29,4,3,5,beam);
            for(int j:new int[]{10,22})flag(12,0,j,RED_WOOL);
            box(15,0,29,22,0,30,deck);
            for(int i=15;i<=22;i++)stair(i,0,28,SPRUCE_STAIRS,SOUTH,false);
        }
    }
    @Override void draw(String id,int n){
        switch(id){
            case "K01"->road(n);
            case "K01_CANAL"->canal(n);
            case "K02"->bridge(n);
            case "K03"->{
                if(n==1){
                    for(int i=5;i<=9;i++)for(int j=5;j<=9;j++)
                        if(Math.abs(i-7)<2&&Math.abs(j-7)<2)water(i,j);
                        else slab(i,0,j,COBBLESTONE_SLAB,false);
                    for(int s:BOTH)post(7+2*s,7,1,3,beam);
                    roof(7,4,7,3,3);
                }else if(n==2){
                    for(int i=0;i<17;i++){water(i,12);put(i,-1,11,stone);put(i,-1,13,stone);}
                    for(int i=5;i<=9;i++)slab(i,0,12,SPRUCE_SLAB,false);
                }else{
                    for(int s:BOTH)for(int q:BOTH)post(13+s,5+q,0,6,beam);
                    floor(13,5,2,2,8,deck);
                    for(int x=11;x<=15;x++)for(int z=3;z<=7;z++)
                        if(x==11||x==15||z==3||z==7)post(x,z,8,9,beam);
                    climb(13,7,0,9);
                }
            }
            case "K04"->{
                int x=n==1?8:n==2?3:13;
                for(int j=0;j<17;j++){
                    water(x,j);
                    for(int s:BOTH)put(x+s,-1,j,stone);
                }
                for(int j:new int[]{4,8,12})slab(x,0,j,SPRUCE_SLAB,false);
            }
            case "K05"->market(n);
            case "K06"->{
                if(n==1)lamp(0,0);
                if(n==2){post(2,0,0,2,beam);put(1,1,0,deck);}
                if(n==3){put(1,2,0,beam);slab(1,3,0,SPRUCE_SLAB,false);slab(2,3,0,SPRUCE_SLAB,false);}
            }
            case "K07"->{
                for(int x=0;x<=10;x++)for(int z=6;z<17;z++){
                    if(x<6&&z>10)continue;
                    if(n==1)post(x,z,0,2,stone);
                    if(n==2)post(x,z,3,6,STONE_BRICKS);
                    if(n==3&&(z==6||x==10))put(x,7,z,(x+z)%2==0?STONE_BRICKS:STONE_BRICK_SLAB);
                }
                if(n==3){climb(5,11,0,8);lamp(3,14);}
            }
            case "K08"->{
                // Civil support only. No unpowered, freely granted Create machinery.
                if(n==1)for(int i:new int[]{2,14})for(int j:new int[]{5,11})post(i,j,0,5,stone);
                if(n==2)box(0,6,5,16,6,8,deck);
                if(n==3){
                    box(0,6,9,16,6,11,deck);
                    for(int j:new int[]{5,11})box(0,7,j,16,7,j,OAK_FENCE);
                    climb(2,12,0,7);
                }
            }
            case "K09"->{
                if(n==1){
                    box(7,-1,0,9,-1,16,ANDESITE);
                    tree(3,4,true);tree(13,12,true);
                }else if(n==2){
                    for(int i=2;i<=5;i++)for(int j=9;j<=14;j++)water(i,j);
                    lamp(6,11);lamp(10,5);
                }else{
                    box(11,0,3,13,0,5,STONE_BRICKS);post(12,4,1,4,CHISELED_STONE_BRICKS);
                    slab(12,5,4,STONE_BRICK_SLAB,false);canopy(4,12,2,2,4,beam);
                }
            }
            default->throw new IllegalArgumentException(id);
        }
    }
}
