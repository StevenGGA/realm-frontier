package dev.realm.frontier.city;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static net.minecraft.world.level.block.Blocks.*;

/** West bank of the crown estate. All positions are relative to the map centre. */
final class CrownFarms {
    private final CrownMap m;
    private static final int[] SIDES={-1,1};
    private CrownFarms(CrownMap m){this.m=m;}
    static void build(CrownMap m){new CrownFarms(m).estate();}
    private void put(int x,int y,int z,Block b){m.set(x,y,z,b);}
    private void put(int x,int y,int z,BlockState b){m.set(x,y,z,b);}
    private void fill(int x,int y,int z,int X,int Y,int Z,Block b){m.box(x,y,z,X,Y,Z,b);}
    private static BlockState stairs(Block b,Direction d){
        return b.defaultBlockState().setValue(StairBlock.FACING,d);
    }
    private static BlockState timber(Direction.Axis axis){
        return SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,axis);
    }
    private static BlockState leaf(Block b){return b.defaultBlockState().setValue(LeavesBlock.PERSISTENT,true);}
    private void path(int a,int b,int c,int d){
        for(int x=a;x<=c;x++)for(int z=b;z<=d;z++)
            put(x,0,z,Math.floorMod(x*31+z*17,11)<3?COARSE_DIRT:PACKED_MUD);
    }
    private void estate(){
        for(int z=-104;z<=103;z++){
            if(z>=47&&z<=53)continue;
            path(-157,z,-153,z);
            if(z==-104||z==46||z==54||z==103)continue;
            for(int x=-162;x<=-160;x++)put(x,0,z,WATER);
            for(int x:new int[]{-163,-159}){
                put(x,0,z,z%3==0?MOSSY_COBBLESTONE:ANDESITE);
                if(Math.floorMod(x+z*11,13)==0)put(x,1,z,FERN);
            }
        }
        for(int z:new int[]{-63,-18,15,42,57,79}){
            path(-189,z-1,-164,z+1);path(-158,z-1,-113,z+1);
            fill(-163,0,z-1,-159,0,z+1,SPRUCE_PLANKS);
            for(int s:SIDES){
                fill(-163,1,z+2*s,-159,1,z+2*s,SPRUCE_SLAB);
                for(int x:new int[]{-163,-159}){
                    put(x,1,z+2*s,SPRUCE_LOG);put(x,2,z+2*s,LANTERN);
                }
            }
        }
        // North shelter belt, woodlot, sawyer's yard and two livestock courts.
        for(int i=0;i<4;i++)for(int j=0;j<4;j++)pine(-187+i*6,-100+j*6+(i&1),8+(i*5+j*3)%6);
        hall(-181,-73,6,4,1,4,0);
        for(int i=0;i<3;i++)for(int k=0;k<3-i;k++)
            m.box(-172,1+i,-77+k,-166,1+i,-77+k,timber(Direction.Axis.X));
        put(-169,1,-72,STONECUTTER);put(-170,1,-72,CRAFTING_TABLE);
        path(-182,-68,-180,-65);
        paddock(-151,-134);paddock(-132,-114);
        crop(-188,-59,-165,-43,0,0);crop(-188,-39,-165,-22,0,0);
        crop(-151,-59,-135,-43,1,0);crop(-131,-59,-114,-43,2,0);
        crop(-151,-39,-135,-22,0,0);crop(-131,-39,-114,-22,3,0);
        path(-189,-42,-164,-40);path(-152,-42,-113,-40);path(-134,-60,-132,-21);
        // Blossom orchard and apiary. The raised eastern beds descend towards the canal.
        for(int i=0;i<4;i++)for(int j=0;j<4;j++)fruit(-187+i*6,-12+j*6,(i+j*3)%5);
        for(int i=0;i<5;i++){
            int x=-187+i*5;
            put(x,1,10,OAK_LOG);put(x,2,10,BEEHIVE);put(x,3,10,SPRUCE_SLAB);
            for(int j=1;j<=3;j++)put(x+j,1,10+(j&1),j==1?POPPY:j==2?DANDELION:CORNFLOWER);
        }
        for(int i=0;i<3;i++){
            int x=-151+i*13;
            crop(x,-15,x+11,12,i==1?1:0,i);
            for(int k=0;k<i;k++)for(int dx=4;dx<=6;dx++)
                put(x+dx,i-k,13+k,stairs(STONE_BRICK_STAIRS,Direction.NORTH));
        }
        // Mill square and threshing court.
        path(-151,37,-115,45);path(-188,39,-164,45);
        hall(-176,30,8,7,1,7,1);
        for(int dx:new int[]{-7,5})hay(-176+dx,39,3);
        mill(-136,29);
        for(int x:new int[]{-149,-121}){
            fruit(x,21,0);fruit(x,30,2);
            hay(x,35,3);put(x,1,39,COMPOSTER);
        }
        // South-facing main road is left entirely to the town planner.
        hall(-177,67,7,6,-1,5,2);
        hall(-142,67,6,5,-1,4,2);
        hall(-123,68,6,6,-1,5,2);
        for(int x:new int[]{-177,-142,-123})path(x-1,58,x+1,61);
        for(int x:new int[]{-187,-167,-151,-133,-114}){
            fruit(x,62,2);fruit(x,74,3);
        }
        for(int x:new int[]{-187,-168,-151,-133,-115}){
            put(x,1,55,STONE_BRICKS);fill(x,2,55,x,4,55,SPRUCE_LOG);
            put(x,5,55,LANTERN);put(x,6,55,DEEPSLATE_TILE_SLAB);
        }
        crop(-188,82,-165,101,1,0);crop(-151,82,-135,101,0,0);
        for(int x=-131;x<=-114;x++)for(int z=82;z<=101;z++){
            if((z-82)%5==4)continue;
            if((x+z)%3==0)put(x,1,z,(z<92)?PUMPKIN:MELON);
            else put(x,1,z,(x+z)%2==0?SHORT_GRASS:FERN);
        }
        for(int z:new int[]{-55,-30,1,28,68,91}){
            put(-158,1,z,STONE_BRICKS);fill(-158,2,z,-158,3,z,SPRUCE_LOG);
            put(-158,4,z,LANTERN);put(-158,5,z,DEEPSLATE_TILE_SLAB);
        }
    }
    private void crop(int a,int b,int c,int d,int kind,int h){
        BlockState tilled=FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE,7);
        for(int x=a;x<=c;x++)for(int z=b;z<=d;z++){
            if(h>0)fill(x,1,z,x,h,z,DIRT);
            if(x==a||x==c||z==b||z==d){
                put(x,h,z,h>0?MOSSY_STONE_BRICKS:PACKED_MUD);continue;
            }
            int row=z-b-1,rows=d-b-1;
            int strips=Math.ceilDiv(rows,9);
            boolean wet=false;
            for(int j=0;j<strips;j++)if(row==(j*rows/strips+(j+1)*rows/strips-1)/2)wet=true;
            if(wet){put(x,h,z,WATER);continue;}
            put(x,h,z,tilled);
            int age=(x*13+z*19)%9==0?6:7;
            BlockState state=switch(kind){
                case 1->CARROTS.defaultBlockState().setValue(BlockStateProperties.AGE_7,age);
                case 2->POTATOES.defaultBlockState().setValue(BlockStateProperties.AGE_7,age);
                case 3->BEETROOTS.defaultBlockState().setValue(BlockStateProperties.AGE_3,3);
                default->WHEAT.defaultBlockState().setValue(BlockStateProperties.AGE_7,age);
            };
            put(x,h+1,z,state);
        }
    }
    private void pine(int x,int z,int h){
        for(int y=3;y<=h;y++){
            int r=y==h?0:y>=h-2?1:(y%3==0?2:1);
            for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++)
                if(i*i+j*j<=r*r+1)put(x+i,y,z+j,leaf(SPRUCE_LEAVES));
        }
        fill(x,1,z,x,h-2,z,SPRUCE_LOG);
    }
    private void fruit(int x,int z,int variety){
        for(int y=3;y<=5;y++)for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            if(i*i+j*j>(y==5?2:5))continue;
            Block b=variety==0?CHERRY_LEAVES:(i*3+j+y+variety)%5==0?FLOWERING_AZALEA_LEAVES:OAK_LEAVES;
            put(x+i,y,z+j,leaf(b));
        }
        fill(x,1,z,x,3,z,OAK_LOG);
    }
    private void hay(int x,int z,int n){
        for(int y=1;y<=n;y++)fill(x,y,z,x+n-y,y,z+1,HAY_BLOCK);
    }
    private void paddock(int a,int b){
        int c=(a+b)>>1;
        for(int x=a;x<=b;x++)for(int z=-101;z<=-67;z++){
            if(x!=a&&x!=b&&z!=-101&&z!=-67)continue;
            if(z==-67&&x==c){put(x,1,z,OAK_FENCE_GATE);continue;}
            put(x,1,z,OAK_FENCE.defaultBlockState().setValue(FenceBlock.NORTH,z!=-101&&(x==a||x==b))
                .setValue(FenceBlock.SOUTH,z!=-67&&(x==a||x==b))
                .setValue(FenceBlock.WEST,x!=a&&(z==-101||z==-67))
                .setValue(FenceBlock.EAST,x!=b&&(z==-101||z==-67)));
        }
        hall(c,-94,6,4,1,4,0);hay(a+2,-87,2);
        fill(b-3,0,-87,b-2,0,-84,WATER);
        path(c-1,-70,c+1,-65);
    }
    /** Timber frame with an open street entrance, accessible workshop and ventilated gables. */
    private void hall(int x,int z,int w,int d,int front,int h,int use){
        fill(x-w,0,z-d,x+w,0,z+d,SPRUCE_PLANKS);
        for(int u=-w;u<=w;u++)for(int v=-d;v<=d;v++){
            if(Math.abs(u)!=w&&Math.abs(v)!=d)continue;
            int a=x+u,b=z+v*front;
            boolean post=(Math.abs(u)==w&&(v%4==0||Math.abs(v)==d))||Math.abs(v)==d&&Math.abs(u)==2;
            for(int y=1;y<=h;y++){
                if(v==d&&Math.abs(u)<=1&&y<h)continue;
                if(use==0&&v==d&&!post&&y<h)continue;
                boolean window=y>=2&&y<=3&&(Math.abs(u)==w||Math.abs(u)>=4&&Math.abs(u)<=w-2);
                put(a,y,b,post?SPRUCE_LOG:y==h?DARK_OAK_PLANKS:y==1?STONE_BRICKS:
                    window?GLASS:use==2?WHITE_TERRACOTTA:STRIPPED_OAK_WOOD);
            }
        }
        for(int u=-w-1;u<=w+1;u++){
            int edge=w+1-Math.abs(u),y=h+1+edge/2;
            for(int v=-d-1;v<=d+1;v++){
                if(u==0)put(x,y,z+v,POLISHED_DEEPSLATE);
                else if(edge%2==0)put(x+u,y,z+v,stairs(DEEPSLATE_TILE_STAIRS,u<0?Direction.EAST:Direction.WEST));
                else put(x+u,y,z+v,DEEPSLATE_TILES);
                if(Math.abs(v)==d&&y>h+1)fill(x+u,h+1,z+v,x+u,y-1,z+v,u%3==0?SPRUCE_LOG:WHITE_TERRACOTTA);
            }
        }
        fill(x,h+2+(w+1)/2,z-d-1,x,h+2+(w+1)/2,z+d+1,DEEPSLATE_TILE_SLAB);
        for(int s:SIDES){
            put(x+s*2,h,z+front*(d+1),SPRUCE_PLANKS);
            put(x+s*2,h-1,z+front*(d+1),LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true));
        }
        if(use==2){
            fill(x-w+1,1,z-d+2,x-w+1,h+w/2+3,z-d+2,BRICKS);
            put(x-w+2,1,z-d+2,FURNACE);put(x-w+3,1,z-d+2,SMOKER);
            put(x+w-1,1,z,CRAFTING_TABLE);put(x+w-1,1,z-1,BARREL);
            put(x,1,z,SPRUCE_SLAB);put(x,2,z,LANTERN);
        }else if(use==1){
            for(int a:new int[]{-6,4})for(int b:new int[]{-4,0,3})hay(x+a,z+b,3);
            for(int i=-2;i<=2;i++)put(x+i,1,z-d+1,BARREL);
        }else put(x-w+1,1,z-d+1,BARREL);
    }
    private static boolean inside(int i,int j,int r){
        return Math.abs(i)<=r&&Math.abs(j)<=r&&Math.abs(i)+Math.abs(j)<=r+r/2;
    }
    private void mill(int x,int z){
        for(int y=0;y<=24;y++){
            int r=y<=6?6:y==7?7:y<=12?5:y<=18?4:y==19?5:24-y;
            for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
                if(!inside(i,j,r))continue;
                boolean floor=y==0||y==7||y==13||y>=19;
                if(!floor&&inside(i,j,r-1))continue;
                if(y>0&&y<=4&&j==6&&Math.abs(i)<=1)continue;
                if(y==8&&j==-5&&i==0||y==9&&j==-5&&i==0)continue;
                if((y==7||y==13)&&i==-2&&j==0)continue;
                boolean trim=y==6||y==12||y==18||Math.abs(i)==2&&Math.abs(j)==r||Math.abs(j)==2&&Math.abs(i)==r;
                boolean pane=(y==3||y==4||y==10||y==11||y==15||y==16)&&(i==0||j==0);
                Block b=y>=19?DEEPSLATE_TILES:floor?SPRUCE_PLANKS:trim?DARK_OAK_LOG:pane?GLASS:y<=2?STONE_BRICKS:WHITE_TERRACOTTA;
                put(x+i,y,z+j,b);
            }
        }
        for(int i=-7;i<=7;i++)for(int j=-7;j<=7;j++)
            if(inside(i,j,7)&&!inside(i,j,6))put(x+i,8,z+j,SPRUCE_SLAB);
        fill(x-3,1,z,x-3,14,z,SPRUCE_LOG);
        for(int y=1;y<=14;y++)put(x-2,y,z,LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.EAST));
        fill(x,1,z,x,18,z,STRIPPED_SPRUCE_LOG);
        for(int s:SIDES){
            put(x+s*3,1,z+3,BARREL);put(x+s*3,2,z+3,LANTERN);
            put(x+s*2,1,z-2,CRAFTING_TABLE);
            hay(x+s*3,1+z,2);
        }
        // An offset linen sail is carried on the trailing edge of each spoke.
        m.box(x,16,z,x,16,z+10,timber(Direction.Axis.Z));
        for(int arm=0;arm<4;arm++){
            int a=new int[]{1,0,-1,0}[arm],b=new int[]{0,1,0,-1}[arm];
            for(int t=1;t<=11;t++){
                int skew=(t+1)/3;
                int dx=t*a-skew*b,dy=t*b+skew*a;
                put(x+dx,16+dy,z+9,SPRUCE_LOG);
                if(t>1&&skew!=t/3)put(x+dx+b,16+dy-a,z+9,SPRUCE_LOG);
                if(t<3)continue;
                for(int k=1;k<=3;k++)put(x+dx-k*b,16+dy+k*a,z+9,
                    k==3||t==11||t==3?OAK_PLANKS:t==9?RED_TERRACOTTA:WHITE_WOOL);
            }
        }
        fill(x-1,15,z+10,x+1,17,z+10,DARK_OAK_PLANKS);put(x,16,z+11,CHISELED_STONE_BRICKS);
        fill(x,25,z,x,27,z,SPRUCE_LOG);fill(x+1,26,z,x+3,27,z,RED_WOOL);
    }
}
