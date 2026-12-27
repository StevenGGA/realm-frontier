package dev.realm.frontier.city;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.entity.npc.VillagerProfession.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/** The north court and the two river wards of the exhibition capital. */
final class CrownTown {
    private final CrownMap m;
    private CrownTown(CrownMap m){this.m=m;}
    private static final Block TIMBER=STRIPPED_DARK_OAK_LOG, RED=STRIPPED_MANGROVE_LOG,
        ASH=DEEPSLATE_TILES, WHITE=WHITE_TERRACOTTA, LAMP=OCHRE_FROGLIGHT;
    private static final Block[] WALLS={WHITE_CONCRETE,WHITE,SMOOTH_SANDSTONE,CALCITE};
    private static final Block[] CLOTH={RED_WOOL,CYAN_WOOL,ORANGE_WOOL,BLUE_WOOL,GREEN_WOOL};
    static void build(CrownMap m){
        var c=new CrownTown(m);
        c.court();
        c.wards();c.westGarden();c.vendors();
    }
    private void b(int x,int y,int z,Block v){m.set(x,y,z,v);}
    private void b(int x,int y,int z,BlockState v){m.set(x,y,z,v);}
    private void box(int x,int y,int z,int u,int h,int v,Block type){m.box(x,y,z,u,h,v,type);}
    private void post(int x,int z,int y,int h,Block type){box(x,y,z,x,h,z,type);}
    private void stair(int x,int y,int z,Block type,Direction face,boolean top){
        b(x,y,z,type.defaultBlockState().setValue(HORIZONTAL_FACING,face).setValue(HALF,top?Half.TOP:Half.BOTTOM));
    }
    private void slab(int x,int y,int z,Block type,boolean high){
        b(x,y,z,type.defaultBlockState().setValue(SLAB_TYPE,high?SlabType.TOP:SlabType.BOTTOM));
    }
    private void pendant(int x,int y,int z){
        b(x,y,z,DARK_OAK_FENCE);b(x,y-1,z,LAMP);
        slab(x,y-2,z,RED_NETHER_BRICK_SLAB,true);
    }
    private void tree(int x,int z,boolean pink){
        int s=pink?1:-1;
        post(x,z,1,5,TIMBER);b(x+s,4,z,TIMBER);b(x+s,5,z,TIMBER);b(x+2*s,5,z,TIMBER);
        var leaf=(pink?CHERRY_LEAVES:SPRUCE_LEAVES).defaultBlockState().setValue(PERSISTENT,true);
        for(int[] a:new int[][]{{0,7,0},{-s,5,1},{s*2,6,0},{0,5,-1}}){
            for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++)if(i*i+j*j<=5){
                b(x+a[0]+i,a[1],z+a[2]+j,leaf);
                if(i*i+j*j<=2)b(x+a[0]+i,a[1]+1,z+a[2]+j,leaf);
            }
        }
    }
    // Swept hips with a raised ridge and projecting carved corners. The next storey
    // fills the opening, keeping the core of the observatory accessible by ladder.
    private void hip(int x,int z,int y,int w,int d,int hole,boolean jade){
        int span=Math.min(w,d);
        for(int i=-w;i<=w;i++)for(int j=-d;j<=d;j++){
            if(hole>=0&&Math.max(Math.abs(i),Math.abs(j))<=hole)continue;
            int u=w-Math.abs(i),v=d-Math.abs(j),k=Math.min(u,v);
            int rise=hole>=0?k/2:(k*k+span)/(2*span), curl=Math.max(0,3-u-v);
            int h=y+rise+curl;
            boolean rib=u==v||k==0;
            boolean green=jade&&(rib||k==1);
            Block tile=green?DARK_PRISMARINE:ASH;
            Direction face=u<v?(i<0?EAST:WEST):(j<0?SOUTH:NORTH);
            if(k==span||u==v||curl>0){
                b(x+i,h,z+j,tile);
                if(k==span||u==v)slab(x+i,h+1,z+j,green?DARK_PRISMARINE_SLAB:DEEPSLATE_TILE_SLAB,false);
            }else if(k==0||((k+1)*(k+1)+span)/(2*span)>rise)
                stair(x+i,h,z+j,green?DARK_PRISMARINE_STAIRS:DEEPSLATE_TILE_STAIRS,face,false);
            else b(x+i,h,z+j,tile);
            if(curl>0)b(x+i,h-1,z+j,tile);
            if(k==1&&curl==0)slab(x+i,h-1,z+j,DARK_OAK_SLAB,true);
            if(u==0&&v==0){
                b(x+i,h+1,z+j,jade?GOLD_BLOCK:POLISHED_BLACKSTONE);
                b(x+i,h+2,z+j,POLISHED_BLACKSTONE_WALL);
            }
        }
    }
    private void podium(int x,int z,int w,int d,int top){
        box(x-w,1,z-d,x+w,top,z+d,STONE_BRICKS);
        box(x-w,top,z-d,x+w,top,z+d,SMOOTH_STONE);
        for(int side:new int[]{-1,1})for(int i=-w;i<=w;i++){
            if(Math.abs(i)<5)continue;
            b(x+i,top+1,z+side*d,i%3==0?CHISELED_STONE_BRICKS:STONE_BRICK_WALL);
            if(i%3==0)slab(x+i,top+2,z+side*d,SMOOTH_STONE_SLAB,false);
        }
        for(int i=-4;i<=4;i++)for(int k=1;k<=top;k++){
            int zz=z+d+top+1-k;
            if(k>1)post(x+i,zz,1,k-1,STONE_BRICKS);
            stair(x+i,k,zz,Math.abs(i)==4?STONE_BRICK_STAIRS:POLISHED_DIORITE_STAIRS,NORTH,false);
        }
    }
    private void chamber(int x,int y,int z,int w,int d,int height,boolean open){
        box(x-w,y,z-d,x+w,y,z+d,DARK_OAK_PLANKS);
        for(int i=-w;i<=w;i++)for(int j=-d;j<=d;j++){
            int a=Math.abs(i),c=Math.abs(j);
            if(a<w&&c<d)continue;
            int n=a==w?c:a;
            boolean column=a==w&&c==d||n%4==2;
            b(x+i,y+height,z+j,TIMBER);
            if(column){
                b(x+i,y+1,z+j,CHISELED_STONE_BRICKS);
                post(x+i,z+j,y+2,y+height-1,RED);
                b(x+i,y+height,z+j,RED_NETHER_BRICKS);
            }else if(n>=2&&!open){
                for(int k=1;k<height;k++)
                    b(x+i,y+k,z+j,k==1?RED_NETHER_BRICKS:k==height-1?WHITE:
                        n%4==0?DARK_OAK_PLANKS:ORANGE_STAINED_GLASS);
            }else if(open&&n>=2)b(x+i,y+1,z+j,MANGROVE_FENCE);
        }
        for(int s:new int[]{-1,1}){
            for(int i=-w;i<=w;i++)if(Math.abs(i)==w||Math.abs(i)%4==2){
                stair(x+i,y+height-1,z+s*(d+1),MANGROVE_STAIRS,s>0?NORTH:SOUTH,true);
                b(x+i,y+height,z+s*(d+1),DARK_PRISMARINE);
            }
            if(height>=5)pendant(x+s*(w-1),y+height-1,z+d+1);
        }
        b(x,y+height,z,LAMP);
    }
    private void gallery(int x,int z,int length,boolean ns){
        for(int j=-length;j<=length;j++){
            for(int i=-2;i<=2;i++){
                int a=x+(ns?i:j),c=z+(ns?j:i);
                b(a,0,c,Math.abs(i)==1?POLISHED_ANDESITE:STONE_BRICKS);
                if(Math.abs(i)==1){
                    if(j%4==0&&(ns||j!=0))post(a,c,1,4,RED);
                    b(a,4,c,TIMBER);
                }
                int h=5+(i==0?1:0);
                if(i==0) b(a,h,c,DARK_PRISMARINE);
                else if(Math.abs(i)==1)b(a,h,c,ASH);
                else stair(a,h,c,DEEPSLATE_TILE_STAIRS,ns?(i>0?WEST:EAST):(i>0?NORTH:SOUTH),false);
                if(i==0&&j%8==0)b(a,5,c,LAMP);
            }
        }
    }
    private void pool(int x,int z,int w,int d){
        for(int i=-w;i<=w;i++)for(int j=-d;j<=d;j++){
            if(Math.abs(i)==w||Math.abs(j)==d)b(x+i,0,z+j,POLISHED_ANDESITE);
            else {
                b(x+i,0,z+j,WATER);
                if(Math.floorMod(i*11+j*7,17)==3)b(x+i,1,z+j,LILY_PAD);
            }
        }
    }
    private void court(){
        final int x=-36;
        for(int i=-66;i<=-7;i++)for(int j=-100;j<=-45;j++){
            int dx=Math.abs(i-x);
            Block floor=dx<=3?SMOOTH_STONE:dx==4?POLISHED_BLACKSTONE:
                (i+j)%8==0?POLISHED_ANDESITE:STONE_BRICKS;
            b(i,0,j,floor);
        }
        gallery(-36,-51,23,false);
        gallery(-36,-94,23,false);
        for(int side:new int[]{-1,1}){
            int cx=x+side*23;
            gallery(cx,-73,21,true);
            for(int zz:new int[]{-94,-52}){
                chamber(cx,0,zz,4,4,5,true);hip(cx,zz,6,6,6,2,false);
                chamber(cx,8,zz,2,2,4,true);hip(cx,zz,13,4,4,-1,true);
                b(cx,16,zz,GOLD_BLOCK);b(cx,17,zz,LIGHTNING_ROD);
            }
            pool(x+side*11,-57,5,3);
            pool(x+side*18,-76,3,8);
            tree(x+side*18,-61,side<0);tree(x+side*17,-88,side>0);
            tree(x+side*27,-76,false);
            for(int zz:new int[]{-47,-56,-60}){
                post(x+side*5,zz,1,3,POLISHED_BLACKSTONE_WALL);
                b(x+side*5,4,zz,LAMP);slab(x+side*5,5,zz,DEEPSLATE_TILE_SLAB,false);
            }
        }
        // South ceremonial gate, two flanking passages and a central audience hall.
        chamber(x,0,-51,7,3,6,true);hip(x,-51,7,9,5,-1,false);
        for(int dx=-2;dx<=2;dx++)b(x+dx,6,-47,dx==0?GOLD_BLOCK:RED_NETHER_BRICKS);
        podium(x,-69,14,7,3);
        chamber(x,3,-69,11,5,6,false);
        for(int dx:new int[]{-12,-8,-4,4,8,12}){
            post(x+dx,-63,4,8,RED);b(x+dx,9,-63,CHISELED_POLISHED_BLACKSTONE);
        }
        for(int dx=-2;dx<=2;dx++)for(int j=-73;j<=-62;j++)b(x+dx,4,j,Math.abs(dx)==2?YELLOW_CARPET:RED_CARPET);
        for(int side:new int[]{-1,1})for(int k=4;k<=9;k+=2){
            stair(x+side*k,4,-69,DARK_OAK_STAIRS,SOUTH,false);b(x+side*k,4,-68,CARTOGRAPHY_TABLE);
        }
        hip(x,-69,10,14,8,-1,true);
        chamber(x,13,-69,8,3,4,false);hip(x,-69,18,10,5,-1,false);
        for(int dx=-4;dx<=4;dx++){
            box(x+dx,1,-77,x+dx,2,-77,STONE_BRICKS);
            stair(x+dx,3,-77,STONE_BRICK_STAIRS,SOUTH,false);
        }
        podium(x,-90,10,10,2);
        for(int dz=-79;dz<=-78;dz++)box(x-4,1,dz,x+4,2,dz,SMOOTH_STONE);
        for(int level=0;level<5;level++){
            int y=2+level*7,r=9-level;
            chamber(x,y,-90,r,r,5,level>0);
            hip(x,-90,y+6,r+2,r+2,level<4?r-1:-1,level%2==0);
            for(int s:new int[]{-1,1})for(int q:new int[]{-1,1}){
                b(x+s*r,y+5,-90+q*r,DARK_PRISMARINE);
                b(x+s*(r+1),y+5,-90+q*r,RED);
            }
        }
        post(x-2,-92,3,34,TIMBER);
        for(int h=3;h<=33;h++)b(x-2,h,-91,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,SOUTH));
        // Gilded meridian and central sighting needle.
        post(x,-90,40,48,POLISHED_BLACKSTONE_WALL);
        for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
            int d=i*i+j*j;
            if(d>=12&&d<=19)b(x+i,45+j,-90,Math.abs(i)==4||Math.abs(j)==4?GOLD_BLOCK:CUT_COPPER);
        }
        b(x,45,-90,SEA_LANTERN);b(x,50,-90,LIGHTNING_ROD);
    }
    private void house(int x,int z,int seed,int floors,int front){
        int w=4,d=(seed&1)==0?3:4;
        Block panel=WALLS[seed%WALLS.length],wood=seed%4==1?STRIPPED_SPRUCE_LOG:TIMBER;
        boolean store=seed%3!=0;
        int face=z+front*d;
        for(int floor=0;floor<floors;floor++){
            int y=floor*4;
            box(x-w,y,z-d,x+w,y,z+d,floor==0?STONE_BRICKS:SPRUCE_PLANKS);
            for(int i=-w;i<=w;i++)for(int j=-d;j<=d;j++){
                if(Math.abs(i)<w&&Math.abs(j)<d)continue;
                boolean side=Math.abs(i)==w;
                int pos=side?j:i;
                boolean pillar=(side&&Math.abs(j)==d)||Math.abs(pos)==2;
                boolean door=!side&&j==front*d&&Math.abs(i)<2;
                boolean pass=side&&pos==0&&floor==0&&store;
                if(!door&&!pass)for(int k=1;k<=3;k++){
                    Block v=panel;
                    if(pillar)v=wood;
                    else if(k==1)v=floor==0?POLISHED_ANDESITE:DARK_OAK_PLANKS;
                    else if(Math.abs(pos)==1||Math.abs(pos)==3)v=seed%3==0?LIGHT_BLUE_STAINED_GLASS:WHITE_STAINED_GLASS;
                    b(x+i,y+k,z+j,v);
                }
                b(x+i,y+4,z+j,wood);
            }
            for(int i=-w;i<=w;i++)b(x+i,y+4,face,wood);
            b(x-3,y+1,z-front*(d-1),floor==0?CRAFTING_TABLE:BOOKSHELF);
            stair(x-2,y+1,z-front*(d-1),SPRUCE_STAIRS,front==1?NORTH:SOUTH,false);
            b(x,y+3,z,LAMP);
            if(floor>0){
                for(int i=-w;i<=w;i++){
                    b(x+i,y,face+front,SPRUCE_PLANKS);
                    if(i%2==0)b(x+i,y+1,face+front,DARK_OAK_FENCE);
                    else slab(x+i,y+1,face+front,DARK_OAK_SLAB,true);
                    if(Math.abs(i)==w||Math.abs(i)==2)
                        stair(x+i,y-1,face+front,DARK_OAK_STAIRS,front>0?NORTH:SOUTH,true);
                }
            }
        }
        for(int j=1;j<=4*(floors-1)+1;j++)if(floors>1){
            b(x+3,j,z-front*d,wood);
            b(x+3,j,z-front*(d-1),LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,front==1?SOUTH:NORTH));
        }
        if(store){
            for(int i=-3;i<=3;i++){
                b(x+i,3,face+2*front,Math.abs(i)%2==0?CLOTH[seed%5]:WHITE_WOOL);
                if(Math.abs(i)>=2){
                    b(x+i,1,face+2*front,i>0?BARREL:SPRUCE_PLANKS);
                    if(Math.abs(i)==2)b(x+i,2,face+2*front,seed%2==0?MELON:PUMPKIN);
                }
            }
            for(int i:new int[]{-4,4})post(x+i,face+2*front,1,3,DARK_OAK_FENCE);
        }else{
            for(int i:new int[]{-3,3})b(x+i,1,face+front,COMPOSTER);
        }
        int y=floors*4;
        if(seed%4==0){
            hip(x,z,y+1,w+2,d+2,-1,seed%8==0);
        }else{
            Block slope=seed%5==1?POLISHED_BLACKSTONE_BRICK_STAIRS:
                seed%3==0?STONE_BRICK_STAIRS:DEEPSLATE_TILE_STAIRS;
            for(int dz=-d-2;dz<=d+2;dz++){
                int rise=(d+2-Math.abs(dz)+1)/2;
                for(int dx=-w-2;dx<=w+2;dx++){
                    int h=y+1+rise;
                    boolean edge=Math.abs(dx)==w+2;
                    if(Math.abs(dx)==w&&Math.abs(dz)<=d)
                        post(x+dx,z+dz,y+1,h-1,dx<0?panel:WHITE);
                    if(dz==0){
                        b(x+dx,h,z,ASH);
                        b(x+dx,h+1,z,edge?CHISELED_STONE_BRICKS:POLISHED_BLACKSTONE);
                        if(edge)b(x+dx,h+2,z,POLISHED_BLACKSTONE_WALL);
                    }else if(edge){
                        b(x+dx,h,z+dz,STONE_BRICKS);
                        slab(x+dx,h+1,z+dz,STONE_BRICK_SLAB,false);
                    }else if((Math.abs(dz)+d)%2==0)
                        stair(x+dx,h,z+dz,slope,dz>0?NORTH:SOUTH,false);
                    else b(x+dx,h,z+dz,ASH);
                }
            }
            if(seed%4==1){
                post(x+2,z-front, y+2,y+6,BRICKS);
                slab(x+2,y+7,z-front,STONE_BRICK_SLAB,false);
            }
        }
        if(floors>1)pendant(x-3,y,face+front);
    }
    private void garden(int x,int z,int seed){
        pool(x-2,z,3,4);
        tree(x+2,z-1,(seed&1)==0);
        for(int j=-4;j<=4;j++)if(j!=0)b(x+5,1,z+j,STONE_BRICK_WALL);
        for(int i=-3;i<=3;i++)b(x+i,1,z,SPRUCE_SLAB);
        for(int q:new int[]{-1,1})for(int i=-2;i<=0;i++)b(x+i,2,z+q,DARK_OAK_FENCE);
    }
    private void westGarden(){
        // The old western arsenal has become a library above a lotus pond.
        for(int x=-99;x<=-68;x++)for(int z=-100;z<=-45;z++){
            if(Math.abs(x+84)<3||z==-76||x==-99||z==-100)b(x,0,z,POLISHED_ANDESITE);
            else if(Math.abs(z+75)<2||Math.abs(z+49)<2)b(x,0,z,STONE_BRICKS);
        }
        podium(-84,-89,11,8,2);
        chamber(-84,2,-89,9,6,6,false);hip(-84,-89,9,11,8,-1,false);
        for(int dx:new int[]{-7,-4,4,7}){
            box(-84+dx,3,-93,-84+dx,5,-90,BOOKSHELF);
            b(-84+dx,3,-86,LECTERN);
            b(-84+dx,4,-90,OCHRE_FROGLIGHT);
        }
        b(-84,3,-89,ENCHANTING_TABLE);
        pool(-84,-62,12,9);
        for(int x=-86;x<=-82;x++)box(x,0,-72,x,0,-52,SPRUCE_PLANKS);
        for(int z:new int[]{-69,-55})for(int x:new int[]{-86,-82}){
            post(x,z,1,2,TIMBER);b(x,3,z,LAMP);slab(x,4,z,DEEPSLATE_TILE_SLAB,false);
        }
        chamber(-84,0,-62,4,4,5,true);hip(-84,-62,6,6,6,-1,true);
        for(int x:new int[]{-98,-70})for(int z:new int[]{-54,-64,-74,-95})tree(x,z,z!=-64);
        for(int x:new int[]{-92,-76})tree(x,-48,true);
    }
    private void vendors(){
        var trades=java.util.List.of(FARMER,FLETCHER,FISHERMAN,LIBRARIAN,SHEPHERD,MASON,BUTCHER,TOOLSMITH,CARTOGRAPHER);
        int i=0;
        for(int z:new int[]{-31,-20,14,25,36,60,72,85,94}){
            for(int j=-1;j<=1;j++)b(-44,1,z+j,DARK_OAK_FENCE);
            for(int j:new int[]{-2,2})b(-43,1,z+j,DARK_OAK_FENCE);
            b(-42,2,z,AIR);b(-43,3,z,LAMP);for(int j=-1;j<=1;j++)b(-42,3,z+j,SPRUCE_SLAB);
            var trader=net.minecraft.world.entity.EntityType.VILLAGER.create(m.w);
            trader.setVillagerData(trader.getVillagerData().setProfession(trades.get(i++)));
            trader.moveTo(-42.5,-39,z+.5,-90,0);
            trader.setPersistenceRequired();
            if(!m.w.addFreshEntity(trader)||trader.getOffers().isEmpty())throw new AssertionError("vendor="+i);
        }
        System.out.println("REALM_CROWN STALLS offers="+i);
    }
    private void wards(){
        int[] columns={-93,-79,-65,-51,-25,-11};
        int[] rows={-31,-18,14,27,40,61,75,91};
        for(int x=-100;x<=-5;x++){
            if(x>=-39&&x<=-33)continue;
            for(int z=-38;z<=98;z++){
                if(z>-12&&z<7||z>=47&&z<=53)continue;
                int u=Math.floorMod(x+100,14);
                boolean lane=x< -43&&(u==0||u==1||u==13)||Math.abs(x+18)<2||x==-31||x==-30;
                boolean cross=z==-25||z==20||z==34||z==54||z==68||z==83||z==-12||z==7;
                if(lane||cross)b(x,0,z,(x+z)%4==0?STONE_BRICKS:ANDESITE);
            }
        }
        for(int row=0;row<rows.length;row++)for(int col=0;col<columns.length;col++){
            int s=6*row+col,x=columns[col],z=rows[row];
            if(s==1||s==9||s==14||s==22||s==24||s==32||s==37||s==46){
                garden(x,z,s);continue;
            }
            int front=switch(row){case 2,3,5,7->-1;default->1;};
            int floors=s%7==4?1:(s*17+row)%5<=1?3:2;
            house(x,z,s*13+row*7,floors,front);
        }
        // Separate open-sided market row along the west edge of the main avenue.
        for(int z:new int[]{-31,-20,14,25,36,60,72,85,94}){
            for(int x=-44;x<=-41;x++)for(int j=-2;j<=2;j++){
                if(x==-44&&Math.abs(j)==2)post(x,z+j,1,3,SPRUCE_FENCE);
                if(x==-41&&Math.abs(j)==2)post(x,z+j,1,3,DARK_OAK_FENCE);
                if(x==-42&&Math.abs(j)<2)b(x,1,z+j,j==0?BARREL:SPRUCE_PLANKS);
                b(x,4,z+j,j%2==0?CLOTH[Math.floorMod(z,5)]:WHITE_WOOL);
            }
            b(-42,2,z,LAMP);
        }
    }
}
